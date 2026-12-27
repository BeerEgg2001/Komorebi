package com.beeregg2001.komorebi.data.repository

import android.content.Context
import android.os.Build
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.util.Log
import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.data.local.dao.EpgCacheDao
import com.beeregg2001.komorebi.data.local.entity.EpgCacheEntity
import com.beeregg2001.komorebi.data.model.EpgChannel
import com.beeregg2001.komorebi.data.model.EpgChannelWrapper
import com.beeregg2001.komorebi.data.model.EpgProgram
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.text.Normalizer
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.PriorityQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class EpgSearchResultItem(
    val program: EpgProgram,
    val channel: EpgChannel
)

/**
 * 番組表データの取得・キャッシュを担当するリポジトリ。
 *
 * ★ メモリ対策（384MB ヒープで OutOfMemoryError が出ていた問題への対応）:
 *   - 番組表は GZIP 圧縮した JSON ファイルに保存し、保存・読み込みともに
 *     全体を String にせず、Gson のストリーム API で直接読み書きする。
 *   - 番組の extended（本文の生テキスト）は UI で使っていないため保持・保存しない。detail は残す。
 *   - メモリ上に載せるのは直近の 1 放送波だけ。
 *   - 通信・変換・保存・ファイル読み込みは 1 つの [epgMutex] で直列化し、
 *     複数の放送波を同時に展開しないようにする。
 */
