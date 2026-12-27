package com.beeregg2001.komorebi.data.repository.epgstation

import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.EpgStationApi
import com.beeregg2001.komorebi.data.model.EpgChannel
import com.beeregg2001.komorebi.data.model.EpgChannelWrapper
import com.beeregg2001.komorebi.data.model.EpgProgram
import com.beeregg2001.komorebi.data.repository.EpgProvider
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** EPGStation の番組表を取得するリポジトリ。 */
@Singleton
class EpgStationEpgRepository @Inject constructor(
    private val settings: SettingsRepository,
    private val api: EpgStationApi,
    private val channelCache: EpgStationChannelCache
) : EpgProvider {
    /** 指定時間帯と放送種別の番組表を取得する。 */
    override suspend fun getEpgPrograms(
        startTime: String?,
        endTime: String?,
        channelType: String?
    ): List<EpgChannelWrapper> {
        return try {
            val start = startTime?.let(EpgStationDataMapper::fromIso8601)
                ?.takeIf { it > 0 } ?: System.currentTimeMillis()
            val end = endTime?.let(EpgStationDataMapper::fromIso8601)
                ?.takeIf { it > start } ?: start + 24 * 60 * 60 * 1000
            val type = channelType?.uppercase()
            val flags = EpgStationDataMapper.buildBroadcastFlags(type)
            val index = channelCache.getChannelIndex()

            // 期間を 1 日ごとに分けて順に取得し、そのつど変換して extended を落とす。
            // 一度に大量の番組を展開してメモリを使い切らないようにするため。
            val merged = LinkedHashMap<String, Pair<EpgChannel, LinkedHashMap<String, EpgProgram>>>()
            var cursor = start
            while (cursor < end) {
                val chunkEnd = minOf(cursor + DAY_MS, end)
                val schedules = api.getSchedules(
                    startAt = cursor,
                    endAt = chunkEnd,
                    broadcastFlags = flags
                )
                schedules.map { EpgStationDataMapper.toEpgWrapper(it, index) }.forEach { wrapper ->
                    val entry = merged.getOrPut(wrapper.channel.id) {
                        wrapper.channel to LinkedHashMap()
                    }
                    wrapper.programs.forEach { program ->
                        // 日の境界で重複して返る番組は id で除去する
                        if (!entry.second.containsKey(program.id)) {
                            entry.second[program.id] = if (program.extended == null) program
                            else program.copy(extended = null)
                        }
                    }
                }
                cursor = chunkEnd
            }

            merged.values.map { (channel, programs) ->
                EpgChannelWrapper(
                    channel = channel,
                    programs = programs.values.sortedBy { EpgStationDataMapper.fromIso8601(it.start_time) }
                )
            }.sortedBy { it.channel.channel_number }
        } catch (e: kotlinx.coroutines.CancellationException) {
            // キャンセルは通常のエラーに包まず、そのまま伝える
            throw e
        } catch (e: Exception) {
            throw Exception(
                "EPGStationからの番組表データ取得に失敗しました。\n[詳細]: ${e.message}",
                e
            )
        }
    }

    /** ピン留めされたチャンネルだけの番組表を返す。 */
    override suspend fun getPinnedEpgPrograms(pinnedChannelIds: String): List<EpgChannelWrapper> {
        val ids = pinnedChannelIds.split(',')
            .mapNotNull { EpgStationDataMapper.parseChannelId(it.trim()) }
            .toSet()
        return getEpgPrograms().filter {
            EpgStationDataMapper.parseChannelId(it.channel.id) in ids
        }
    }

    private companion object {
        /** 番組表取得を分割する単位（1日）。 */
        const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
