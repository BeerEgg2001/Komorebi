package com.beeregg2001.komorebi.viewmodel

import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beeregg2001.komorebi.common.LiveChannelCategories
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.mapper.KonomiDataMapper
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.data.repository.LiveProvider
import com.beeregg2001.komorebi.data.repository.RecordProvider
import com.beeregg2001.komorebi.data.repository.WatchHistoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.OffsetDateTime
import javax.inject.Inject

@RequiresApi(Build.VERSION_CODES.O)
@HiltViewModel
class ChannelViewModel @Inject constructor(
    private val liveProvider: LiveProvider,
    private val recordProvider: RecordProvider,
    private val watchHistoryRepository: WatchHistoryRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading

    private val _liveRows = MutableStateFlow<List<LiveRowState>>(emptyList())
    val liveRows: StateFlow<List<LiveRowState>> = _liveRows.asStateFlow()

    private val _groupedChannels = MutableStateFlow<Map<String, List<Channel>>>(emptyMap())
    val groupedChannels: StateFlow<Map<String, List<Channel>>> = _groupedChannels

    private val baseballKeywords = listOf(
        "阪神", "タイガース", "広島", "カープ", "DeNA", "ベイスターズ",
        "巨人", "ジャイアンツ", "ヤクルト", "スワローズ", "中日", "ドラゴンズ",
        "オリックス", "バファローズ", "ロッテ", "マリーンズ", "ソフトバンク", "ホークス",
        "楽天", "イーグルス", "西武", "ライオンズ", "日本ハム", "ファイターズ", "プロ野球"
    )

    private val excludeKeywords = listOf(
        "プロ野球ニュース", "すぽると", "熱闘", "ダイジェスト", "ハイライト",
        "特集", "傑作選", "名勝負", "セレクション", "回顧", "伝説", "競馬"
    )

    private val matchKeywords = listOf(
        "ナイター", "デーゲーム", "ベースボール", "プロ野球中継", "実況中継",
        "ガオトラ", "オープン戦", "公式戦", "クライマックスシリーズ", "日本シリーズ"
    )

    private val versusSymbols = listOf("対", "×", "vs", "VS", "-", "ー")

    val baseballGroupedChannels: StateFlow<Map<String, List<Channel>>> =
        _groupedChannels.map { grouped ->
            grouped.mapValues { (_, channels) ->
                channels.filter { ch ->
                    val presentTitle = ch.programPresent?.title ?: ""
                    val presentDesc = ch.programPresent?.description ?: ""
                    val followingTitle = ch.programFollowing?.title ?: ""
                    val followingDesc = ch.programFollowing?.description ?: ""

                    fun isBaseballGame(title: String, desc: String): Boolean {
                        if (title.isBlank()) return false

                        val fullText = "$title $desc"

                        val hasKeyword = baseballKeywords.any { keyword ->
                            fullText.contains(keyword)
                        }
                        if (!hasKeyword) return false

                        val isExcluded = excludeKeywords.any { keyword ->
                            title.contains(keyword)
                        }
                        if (isExcluded) return false

                        val hasVersusSymbol = versusSymbols.any { title.contains(it) }
                        val hasGenericLiveWord =
                            title.contains("中継") || title.contains("生") || title.contains(
                                "LIVE",
                                ignoreCase = true
                            )

                        if (hasVersusSymbol && hasGenericLiveWord) return true

                        val isStrongMatch = matchKeywords.any { keyword ->
                            title.contains(keyword, ignoreCase = true) || desc.contains(
                                keyword,
                                ignoreCase = true
                            )
                        }
                        if (isStrongMatch) return true

                        if (title.length <= 15 && title.contains("プロ野球") && hasGenericLiveWord) return true

                        return false
                    }

                    isBaseballGame(presentTitle, presentDesc) || isBaseballGame(
                        followingTitle,
                        followingDesc
                    )
                }
            }.filterValues { it.isNotEmpty() }

        }
            .flowOn(Dispatchers.Default)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyMap()
            )

    private val _recentRecordings = MutableStateFlow<List<RecordedProgram>>(emptyList())
    val recentRecordings: StateFlow<List<RecordedProgram>> = _recentRecordings

    private val _isRecordingLoading = MutableStateFlow(true)
    val isRecordingLoading: StateFlow<Boolean> = _isRecordingLoading

    private val _connectionError = MutableStateFlow(false)
    val connectionError: StateFlow<Boolean> = _connectionError.asStateFlow()

    private var pollingJob: Job? = null
    private var progressUpdateJob: Job? = null
    private var fetchJob: Job? = null

    // ポーリング開始時の「データが古いので即時取得」用ジョブ。
    // startPolling() はタブ移動のたびに呼ばれるため、ポーリングループ本体
    // (pollingJob) と同じジョブに入れておくと、取得中でも cancel → やり直しに
    // なってしまう。取得そのものは別ジョブに分けて途中で捨てないようにする。
    private var initialPollFetchJob: Job? = null
    private var lastFetchedTimeMillis = 0L

    private var isPollingPaused = false

    private val logoCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private var observedBackend: String? = null
    private var backendGeneration = 0L
    private var loadingRequestId = 0L

    init {
        startPolling()
        startProgressUpdater()
        viewModelScope.launch {
            settingsRepository.backendType.distinctUntilChanged().collect { backend ->
                if (observedBackend == null) {
                    observedBackend = backend
                    return@collect
                }
                if (observedBackend != backend) {
                    observedBackend = backend
                    backendGeneration++
                    val wasPolling = pollingJob?.isActive == true
                    pollingJob?.cancel()
                    progressUpdateJob?.cancel()
                    initialPollFetchJob?.cancel()
                    fetchJob?.cancel()
                    _groupedChannels.value = emptyMap()
                    _liveRows.value = emptyList()
                    _connectionError.value = false
                    logoCache.clear()
                    lastFetchedTimeMillis = System.currentTimeMillis()
                    if (wasPolling) startPolling()
                    fetchChannels(force = true)
                }
            }
        }
    }

    fun setPollingPaused(paused: Boolean) {
        if (isPollingPaused != paused) {
            isPollingPaused = paused
            Log.d("ChannelViewModel", "Polling paused state changed to: $paused")
            if (!paused) {
                fetchChannels()
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private suspend fun transformToUiState(grouped: Map<String, List<Channel>>): List<LiveRowState> =
        withContext(Dispatchers.Default) {
            val now = System.currentTimeMillis()
            val orderedTypes = LiveChannelCategories.orderedTypes

            val sortedKeys = grouped.keys.sortedBy { key ->
                val index = orderedTypes.indexOf(key)
                if (index >= 0) index else Int.MAX_VALUE
            }

            sortedKeys.mapNotNull { type ->
                val channels = grouped[type] ?: return@mapNotNull null
                LiveRowState(
                    genreId = type,
                    genreLabel = LiveChannelCategories.label(type),
                    channels = channels.map { ch ->
                        val start = ch.programPresent?.startTime?.let {
                            runCatching {
                                OffsetDateTime.parse(it).toInstant().toEpochMilli()
                            }.getOrNull()
                        } ?: 0L
                        val dur = ch.programPresent?.duration ?: 0
                        val progress = if (start > 0 && dur > 0) {
                            ((now - start).toFloat() / (dur * 1000).toFloat()).coerceIn(0f, 1f)
                        } else 0f

                        UiChannelState(
                            channel = ch,
                            displayChannelId = ch.displayChannelId,
                            name = ch.name,
                            programTitle = ch.programPresent?.title ?: "放送休止中",
                            progress = progress,
                            hasProgram = ch.programPresent != null,
                            jikkyoForce = ch.jikkyoForce
                        )
                    }
                )
            }
        }

    @RequiresApi(Build.VERSION_CODES.O)
    private suspend fun fetchChannelsInternal(requestId: Long? = null) {
        // 先に中断するbackend読取を終え、定期取得の確認・採番を中断なしで行う。
        val requestBackend = settingsRepository.backendType.first()
        if (requestId == null && fetchJob?.isActive == true) return
        val generation = backendGeneration
        // 定期取得も強制取得も、最後に開始した要求だけが結果・エラーを公開する。
        val activeRequestId = requestId ?: ++loadingRequestId
        try {
            // 取得開始だけでは旧エラーを解除しない。最新要求の一覧確定後に解除する。
            val response = liveProvider.getChannels()

            // サブチャンネル非表示設定を取得
            val hideSubChannels = settingsRepository.hideSubChannels.first()

            val processed = withContext(Dispatchers.Default) {
                val rawChannels = listOfNotNull(
                    response.terrestrial, response.bs, response.cs, response.catv, response.sky, response.bs4k
                ).flatten()

                val allChannels = rawChannels.map { apiChannel ->
                    Channel(
                        id = apiChannel.id,
                        name = apiChannel.name,
                        type = apiChannel.type,
                        channelNumber = apiChannel.channelNumber,
                        networkId = apiChannel.networkId,
                        serviceId = apiChannel.serviceId,
                        transportStreamId = apiChannel.transportStreamId,
                        displayChannelId = apiChannel.displayChannelId ?: apiChannel.id,
                        isWatchable = apiChannel.isWatchable,
                        isDisplay = apiChannel.isDisplay,
                        programPresent = apiChannel.programPresent,
                        programFollowing = apiChannel.programFollowing,
                        remocon_Id = apiChannel.remocon_Id,
                        jikkyoForce = apiChannel.jikkyoForce,
                        is_subchannel = apiChannel.is_subchannel
                    )
                }

                val filteredChannels = if (hideSubChannels) {
                    allChannels.filter { !it.is_subchannel }
                } else {
                    allChannels
                }

                val hotCount = filteredChannels.count { (it.jikkyoForce ?: 0) > 0 }
                Log.i(
                    "ChannelViewModel",
                    "Fetched channels. Total: ${filteredChannels.size}, Hot(force > 0): $hotCount"
                )

                filteredChannels.filter { it.isDisplay }.groupBy { it.type }
            }

            val newRows = transformToUiState(processed)
            val currentBackend = settingsRepository.backendType.first()
            if (generation != backendGeneration || activeRequestId != loadingRequestId ||
                currentBackend != requestBackend) return
            if (_groupedChannels.value != processed) _groupedChannels.value = processed
            if (_liveRows.value != newRows) _liveRows.value = newRows
            _connectionError.value = false
            lastFetchedTimeMillis = System.currentTimeMillis()
        } catch (e: CancellationException) {
            Log.d("ChannelViewModel", "fetchChannelsInternal cancelled")
            throw e
        } catch (e: Throwable) {
            Log.e("ChannelViewModel", "Error fetching channels", e)
            val currentBackend = settingsRepository.backendType.first()
            if (generation == backendGeneration && activeRequestId == loadingRequestId &&
                currentBackend == requestBackend) {
                _connectionError.value = true
            }
        } finally {
            if (generation == backendGeneration && activeRequestId == loadingRequestId && requestId != null)
                _isLoading.value = false
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun startProgressUpdater() {
        progressUpdateJob?.cancel()
        progressUpdateJob = viewModelScope.launch {
            while (isActive) {
                delay(15_000L)
                if (_groupedChannels.value.isNotEmpty() && !isPollingPaused) {
                    val generation = backendGeneration
                    val backend = settingsRepository.backendType.first()
                    val newRows = transformToUiState(_groupedChannels.value)
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    if (generation != backendGeneration || settingsRepository.backendType.first() != backend) continue
                    // ★ 最適化: プログレスが進行した時のみUIに反映させる
                    if (_liveRows.value != newRows) {
                        _liveRows.value = newRows
                    }
                }
            }
        }
    }

    /**
     * チャンネル一覧を取得する。
     *
     * アプリ起動直後は
     *   1. init → startPolling() の「データが古いので即時取得」
     *   2. MainRootScreen の起動シーケンス
     *   3. HomeLauncherScreen の初回表示
     * という 3 箇所から、ほぼ同時に本メソッド相当の取得が要求されていた。
     * いずれも同じエンドポイントを叩くだけなので、同一の通信が最大 3 本並走し、
     * 非力な Android TV では起動直後の帯域と CPU を無駄に食い潰していた。
     *
     * 取得中の要求は既存のジョブに合流させ、通信を 1 本にまとめる。
     *
     * @param force 設定変更直後など、実行中のジョブを捨ててでも取り直したい場合に true。
     */
    @RequiresApi(Build.VERSION_CODES.O)
    fun fetchChannels(force: Boolean = false) {
        // 取得中の要求は既存ジョブに任せる(_isLoadingは既に true のまま)。
        if (!force && isFetchInFlight()) {
            Log.d("ChannelViewModel", "fetchChannels: 取得中のため要求をスキップします")
            return
        }
        val requestId = ++loadingRequestId
        _isLoading.value = true
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            fetchChannelsInternal(requestId)
        }
    }

    /**
     * fetchChannels() 由来・startPolling() 由来のどちらかで取得処理が進行中かどうか。
     * ポーリング側の初回取得も同じ通信なので、二重取得の判定に含める。
     */
    private fun isFetchInFlight(): Boolean =
        fetchJob?.isActive == true || initialPollFetchJob?.isActive == true

    fun fetchRecentRecordings() {
        _isRecordingLoading.value = true
        viewModelScope.launch {
            try {
                val response = recordProvider.getRecordedPrograms(page = 1)
                _recentRecordings.value = response.recordedPrograms
            } catch (e: Throwable) {
                Log.e("ChannelViewModel", "Error recordings", e)
            } finally {
                _isRecordingLoading.value = false
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun startPolling() {
        // stopPolling() は progressUpdateJob も止めるが、以前はこちらを再開していなかったため、
        // 一度でもライブ以外のタブへ移ると番組の進捗バーが二度と更新されなくなっていた。
        if (progressUpdateJob?.isActive != true) {
            startProgressUpdater()
        }

        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            if (System.currentTimeMillis() - lastFetchedTimeMillis > 60_000L && !isPollingPaused) {
                Log.i("ChannelViewModel", "Data is stale. Fetching immediately.")
                fetchChannelsInternal()
            }

            while (isActive) {
                val now = System.currentTimeMillis()
                val delayToNextMinute = 60_000L - (now % 60_000L)

                delay(delayToNextMinute + 1500L)

                if (isActive && !isPollingPaused) {
                    fetchChannelsInternal()
                } else if (isPollingPaused) {
                    Log.d("ChannelViewModel", "Polling skipped due to pause (Player active)")
                }
            }
        }
    }

    fun stopPolling() {
        pollingJob?.cancel()
        progressUpdateJob?.cancel()
    }

    override fun onCleared() {
        super.onCleared()
        stopPolling()
        fetchJob?.cancel()
    }

    fun saveToHistory(program: RecordedProgram) {
        viewModelScope.launch {
            val backend = settingsRepository.backendType.first()
            val entity = KonomiDataMapper.toEntity(program)
            watchHistoryRepository.saveToLocalHistory(entity, backend)
        }
    }

    suspend fun getChannelLogoUrl(channelId: String): String {
        logoCache[channelId]?.let { return it }
        return liveProvider.getChannelLogoUrl(channelId).also {
            logoCache[channelId] = it
        }
    }
}