@Singleton
class EpgRepository @Inject constructor(
    @ApplicationContext private val context: Context, // キャッシュディレクトリを使用するためContextを注入
    private val epgProvider: EpgProvider,
    private val epgCacheDao: EpgCacheDao,
    private val gson: Gson
) {
    /** 直近に取得した 1 放送波だけを保持するメモリキャッシュ。 */
    private val memoryCache = ConcurrentHashMap<String, List<EpgChannelWrapper>>()

    /** 通信・変換・保存・ファイル読み込みを直列化するためのロック。 */
    private val epgMutex = Mutex()

    private val channelListType = object : TypeToken<List<EpgChannelWrapper>>() {}.type

    // ==========================================
    // ★ ファイルキャッシュ処理（ストリーム処理・メモリ節約）
    // ==========================================

    private fun cacheFileOf(channelType: String): File =
        File(context.cacheDir, "epg_cache_${channelType}.json.gz")

    /** 番組の extended を null にする。変更が無い場合は元のインスタンスをそのまま返す。 */
    private fun stripExtended(wrapper: EpgChannelWrapper): EpgChannelWrapper {
        if (wrapper.programs.none { it.extended != null }) return wrapper
        return wrapper.copy(
            programs = wrapper.programs.map {
                if (it.extended == null) it else it.copy(extended = null)
            }
        )
    }

    /**
     * 番組表を取得して extended を落とす。呼び出し側で [epgMutex] を保持していること。
     */
    private suspend fun fetchStripped(
        startTime: OffsetDateTime,
        endTime: OffsetDateTime,
        channelType: String
    ): List<EpgChannelWrapper> {
        val formatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME
        return epgProvider.getEpgPrograms(
            startTime = startTime.format(formatter),
            endTime = endTime.format(formatter),
            channelType = channelType
        ).map { stripExtended(it) }
    }

    /**
     * ファイルキャッシュへ保存する。
     * 一時ファイルへ書いてから rename するので、途中で失敗・キャンセルされても壊れたキャッシュは残らない。
     * 呼び出し側で [epgMutex] を保持していること。
     */
    @OptIn(UnstableApi::class)
    private suspend fun saveToFileCacheLocked(channelType: String, channels: List<EpgChannelWrapper>) {
        val target = cacheFileOf(channelType)
        val tmp = File(target.parentFile, "${target.name}.tmp")
        try {
            FileOutputStream(tmp).use { fos ->
                GZIPOutputStream(fos).bufferedWriter(Charsets.UTF_8).use { writer ->
                    // 文字列を介さず、JSON を GZIP の書き込み先へ直接流す
                    gson.toJson(channels, channelListType, writer)
                }
            }
            if (!tmp.renameTo(target)) {
                throw IOException("キャッシュファイルの置き換えに失敗しました: ${target.name}")
            }

            // DBにはメタデータと「FILE_BASED」という文字列だけを保存して2MB制限を回避
            epgCacheDao.insertOrUpdate(
                EpgCacheEntity(
                    channelType = channelType,
                    dataJson = "FILE_BASED",
                    updatedAt = System.currentTimeMillis()
                )
            )
        } catch (e: Exception) {
            Log.e("EPG", "File Cache Save Error for $channelType", e)
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    /**
     * ファイルキャッシュを読み込む。呼び出し側で [epgMutex] を保持していること。
     * ファイルが無い、または読めない場合は null を返す。
     */
    @OptIn(UnstableApi::class)
    private fun readFromFileCacheLocked(channelType: String): List<EpgChannelWrapper>? {
        val cacheFile = cacheFileOf(channelType)
        if (!cacheFile.exists()) return null
        return try {
            // 解凍しながら Gson のストリームで直接パースする（全文の String を作らない）
            FileInputStream(cacheFile).use { fis ->
                GZIPInputStream(fis).bufferedReader(Charsets.UTF_8).use { reader ->
                    gson.fromJson<List<EpgChannelWrapper>>(reader, channelListType)
                }
            }
        } catch (e: Exception) {
            Log.e("EPG", "File Cache Read Error for $channelType", e)
            null
        }
    }

    /**
     * ファイルキャッシュが「取得済み」とみなせるか判定する（呼び出し側で [epgMutex] を保持していること）。
     * 判定内容は従来どおり「24時間より先に開始する番組がある」かどうか。
     * 全件をオブジェクト化せず、start_time だけを流し読みして判定する。
     */
    @OptIn(UnstableApi::class)
    private fun isFreshFileCacheLocked(channelType: String): Boolean {
        val cacheFile = cacheFileOf(channelType)
        if (!cacheFile.exists()) return false
        val oneDayLater = System.currentTimeMillis() + (24 * 60 * 60 * 1000)
        return try {
            FileInputStream(cacheFile).use { fis ->
                GZIPInputStream(fis).bufferedReader(Charsets.UTF_8).use { reader ->
                    JsonReader(reader).use { json ->
                        scanHasFutureProgram(json, oneDayLater)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("EPG", "File Cache Freshness Check Error for $channelType", e)
            false
        }
    }

    /** List<EpgChannelWrapper> の JSON を流し読みし、開始時刻が threshold より後の番組が 1 件でもあれば true。 */
    private fun scanHasFutureProgram(json: JsonReader, threshold: Long): Boolean {
        json.beginArray()
        while (json.hasNext()) {
            json.beginObject()
            while (json.hasNext()) {
                if (json.nextName() == "programs" && json.peek() == JsonToken.BEGIN_ARRAY) {
                    json.beginArray()
                    while (json.hasNext()) {
                        json.beginObject()
                        var isFuture = false
                        while (json.hasNext()) {
                            if (json.nextName() == "start_time" && json.peek() == JsonToken.STRING) {
                                val startMs = try {
                                    OffsetDateTime.parse(json.nextString()).toInstant().toEpochMilli()
                                } catch (e: Exception) {
                                    Long.MIN_VALUE
                                }
                                isFuture = startMs > threshold
                            } else {
                                json.skipValue()
                            }
                        }
                        json.endObject()
                        if (isFuture) return true
                    }
                    json.endArray()
                } else {
                    json.skipValue()
                }
            }
            json.endObject()
        }
        json.endArray()
        return false
    }

    /** メモリキャッシュには 1 放送波だけを残す。別の放送波を入れるときは他を捨てる。 */
    private fun putMemoryCache(channelType: String, channels: List<EpgChannelWrapper>) {
        memoryCache.keys.filter { it != channelType }.forEach { memoryCache.remove(it) }
        memoryCache[channelType] = channels
    }

    /** 保存されているファイルキャッシュの放送波種別一覧（epg_cache_<type>.json.gz から得る）。 */
    private fun cachedChannelTypes(): List<String> {
        val prefix = "epg_cache_"
        val suffix = ".json.gz"
        return context.cacheDir.listFiles()?.mapNotNull { file ->
            val name = file.name
            if (name.startsWith(prefix) && name.endsWith(suffix)) {
                name.removePrefix(prefix).removeSuffix(suffix).takeIf { it.isNotBlank() }
            } else {
                null
            }
        }.orEmpty()
    }

    // ==========================================

    private fun normalizeForSearch(text: String): String {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC)
        return normalized.lowercase()
    }

    /**
     * 未来の番組を検索する。キャッシュがある全放送波を 1 つずつ（メモリかファイルから）読んで絞り込み、
     * 結果は開始時刻の早い順に最大 [SEARCH_RESULT_LIMIT] 件だけ保持する。
     */
    @RequiresApi(Build.VERSION_CODES.O)
    suspend fun searchFuturePrograms(
        query: String = "",
        genre: String? = null,
        dateStr: String? = null,
        isLiveOnly: Boolean = false,
        channelName: String? = null
    ): List<EpgSearchResultItem> {

        val isOrSearch = query.contains(",") || query.contains("、")
        val delimiters = if (isOrSearch) Regex("[,、]+") else Regex("[\\s]+")
        val keywords =
            query.split(delimiters).map { normalizeForSearch(it.trim()) }.filter { it.isNotBlank() }

        if (keywords.isEmpty() && genre.isNullOrBlank() && dateStr.isNullOrBlank() && channelName.isNullOrBlank() && !isLiveOnly) {
            return emptyList()
        }

        // 開始時刻が遅い結果から捨てていくため、先頭から最大件数だけを残す最大ヒープ
        val heap = PriorityQueue<Pair<Long, EpgSearchResultItem>>(
            compareByDescending<Pair<Long, EpgSearchResultItem>> { it.first }
        )
        val nowMs = System.currentTimeMillis()

        val targetTvDate = try {
            dateStr?.takeIf { it.isNotBlank() }?.let {
                java.time.LocalDate.parse(it.replace("/", "-"))
            }
        } catch (e: Exception) {
            null
        }

        for (type in cachedChannelTypes()) {
            val wrappers = memoryCache[type]
                ?: withContext(Dispatchers.IO) { epgMutex.withLock { readFromFileCacheLocked(type) } }
                ?: continue

            wrappers.forEach { wrapper ->
                if (!channelName.isNullOrBlank() && !wrapper.channel.name.contains(
                        channelName,
                        ignoreCase = true
                    )
                ) {
                    return@forEach
                }

                wrapper.programs.forEach { prog ->
                    try {
                        val startTimeMs =
                            OffsetDateTime.parse(prog.start_time).toInstant().toEpochMilli()
                        if (startTimeMs > nowMs) {

                            if (targetTvDate != null) {
                                val startDt = OffsetDateTime.parse(prog.start_time)
                                val base = startDt.withHour(4).withMinute(0).withSecond(0).withNano(0)
                                val tvDate = if (startDt.hour < 4) base.minusDays(1)
                                    .toLocalDate() else base.toLocalDate()
                                if (tvDate != targetTvDate) return@forEach
                            }

                            if (!genre.isNullOrBlank()) {
                                val matchGenre = (prog.genres?.any {
                                    it.major.contains(genre) || it.middle.contains(genre)
                                } == true) || prog.title.contains(genre)
                                if (!matchGenre) return@forEach
                            }

                            if (isLiveOnly) {
                                val detailText =
                                    prog.detail?.entries?.joinToString(" ") { "${it.key} ${it.value}" }
                                        ?: ""
                                val title = prog.title ?: ""
                                val desc = prog.description ?: ""
                                val matchLive =
                                    title.contains("[生]") || title.contains("【生】") || title.contains("生中継") || title.contains(
                                        "生放送"
                                    ) || title.contains("LIVE", ignoreCase = true) ||
                                            desc.contains("生中継") || desc.contains("生放送") || detailText.contains(
                                        "生中継"
                                    ) || detailText.contains("生放送")
                                if (!matchLive) return@forEach
                            }

                            if (keywords.isNotEmpty()) {
                                val detailText =
                                    prog.detail?.entries?.joinToString(" ") { "${it.key} ${it.value}" }
                                        ?: ""
                                val combinedDesc =
                                    "${wrapper.channel.name} ${prog.title} ${prog.description} $detailText"
                                val normalizedDesc = normalizeForSearch(combinedDesc)

                                val isMatch = if (isOrSearch) {
                                    keywords.any { k -> normalizedDesc.contains(k) }
                                } else {
                                    keywords.all { k -> normalizedDesc.contains(k) }
                                }
                                if (!isMatch) return@forEach
                            }

                            heap.add(startTimeMs to EpgSearchResultItem(prog, wrapper.channel))
                            if (heap.size > SEARCH_RESULT_LIMIT) heap.poll()
                        }
                    } catch (e: Exception) { /* ignore */
                    }
                }
            }
        }

        return heap.sortedBy { it.first }.map { it.second }
    }

    /** 指定の放送波について、取得済み（ファイルキャッシュがあり鮮度がある）かどうか。 */
    suspend fun hasCacheForType(channelType: String): Boolean {
        return withContext(Dispatchers.IO) {
            epgMutex.withLock { isFreshFileCacheLocked(channelType) }
        }
    }

    /**
     * 番組表を取得してファイルキャッシュへ保存する（メモリには保持しない）。
     * 取得済み（ファイルキャッシュがあり鮮度がある）なら何もしない。
     */
    @OptIn(UnstableApi::class)
    @RequiresApi(Build.VERSION_CODES.O)
    suspend fun fetchAndCacheEpgDataSilently(
        startTime: OffsetDateTime,
        endTime: OffsetDateTime,
        channelType: String
    ) {
        withContext(Dispatchers.IO) {
            epgMutex.withLock {
                if (isFreshFileCacheLocked(channelType)) return@withLock

                try {
                    val channels = fetchStripped(startTime, endTime, channelType)
                    saveToFileCacheLocked(channelType, channels)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.e("EPG", "Silent Fetch Error for $channelType", e)
                }
            }
        }
    }

    @OptIn(UnstableApi::class)
    @RequiresApi(Build.VERSION_CODES.O)
    fun getEpgDataStream(
        startTime: OffsetDateTime,
        endTime: OffsetDateTime,
        channelType: String
    ): Flow<Result<List<EpgChannelWrapper>>> = flow {

        memoryCache[channelType]?.let { emit(Result.success(it)) }

        if (memoryCache[channelType] == null) {
            val cachedData = withContext(Dispatchers.IO) {
                epgMutex.withLock { readFromFileCacheLocked(channelType) }
            }
            if (cachedData != null) {
                putMemoryCache(channelType, cachedData)
                emit(Result.success(cachedData))
            }
        }

        try {
            // 取得・変換・保存を 1 つのロックの中で行う
            val channels = withContext(Dispatchers.IO) {
                epgMutex.withLock {
                    val fetched = fetchStripped(startTime, endTime, channelType)
                    saveToFileCacheLocked(channelType, fetched)
                    fetched
                }
            }

            putMemoryCache(channelType, channels)
            emit(Result.success(channels))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e("EPG", "Fetch Error: $startTime to $endTime", e)
            if (memoryCache[channelType] == null) emit(Result.failure(e))
        }
    }

    /**
     * ピックアップ用に番組を絞り込んで返す。
     * 新しいファイルキャッシュがあればそれを読み、なければ通信する。
     * [keep] に合う番組だけを残し、メモリキャッシュには入れない。
     */
    @OptIn(UnstableApi::class)
    @RequiresApi(Build.VERSION_CODES.O)
    suspend fun loadOnce(
        startTime: OffsetDateTime,
        endTime: OffsetDateTime,
        channelType: String,
        keep: (EpgProgram) -> Boolean
    ): List<EpgChannelWrapper> {
        return withContext(Dispatchers.IO) {
            epgMutex.withLock {
                // 新しいファイルキャッシュがあれば読み、無い・読めない場合は通信する
                val cached = if (isFreshFileCacheLocked(channelType)) {
                    readFromFileCacheLocked(channelType)
                } else {
                    null
                }
                val source = cached ?: fetchStripped(startTime, endTime, channelType)

                source.mapNotNull { wrapper ->
                    val kept = wrapper.programs.filter(keep)
                    if (kept.isEmpty()) null else wrapper.copy(programs = kept)
                }
            }
        }
    }

    @OptIn(UnstableApi::class)
    @RequiresApi(Build.VERSION_CODES.O)
    suspend fun fetchEpgData(
        startTime: OffsetDateTime,
        endTime: OffsetDateTime,
        channelType: String? = null
    ): Result<List<EpgChannelWrapper>> {
        return try {
            val formatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME
            val startStr = startTime.format(formatter)
            val endStr = endTime.format(formatter)

            val channels = epgProvider.getEpgPrograms(
                startTime = startStr,
                endTime = endStr,
                channelType = channelType
            )
            Result.success(channels)
        } catch (e: Exception) {
            Log.e("EPG", "Fetch Error: $startTime to $endTime", e)
            Result.failure(e)
        }
    }

    suspend fun fetchPinnedChannels(pinnedIds: List<String>): Result<List<EpgChannelWrapper>> {
        return try {
            val channels = epgProvider.getPinnedEpgPrograms(pinnedIds.joinToString(","))
            Result.success(channels)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        /** 検索結果として保持する最大件数（開始時刻の早い順）。 */
        private const val SEARCH_RESULT_LIMIT = 100
    }
}
