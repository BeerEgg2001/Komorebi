package com.beeregg2001.komorebi.viewmodel

import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.local.entity.LastChannelEntity
import com.beeregg2001.komorebi.data.mapper.KonomiDataMapper
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.data.repository.KonomiRepository
import com.beeregg2001.komorebi.data.repository.EpgRepository
import com.beeregg2001.komorebi.data.repository.LastChannelRepository
import com.beeregg2001.komorebi.data.repository.LiveProvider
import com.beeregg2001.komorebi.data.repository.WatchHistoryRepository
import com.beeregg2001.komorebi.util.AppUpdater
import com.beeregg2001.komorebi.util.UpdateState
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import java.time.LocalTime
import java.time.OffsetDateTime
import javax.inject.Inject

data class BaseballGameInfo(
    val program: EpgProgram,
    val channel: EpgChannel,
    val logoUrl: String
)

@RequiresApi(Build.VERSION_CODES.O)
@OptIn(FlowPreview::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val liveProvider: LiveProvider,
    private val konomiRepository: KonomiRepository,
    private val epgRepository: EpgRepository,
    private val settingsRepository: SettingsRepository,
    private val lastChannelRepository: LastChannelRepository,
    private val watchHistoryRepository: WatchHistoryRepository,
    private val appUpdater: AppUpdater
) : ViewModel() {

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    suspend fun recentStartupChannelIds(availableChannelIds: List<String>): List<String> =
        lastChannelRepository.getRecentForChannels(availableChannelIds).map { it.channelId }

    val backendType: StateFlow<String> = settingsRepository.backendType
        .stateIn(viewModelScope, SharingStarted.Eagerly, "KONOMITV")

    var lastClickedSection: String? = null
    var lastClickedItemId: String? = null

    /**
     * ビデオタブで全画面オーバーレイ(録画リスト / SMBライブラリ)を開いたボタンの識別子。
     * オーバーレイを閉じたときの戻り先に使う(`docs/design/focus_management.md` の設計方針 E)。
     *
     * ホーム画面(`HomeLauncherScreen`)は、これらのオーバーレイ表示中は
     * `MainRootBackground` の `when` による排他描画で Compose ツリーから外れるため、
     * **画面側の `remember` に戻り先を覚えておくことはできない**(閉じると再生成されて失われる)。
     * ViewModel 側に識別子として残しておき、再生成後にその識別子から対象を引き直す。
     *
     * 値は `"record_list"` / `"smb"` / `"series:<シリーズ名>"`。
     * タブを移動したときは [clearFocusMemory] がクリアする。
     */
    var lastVideoOverlayCaller: String? = null

    private val _isFallbackTriggered = MutableStateFlow(false)
    val isFallbackTriggered: StateFlow<Boolean> = _isFallbackTriggered.asStateFlow()

    // refreshHomeData() は「バックエンド疎通確認 + 視聴履歴同期(Room書き込み) + EPG3日分の
    // ジャンル再抽出」を行う重い処理。タブのフォーカス操作などから無制限に呼ばれると、
    // 同じ処理が何本も並走して Android TV の非力な CPU / ネットワークを食い潰し、
    // 画面全体の操作が緩慢になる。実行中の重複起動を弾き、直近実行からの経過時間でも間引く。
    private var homeRefreshJob: Job? = null
    private var lastHomeRefreshAt = 0L

    // ジャンルピックアップ / プロ野球カードの取得ジョブ。起動直後に複数経路から
    // 同時に呼ばれても EPG 取得を 1 本にまとめるために保持する。
    private var genrePickupJob: Job? = null
    private var lastPickupBackend: String? = null

    // バックエンド疎通確認は EDCB / EPGStation ではチャンネル一覧の取得そのもの。
    // 起動直後に init 側と refreshHomeData 側の両方から呼ばれて二重に通信していた。
    private var healthCheckJob: Job? = null

    companion object {
        // ホーム更新の最小間隔。これより短い連続要求は無視する。
        private const val HOME_REFRESH_MIN_INTERVAL_MS = 60_000L
    }

    fun clearFocusMemory() {
        lastClickedSection = null
        lastClickedItemId = null
        lastVideoOverlayCaller = null
    }

    fun dismissFallbackWarning() {
        _isFallbackTriggered.value = false
    }

    /** 履歴と実際の取得元backendを同じemissionで公開する。 */
    val ownedWatchHistory: StateFlow<Pair<String?, List<KonomiHistoryProgram>>> =
        watchHistoryRepository.getOwnedLocalWatchHistory()
            .map { (backend, entities) ->
                backend to entities.map { KonomiDataMapper.toUiModel(it) }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null to emptyList())

    val watchHistory: StateFlow<List<KonomiHistoryProgram>> =
        ownedWatchHistory.map { it.second }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val lastWatchedChannelFlow: StateFlow<List<Channel>> = watchHistoryRepository.getLastChannels()
        .map { entities ->
            entities.map { entity ->
                Channel(
                    id = entity.channelId, name = entity.name, type = entity.type,
                    channelNumber = entity.channelNumber ?: "", displayChannelId = entity.channelId,
                    networkId = entity.networkId, serviceId = entity.serviceId,
                    isWatchable = true, isDisplay = true, programPresent = null,
                    programFollowing = null, remocon_Id = 0
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pickupGenreLabel = settingsRepository.homePickupGenre
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "アニメ")

    val excludePaidBroadcasts = settingsRepository.excludePaidBroadcasts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "ON")

    val pickupTimeSetting = settingsRepository.homePickupTime
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "自動")

    private val _genrePickupPrograms = MutableStateFlow<List<Pair<EpgProgram, String>>>(emptyList())
    val genrePickupPrograms: StateFlow<List<Pair<EpgProgram, String>>> =
        _genrePickupPrograms.asStateFlow()

    private val _genrePickupTimeSlot = MutableStateFlow("夜")
    val genrePickupTimeSlot: StateFlow<String> = _genrePickupTimeSlot.asStateFlow()

    private val _sharedEpgData = MutableStateFlow<List<EpgChannelWrapper>>(emptyList())

    val updateState: StateFlow<UpdateState> = appUpdater.updateState

    val favoriteBaseballTeams: StateFlow<Set<String>> = settingsRepository.favoriteBaseballTeams
        .map { json ->
            try {
                val listType = object : TypeToken<List<String>>() {}.type
                val list: List<String>? = Gson().fromJson(json, listType)
                list?.toSet() ?: emptySet()
            } catch (e: Exception) {
                emptySet()
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    private val _favoriteBaseballGames =
        MutableStateFlow<List<Pair<String, List<BaseballGameInfo>>>>(emptyList())
    val favoriteBaseballGames: StateFlow<List<Pair<String, List<BaseballGameInfo>>>> =
        _favoriteBaseballGames.asStateFlow()

    private val _baseballDateOffset = MutableStateFlow(0)
    val baseballDateOffset: StateFlow<Int> = _baseballDateOffset.asStateFlow()

    private var cachedBaseballPrograms: List<Pair<EpgProgram, EpgChannel>> = emptyList()

    fun getHotChannels(liveRows: List<LiveRowState>): List<UiChannelState> {
        return liveRows.flatMap { it.channels }
            .filter { !it.channel.is_subchannel }
            .filter { (it.jikkyoForce ?: 0) > 0 }
            .sortedByDescending { it.jikkyoForce }
            .take(5)
    }

    fun getUpcomingReserves(reserves: List<ReserveItem>): List<ReserveItem> {
        val now = OffsetDateTime.now()
        return reserves.filter {
            val start = runCatching { OffsetDateTime.parse(it.program.startTime) }.getOrNull()
            start != null && start.isAfter(now)
        }.sortedBy { it.program.startTime }.take(5)
    }

    fun updateEpgData(data: List<EpgChannelWrapper>) {
        _sharedEpgData.value = data
    }

    /**
     * ジャンルピックアップ / プロ野球カードの元データを取得する。
     *
     * GR / BS / CS それぞれについて 3 日分の EPG を取りに行くため、1 回でも十分に重い。
     * 起動直後は
     *   - init の combine(...).debounce(1500) 経由
     *   - refreshHomeData() 経由 (ホームタブの初回表示)
     * の 2 経路からほぼ同時に呼ばれ、同じ EPG 取得と数千件のフィルタ処理が
     * まるごと二重に走っていた。実行中の要求は既存ジョブに合流させる。
     *
     * @param force 設定 (ピックアップジャンル・時間帯・ひいきの球団) が変わった場合など、
     *              実行中のジョブを捨ててでも新しい条件で取り直したい場合に true。
     */
    private fun fetchAllTypeGenrePickup(force: Boolean = false) {
        if (!force && genrePickupJob?.isActive == true) {
            Log.d("HomeViewModel", "fetchAllTypeGenrePickup: 実行中のため要求をスキップします")
            return
        }
        genrePickupJob?.cancel()
        genrePickupJob = viewModelScope.launch {
            val requestedBackend = settingsRepository.backendType.first()
            val genre = pickupGenreLabel.value
            val timeSetting = pickupTimeSetting.value
            val isExcludePaid = excludePaidBroadcasts.value == "ON"

            val now = OffsetDateTime.now()
            val startSearch = now.minusHours(1)
            val endSearch = now.plusDays(3)

            val types = listOf("GR", "BS", "CS")

            val allPrograms = types.map { type ->
                async {
                    epgRepository.getHomeEpgDataStream(startSearch, endSearch, type)
                        .take(1)
                        .map { it.getOrNull() ?: emptyList() }
                        .firstOrNull() ?: emptyList()
                }
            }.awaitAll().flatten()

            val fetchedBaseballPrograms = withContext(Dispatchers.Default) {
                allPrograms.flatMap { wrapper ->
                    wrapper.programs.map { it to wrapper.channel }
                }.filter { (prog, _) ->
                    val isSports = prog.genres?.any { it.major.contains("スポーツ") } == true
                    if (!isSports) return@filter false

                    val isBaseballGenre =
                        prog.genres?.any { it.middle?.contains("野球") == true } == true || prog.title.contains(
                            "プロ野球"
                        )
                    if (!isBaseballGenre) return@filter false

                    val excludeKeywords = listOf(
                        "特集", "ヴィンテージ", "ハイライト", "ダイジェスト", "ニュース",
                        "名勝負", "傑作選", "セレクション", "トラリンク", "ガンガン！",
                        "伝説", "回顧", "すぽると", "熱闘", "プロ野球ニュース"
                    )
                    if (excludeKeywords.any { prog.title.contains(it) }) return@filter false

                    val matchKeywords =
                        listOf("中継", "対", "×", "vs", "戦", "生放送", "LIVE", "L！VE")
                    matchKeywords.any { keyword ->
                        prog.title.contains(
                            keyword,
                            ignoreCase = true
                        ) || prog.description.contains(
                            keyword,
                            ignoreCase = true
                        )
                    }
                }
            }

            val fetchedGenrePickup = filterGenrePickup(allPrograms, genre, timeSetting, isExcludePaid)
            // 集計・backend確認での中断後に日付を再確認する。
            // 最新のbackend・日付を確定してから公開するまで中断点を挟まない。
            var fetchedGames: List<Pair<String, List<BaseballGameInfo>>>
            while (true) {
                val requestedDateOffset = _baseballDateOffset.value
                fetchedGames = filterFavoriteBaseballGames(
                    fetchedBaseballPrograms,
                    favoriteBaseballTeams.value,
                    requestedDateOffset
                )
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (settingsRepository.backendType.first() != requestedBackend) return@launch
                if (_baseballDateOffset.value == requestedDateOffset) break
            }
            cachedBaseballPrograms = fetchedBaseballPrograms
            _genrePickupPrograms.value = fetchedGenrePickup
            _favoriteBaseballGames.value = fetchedGames
        }
    }

    private var baseballDateJob: kotlinx.coroutines.Job? = null

    fun updateBaseballDateOffset(offset: Int) {
        if (offset in 0..2) {
            _baseballDateOffset.value = offset
            baseballDateJob?.cancel()
            baseballDateJob = viewModelScope.launch {
                val requestedBackend = settingsRepository.backendType.first()
                if (cachedBaseballPrograms.isNotEmpty()) {
                    val games = filterFavoriteBaseballGames(
                        cachedBaseballPrograms,
                        favoriteBaseballTeams.value,
                        offset
                    )
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    if (settingsRepository.backendType.first() == requestedBackend &&
                        _baseballDateOffset.value == offset) _favoriteBaseballGames.value = games
                } else fetchAllTypeGenrePickup()
            }
        }
    }

    private suspend fun filterFavoriteBaseballGames(
        baseballPrograms: List<Pair<EpgProgram, EpgChannel>>,
        favoriteTeams: Set<String>,
        offsetDays: Int
    ): List<Pair<String, List<BaseballGameInfo>>> = withContext(Dispatchers.Default) {
        if (favoriteTeams.isEmpty() || baseballPrograms.isEmpty()) return@withContext emptyList()

        val now = OffsetDateTime.now()
        val targetDateStart = now.withHour(4).withMinute(0).withSecond(0).withNano(0).let {
            if (now.hour < 4) it.minusDays(1) else it
        }.plusDays(offsetDays.toLong())
        val targetDateEnd = targetDateStart.plusDays(1)

        val groupedGames = favoriteTeams.mapNotNull { team ->
            val gamesForTeam = baseballPrograms.filter { (prog, _) ->
                prog.title.contains(team) || prog.description.contains(team)
            }.filter { (prog, _) ->
                val start = runCatching { OffsetDateTime.parse(prog.start_time) }.getOrNull()
                    ?: return@filter false
                start.isAfter(targetDateStart) && start.isBefore(targetDateEnd)
            }.map { (prog, channel) ->

                val logoUrl = liveProvider.getChannelLogoUrl(channel.display_channel_id)

                BaseballGameInfo(
                    program = prog,
                    channel = channel,
                    logoUrl = logoUrl
                )
            }.sortedBy { it.program.start_time }

            if (gamesForTeam.isNotEmpty()) team to gamesForTeam else null
        }

        groupedGames.sortedBy { it.first }
    }

    private suspend fun filterGenrePickup(
        allPrograms: List<EpgChannelWrapper>,
        genre: String,
        timeSetting: String,
        isExcludePaid: Boolean
    ): List<Pair<EpgProgram, String>> = withContext(Dispatchers.Default) {
        if (allPrograms.isEmpty()) return@withContext emptyList()

        val now = OffsetDateTime.now()
        val actualTimeSlot = if (timeSetting == "自動") {
            val h = now.hour
            if (h in 5..10) "朝" else if (h in 11..17) "昼" else "夜"
        } else {
            timeSetting
        }
        _genrePickupTimeSlot.value = actualTimeSlot

        allPrograms.flatMap { wrapper ->
            wrapper.programs.map { it to wrapper.channel.name }
        }.filter { (prog, _) ->
            val isGenre = prog.genres?.any { it.major.contains(genre) } == true
            if (!isGenre) return@filter false

            val isFreeCheckOk = if (isExcludePaid) prog.is_free else true
            if (!isFreeCheckOk) return@filter false

            val start = runCatching { OffsetDateTime.parse(prog.start_time) }.getOrNull()
                ?: return@filter false

            val t = start.toLocalTime()
            val isTimeMatch = when (actualTimeSlot) {
                "朝" -> !t.isBefore(LocalTime.of(5, 0)) && t.isBefore(LocalTime.of(11, 0))
                "昼" -> !t.isBefore(LocalTime.of(11, 0)) && t.isBefore(LocalTime.of(18, 0))
                else -> !t.isBefore(LocalTime.of(18, 0)) || t.isBefore(LocalTime.of(5, 0))
            }

            val isWithin24Hours = start.isBefore(now.plusHours(24))

            isTimeMatch && start.isAfter(now) && isWithin24Hours
        }.sortedBy { it.first.start_time }.take(15)
    }

    /**
     * バックエンドの疎通確認。実行中の要求があればその完了を待って合流し、
     * 同じチャンネル一覧取得を二重に走らせない。
     */
    private suspend fun performBackendHealthCheckOnce() {
        healthCheckJob?.takeIf { it.isActive }?.let {
            Log.d("Komorebi_Failsafe", "Health check already running. Joining.")
            it.join()
            return
        }
        val job = viewModelScope.launch { performBackendHealthCheck() }
        healthCheckJob = job
        job.join()
    }

    private suspend fun performBackendHealthCheck() {
        val currentBackend = settingsRepository.backendType.first()

        if (currentBackend == "KONOMITV") return
        try {
            liveProvider.getChannels()
            Log.i("Komorebi_Failsafe", "Health check passed for backend: $currentBackend")
        } catch (e: Throwable) {
            Log.e("Komorebi_Failsafe", "Health check FAILED for backend: $currentBackend", e)
            _isFallbackTriggered.value = true
            Log.w(
                "Komorebi_Failsafe",
                "Backend health check failed. Showing warning without overwriting settings."
            )
        }
    }

    init {
        viewModelScope.launch {
            combine(
                pickupGenreLabel,
                pickupTimeSetting,
                excludePaidBroadcasts,
                favoriteBaseballTeams,
                settingsRepository.backendType
            ) { genre, time, excludePaid, baseballTeams, backend ->
                listOf(genre, time, excludePaid, baseballTeams.toString(), backend)
            }
                .distinctUntilChanged()
                .onEach { values ->
                    val backend = values.last()
                    if (lastPickupBackend != backend) {
                        lastPickupBackend = backend
                        genrePickupJob?.cancel()
                        baseballDateJob?.cancel()
                        cachedBaseballPrograms = emptyList()
                        _genrePickupPrograms.value = emptyList()
                        _favoriteBaseballGames.value = emptyList()
                    }
                }
                .debounce(1500L)
                .collectLatest {
                    // 設定変更を確実に反映させるため、実行中のジョブは捨てて取り直す。
                    fetchAllTypeGenrePickup(force = true)
                }
        }

        // ★ 修正: アプリアップデート確認は急がないので、UI描画後（3秒後）に実行
        viewModelScope.launch {
            delay(3000)
            val receiveBeta = settingsRepository.receiveBetaUpdates.first()
            appUpdater.checkForUpdates(receiveBetaUpdates = receiveBeta)
        }

        // ★ 修正: バックエンドのヘルスチェックも、UIが立ち上がってから（1.5秒後）実行
        viewModelScope.launch {
            delay(1500)
            performBackendHealthCheckOnce()
        }
    }

    fun startUpdateDownload(apkUrl: String) {
        viewModelScope.launch {
            appUpdater.downloadAndInstallUpdate(apkUrl)
        }
    }

    fun dismissUpdate() {
        appUpdater.resetState()
    }

    /**
     * ホーム画面のデータを更新する。
     *
     * @param force 設定変更後など、間引きを無視して必ず更新したい場合に true を指定する。
     */
    fun refreshHomeData(force: Boolean = false) {
        // 実行中のものがあれば、それに任せて二重起動しない。
        if (homeRefreshJob?.isActive == true) {
            Log.d("HomeViewModel", "refreshHomeData: 実行中のため要求をスキップします")
            return
        }
        val now = System.currentTimeMillis()
        if (!force && now - lastHomeRefreshAt < HOME_REFRESH_MIN_INTERVAL_MS) {
            Log.d("HomeViewModel", "refreshHomeData: 直近に実行済みのため要求をスキップします")
            return
        }
        lastHomeRefreshAt = now

        homeRefreshJob = viewModelScope.launch {
            _isLoading.value = true
            try {
                performBackendHealthCheckOnce()

                try {
                    val backend = settingsRepository.backendType.first()
                    if (backend == "KONOMITV" || backend == "MIRAKURUN_ONLY") {
                        konomiRepository.getWatchHistory().onSuccess { apiHistoryList ->
                            val programIds =
                                apiHistoryList.mapNotNull { it.program.id.toIntOrNull() }
                            val existingEntitiesMap =
                                watchHistoryRepository.getHistoryEntitiesByIds(programIds, backend)
                                    .associateBy { it.id }
                            val entitiesToSave = apiHistoryList.mapNotNull { history ->
                                val programId =
                                    history.program.id.toIntOrNull() ?: return@mapNotNull null
                                val existingEntity = existingEntitiesMap[programId]
                                var newEntity = KonomiDataMapper.toEntity(history)
                                if (existingEntity != null) {
                                    newEntity = newEntity.copy(
                                        videoId = existingEntity.videoId,
                                        tileColumns = existingEntity.tileColumns,
                                        tileRows = existingEntity.tileRows,
                                        tileInterval = existingEntity.tileInterval,
                                        tileWidth = existingEntity.tileWidth,
                                        tileHeight = existingEntity.tileHeight
                                    )
                                }
                                newEntity
                            }
                            if (entitiesToSave.isNotEmpty()) watchHistoryRepository.saveAllToLocalHistory(
                                entitiesToSave, backend
                            )
                        }
                        konomiRepository.refreshUser()
                    }
                } catch (e: Exception) {
                    Log.w("HomeViewModel", "Failed to sync KonomiTV data. Skipping.", e)
                }

                fetchAllTypeGenrePickup()
            } catch (e: Exception) {
                Log.e("HomeViewModel", "Error refreshing home data", e)
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun saveLastChannel(channel: Channel) {
        viewModelScope.launch {
            lastChannelRepository.saveLastChannel(
                LastChannelEntity(
                    channelId = channel.id, name = channel.name, type = channel.type,
                    channelNumber = channel.channelNumber, networkId = channel.networkId,
                    serviceId = channel.serviceId, updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun clearLastChannelHistory() {
        viewModelScope.launch {
            try {
                lastChannelRepository.clearLastChannels()
            } catch (e: Exception) {
                Log.e("HomeViewModel", "Failed to clear last channels", e)
            }
        }
    }
}