package com.beeregg2001.komorebi.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.map
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.local.dao.ChannelProjection
import com.beeregg2001.komorebi.data.local.dao.RecordedProgramDao
import com.beeregg2001.komorebi.data.local.dao.SeriesProjection
import com.beeregg2001.komorebi.data.mapper.RecordDataMapper
import com.beeregg2001.komorebi.data.model.ArchivedComment
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.repository.LiveProvider
import com.beeregg2001.komorebi.data.repository.epgstation.EpgStationRecordRepository
import com.beeregg2001.komorebi.data.repository.RecordProvider
import com.beeregg2001.komorebi.data.repository.ReserveProvider
import com.beeregg2001.komorebi.data.repository.WatchHistoryRepository
import com.beeregg2001.komorebi.data.sync.RecordSyncEngine
import com.beeregg2001.komorebi.data.sync.SyncProgress
import com.beeregg2001.komorebi.ui.video.components.RecordCategory
import com.beeregg2001.komorebi.util.TitleNormalizer
import com.beeregg2001.komorebi.common.UrlBuilder
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.time.Instant
import java.time.OffsetDateTime
import javax.inject.Inject

private const val TAG = "Komorebi_RecordVM"
private const val PREF_NAME = "search_history_pref"
private const val KEY_HISTORY = "history_list"

// ★ 追加: 録画リスト用のソート列挙型
enum class RecordSortType { DATE, TITLE, DURATION }
enum class RecordSortOrder { ASC, DESC }
enum class SeriesSortType { LAST_AIRED, TITLE, PROGRAM_COUNT, UNWATCHED_COUNT }

private data class FilterState(
    val category: RecordCategory,
    val channelId: String?,
    val genre: String?,
    val day: String?,
    val query: String,
    val sortType: RecordSortType,  // ★ 追加
    val sortOrder: RecordSortOrder, // ★ 追加
    val seriesId: Int? = null
)

data class SeriesInfo(
    val displayTitle: String,
    val searchKeyword: String,
    val programCount: Int,
    val representativeVideoId: Int,
    val isEpisodic: Boolean = false,
    val directThumbnailUrl: String? = null,
    val apiThumbnailUrl: String? = null,
    val lastAiredAt: String? = null,
    val seriesId: Int? = null,
    val seasonYear: Int? = null,
    val seasonName: String? = null,
    val unwatchedCount: Int = 0,
    val totalEpisodes: Int? = null,
    val isOnAir: Boolean = false
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class RecordViewModel @Inject constructor(
    private val liveProvider: LiveProvider,
    private val recordProvider: RecordProvider,
    private val epgStationRecordRepository: EpgStationRecordRepository,
    private val reserveProvider: ReserveProvider,
    private val historyRepository: WatchHistoryRepository,
    private val settingsRepository: SettingsRepository,
    private val syncEngine: RecordSyncEngine,
    private val programDao: RecordedProgramDao,
    @ApplicationContext private val context: Context
) : ViewModel() {

    val syncProgress: StateFlow<SyncProgress> = syncEngine.syncProgress

    private val _selectedCategory = MutableStateFlow(RecordCategory.ALL)
    val selectedCategory: StateFlow<RecordCategory> = _selectedCategory.asStateFlow()

    private val _selectedGenre = MutableStateFlow<String?>(null)
    val selectedGenre: StateFlow<String?> = _selectedGenre.asStateFlow()

    private val _selectedChannelId = MutableStateFlow<String?>(null)
    val selectedChannelId: StateFlow<String?> = _selectedChannelId.asStateFlow()

    private val _selectedDay = MutableStateFlow<String?>(null)
    val selectedDay: StateFlow<String?> = _selectedDay.asStateFlow()

    // ★ 追加: ソート状態の管理
    private val _sortType = MutableStateFlow(RecordSortType.DATE)
    val sortType: StateFlow<RecordSortType> = _sortType.asStateFlow()

    private val _sortOrder = MutableStateFlow(RecordSortOrder.DESC)
    val sortOrder: StateFlow<RecordSortOrder> = _sortOrder.asStateFlow()

    private val _activeSearchQuery = MutableStateFlow("")
    val activeSearchQuery: StateFlow<String> = _activeSearchQuery.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _categoryBeforeSearch = MutableStateFlow<RecordCategory?>(null)
    val categoryBeforeSearch: StateFlow<RecordCategory?> = _categoryBeforeSearch.asStateFlow()

    private val _selectedSeriesGenre = MutableStateFlow<String?>(null)
    val selectedSeriesGenre: StateFlow<String?> = _selectedSeriesGenre.asStateFlow()

    private val _manualListViewOverride = MutableStateFlow<Boolean?>(null)

    val isListView: StateFlow<Boolean> = combine(
        settingsRepository.defaultRecordListView,
        _manualListViewOverride
    ) { defaultType, manualOverride ->
        manualOverride ?: (defaultType == "LIST")
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    private val _isRecordingLoading = MutableStateFlow(false)
    val isRecordingLoading: StateFlow<Boolean> = _isRecordingLoading.asStateFlow()

    private val _isLoadingMore = MutableStateFlow(false)
    val isLoadingMore: StateFlow<Boolean> = _isLoadingMore.asStateFlow()

    private val _isSeriesLoading = MutableStateFlow(false)
    val isSeriesLoading: StateFlow<Boolean> = _isSeriesLoading.asStateFlow()

    private val _searchHistory = MutableStateFlow<List<String>>(emptyList())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    private val _availableGenres = MutableStateFlow<List<String>>(emptyList())
    val availableGenres: StateFlow<List<String>> = _availableGenres.asStateFlow()

    private val _groupedSeries = MutableStateFlow<Map<String, List<SeriesInfo>>>(emptyMap())
    val groupedSeries: StateFlow<Map<String, List<SeriesInfo>>> = _groupedSeries.asStateFlow()

    private val _availableSeasons = MutableStateFlow<List<Pair<Int, String>>>(emptyList())
    val availableSeasons: StateFlow<List<Pair<Int, String>>> = _availableSeasons.asStateFlow()
    private val _selectedSeason = MutableStateFlow<Pair<Int, String>?>(null)
    val selectedSeason: StateFlow<Pair<Int, String>?> = _selectedSeason.asStateFlow()
    private val _isOnAirOnly = MutableStateFlow(false)
    val isOnAirOnly: StateFlow<Boolean> = _isOnAirOnly.asStateFlow()
    private val _seriesSortType = MutableStateFlow(SeriesSortType.LAST_AIRED)
    val seriesSortType: StateFlow<SeriesSortType> = _seriesSortType.asStateFlow()
    private val _seriesSortOrder = MutableStateFlow(RecordSortOrder.DESC)
    val seriesSortOrder: StateFlow<RecordSortOrder> = _seriesSortOrder.asStateFlow()
    private var epgSeriesItems: List<com.beeregg2001.komorebi.data.model.EsSeriesListItem> = emptyList()
    private var epgLocalByTitle: Map<String, SeriesProjection> = emptyMap()
    private val _seriesSearch = MutableStateFlow(false)
    private val _selectedSeriesId = MutableStateFlow<Int?>(null)
    private val _seriesFocusProgramId = MutableStateFlow<Int?>(null)
    val seriesFocusProgramId: StateFlow<Int?> = _seriesFocusProgramId.asStateFlow()

    private val _groupedChannels =
        MutableStateFlow<Map<String, List<Pair<String, String>>>>(emptyMap())
    val groupedChannels: StateFlow<Map<String, List<Pair<String, String>>>> =
        _groupedChannels.asStateFlow()

    private var currentSearchQuery: String = ""
    private var epgStationIp: String = ""
    private var epgStationPort: String = "8888"

    private val _programDetail = MutableStateFlow<RecordedProgram?>(null)
    val programDetail: StateFlow<RecordedProgram?> = _programDetail.asStateFlow()

    private var detailFetchJob: Job? = null

    fun clearSyncError() {
        syncEngine.clearError()
    }

    fun fetchProgramDetail(videoId: Int) {
        detailFetchJob?.cancel()
        detailFetchJob = viewModelScope.launch(Dispatchers.IO) {
            val generation = syncEngine.recordCacheGeneration.value
            val backend = settingsRepository.backendType.first()
            delay(300)
            if (!syncEngine.recordCacheReady.value ||
                syncEngine.recordCacheGeneration.value != generation ||
                settingsRepository.backendType.first() != backend) return@launch
            recordProvider.getRecordedProgram(videoId).onSuccess {
                val backendAfterFetch = settingsRepository.backendType.first()
                synchronized(syncEngine.recordPublicationLock) {
                    if (syncEngine.recordCacheReady.value &&
                        syncEngine.recordCacheGeneration.value == generation &&
                        backendAfterFetch == backend) _programDetail.value = it
                }
            }.onFailure { Log.e(TAG, "Failed to fetch program detail", it) }
        }
    }

    fun clearProgramDetail() {
        _programDetail.value = null
    }

    val recentRecordings: StateFlow<List<RecordedProgram>> = combine(
        programDao.getRecentRecordingsFlow(), syncEngine.recordCacheReady
    ) { entities, ready ->
        if (ready) entities.map { RecordDataMapper.toDomainModel(it) } else emptyList()
    }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    init {
        loadSearchHistory()
        viewModelScope.launch {
            syncEngine.recordCacheReady.collect { ready ->
                if (!ready) synchronized(syncEngine.recordPublicationLock) {
                    detailFetchJob?.cancel()
                    _programDetail.value = null
                    _groupedSeries.value = emptyMap()
                    _groupedChannels.value = emptyMap()
                    epgSeriesItems = emptyList()
                }
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            combine(
                syncEngine.syncProgress.map { it.isSyncing }.distinctUntilChanged(),
                syncEngine.recordCacheReady,
                syncEngine.recordCacheGeneration,
                settingsRepository.backendType
            ) { isSyncing, ready, generation, backend ->
                if (!isSyncing && ready) generation to backend else null
            }
                .distinctUntilChanged()
                .collect { owner ->
                    if (owner != null) {
                        val (generation, requestedBackend) = owner
                        val seriesList = programDao.getGroupedSeries()
                        val channelsList = programDao.getDistinctChannels()
                        if (syncEngine.recordCacheReady.value &&
                            syncEngine.recordCacheGeneration.value == generation &&
                            settingsRepository.backendType.first() == requestedBackend &&
                            (requestedBackend == "EPGSTATION" || seriesList.isNotEmpty() || channelsList.isNotEmpty())) {
                            if (requestedBackend == "EPGSTATION") {
                                epgStationIp = settingsRepository.epgStationIp.first()
                                epgStationPort = settingsRepository.epgStationPort.first()
                                val apiSeries = epgStationRecordRepository.getSeriesList()
                                val backendAfterFetch = settingsRepository.backendType.first()
                                synchronized(syncEngine.recordPublicationLock) {
                                    if (syncEngine.recordCacheReady.value &&
                                        syncEngine.recordCacheGeneration.value == generation &&
                                        backendAfterFetch == requestedBackend) {
                                        if (apiSeries != null) {
                                            epgSeriesItems = apiSeries
                                            buildEpgSeriesAndChannelMaps(apiSeries, seriesList, channelsList)
                                        } else buildSeriesAndChannelMaps(seriesList, channelsList)
                                    }
                                }
                            } else {
                                val backendBeforePublication = settingsRepository.backendType.first()
                                synchronized(syncEngine.recordPublicationLock) {
                                    if (syncEngine.recordCacheReady.value &&
                                        syncEngine.recordCacheGeneration.value == generation &&
                                        backendBeforePublication == requestedBackend)
                                        buildSeriesAndChannelMaps(seriesList, channelsList)
                                }
                            }
                        }
                    }
                }
        }

        viewModelScope.launch {
            // 初期設定(バックエンドの接続先)が未完了のうちは、同期しても接続先が無いため
            // 必ず失敗する。インストール直後の初回起動では「初期設定が必要です」の案内と
            // 同期失敗ダイアログが重なって表示され、設定画面へ進むのに決定キーを
            // 2 回押す必要がある状態になっていた。
            // isInitialized が true になるまで待つことで、無駄な通信とエラー記録を防ぐ。
            // 設定が完了した時点でこの待機が解けるため、初期設定直後にそのまま同期が始まる。
            settingsRepository.isInitialized.first { it }

            // 録画一覧の同期はネットワーク・Room 書き込みともに重い。
            //
            // 初回構築が終わっていない場合はこの同期自体が起動のクリティカルパス
            // (ローディング画面に進捗が出る) なので早めに始める。
            // 一方、構築済みの通常起動では差分確認にすぎないため、ホーム画面が
            // 描画されてフォーカスが落ち着くまで待ってから始める。ここで
            // 起動直後に走らせると、Room への書き込みのたびに録画一覧の Flow が
            // 発火し、ホーム画面の初回描画と CPU / ディスクを奪い合って
            // 「起動直後だけ操作が極端に重い」状態を作っていた。
            val alreadyBuilt = syncEngine.isInitialBuildCompleted()
            delay(if (alreadyBuilt) 6000L else 1500L)
            syncEngine.launchSyncAllRecords()
        }
    }

    fun handleBackNavigation(onExit: () -> Unit) {
        when {
            _activeSearchQuery.value.isNotEmpty() -> clearSearch()
            _selectedCategory.value != RecordCategory.ALL -> updateCategory(RecordCategory.ALL)
            else -> onExit()
        }
    }

    fun triggerSmartSync() {
        syncEngine.launchSmartSync()
    }

    // ★ 修正: ソート状態も Pager のトリガーとして Combine に含める
    val pagedRecordings: Flow<PagingData<RecordedProgram>> = combine(
        combine(
            _selectedCategory,
            _selectedChannelId,
            _selectedGenre,
            _selectedDay,
            _activeSearchQuery
        ) { c, ch, g, d, q ->
            FilterState(c, ch, g, d, q, RecordSortType.DATE, RecordSortOrder.DESC)
        }.combine(_selectedSeriesId) { state, seriesId -> state.copy(seriesId = seriesId) },
        _sortType,
        _sortOrder
    ) { partialState, type, order ->
        partialState.copy(sortType = type, sortOrder = order)
    }.combine(syncEngine.recordCacheReady) { state, ready ->
        state to ready
    }.flatMapLatest { (state, ready) ->
        if (!ready) flowOf(PagingData.empty<RecordedProgram>())
        else flow {
            emit(PagingData.empty<RecordedProgram>())
            delay(50)

            val pager = Pager(
                config = PagingConfig(
                    pageSize = 30,
                    prefetchDistance = 10,
                    initialLoadSize = 20,
                    enablePlaceholders = true
                )
            ) {
                val isDesc = state.sortOrder == RecordSortOrder.DESC

                when {
                    state.seriesId != null && _seriesSearch.value -> programDao.searchSeriesPagingSourceById(state.seriesId)
                    // 検索やカテゴリ指定時はソートボタンを非表示にするため、デフォルトの降順クエリを使う
                    state.query.isNotBlank() -> if (_seriesSearch.value) programDao.searchSeriesPagingSource(state.query) else programDao.searchPagingSource(state.query)
                    state.category == RecordCategory.CHANNEL && !state.channelId.isNullOrEmpty() -> programDao.getPagingSourceByChannel(
                        state.channelId
                    )

                    state.category == RecordCategory.GENRE && !state.genre.isNullOrEmpty() -> programDao.getPagingSourceByGenre(
                        state.genre
                    )

                    state.category == RecordCategory.TIME && !state.day.isNullOrEmpty() -> {
                        val dayOfWeekStr = when (state.day.replace("曜日", "")) {
                            "日" -> "0"; "月" -> "1"; "火" -> "2"; "水" -> "3"
                            "木" -> "4"; "金" -> "5"; "土" -> "6"; else -> "0"
                        }
                        programDao.getPagingSourceByDayOfWeek(dayOfWeekStr)
                    }

                    // ★「未視聴」の場合、選択されたソート条件に応じてDaoを切り替える
                    state.category == RecordCategory.UNWATCHED -> {
                        when (state.sortType) {
                            RecordSortType.DATE -> if (isDesc) programDao.getUnwatched_DateDesc() else programDao.getUnwatched_DateAsc()
                            RecordSortType.TITLE -> if (isDesc) programDao.getUnwatched_TitleDesc() else programDao.getUnwatched_TitleAsc()
                            RecordSortType.DURATION -> if (isDesc) programDao.getUnwatched_DurationDesc() else programDao.getUnwatched_DurationAsc()
                        }
                    }

                    // ★「全ての録画」の場合、選択されたソート条件に応じてDaoを切り替える
                    else -> {
                        when (state.sortType) {
                            RecordSortType.DATE -> if (isDesc) programDao.getAll_DateDesc() else programDao.getAll_DateAsc()
                            RecordSortType.TITLE -> if (isDesc) programDao.getAll_TitleDesc() else programDao.getAll_TitleAsc()
                            RecordSortType.DURATION -> if (isDesc) programDao.getAll_DurationDesc() else programDao.getAll_DurationAsc()
                        }
                    }
                }
            }

            emitAll(pager.flow.map { pagingData ->
                pagingData.map { entity -> RecordDataMapper.toDomainModel(entity) }
            })
        }
    }.cachedIn(viewModelScope)

    // ★ 追加: メニューから指定されたソート条件を適用する
    fun setSort(type: RecordSortType, order: RecordSortOrder) {
        _sortType.value = type
        _sortOrder.value = order
    }

    fun updateListView(isList: Boolean) {
        _manualListViewOverride.value = isList
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateSeriesGenre(genre: String?) {
        _selectedSeriesGenre.value = genre
    }

    fun updateCategory(category: RecordCategory) {
        if (_selectedCategory.value == category) return
        _selectedCategory.value = category
        _selectedGenre.value = null
        _selectedChannelId.value = null
        _selectedDay.value = null
        _selectedSeriesId.value = null
        if (category == RecordCategory.SERIES) buildSeriesIndex()
    }

    fun updateGenre(genre: String?) {
        _selectedGenre.value = genre
        _selectedCategory.value = RecordCategory.GENRE
    }

    fun updateDay(day: String?) {
        _selectedDay.value = day
        _selectedCategory.value = RecordCategory.TIME
    }

    fun updateChannel(channelId: String?) {
        _selectedChannelId.value = channelId
        _selectedCategory.value = RecordCategory.CHANNEL
        _selectedGenre.value = null
        _selectedDay.value = null
        currentSearchQuery = ""
    }

    fun searchRecordings(query: String) {
        if (_activeSearchQuery.value.isEmpty() && query.isNotEmpty()) {
            _categoryBeforeSearch.value = _selectedCategory.value
        }
        _seriesSearch.value = false
        _selectedSeriesId.value = null
        _activeSearchQuery.value = query
        _searchQuery.value = query
        currentSearchQuery = query
        if (query.isNotBlank()) addSearchHistory(query)
        _selectedCategory.value = RecordCategory.ALL
        _selectedGenre.value = null
        _selectedChannelId.value = null
        _selectedDay.value = null
    }

    fun clearSearch() {
        _seriesSearch.value = false
        _selectedSeriesId.value = null
        _activeSearchQuery.value = ""
        _searchQuery.value = ""
        currentSearchQuery = ""
        _categoryBeforeSearch.value?.let {
            _selectedCategory.value = it
            _categoryBeforeSearch.value = null
        } ?: run { _selectedCategory.value = RecordCategory.ALL }
    }

    fun fetchRecentRecordings(forceRefresh: Boolean = false) {
        syncEngine.launchSyncAllRecords(forceFullSync = forceRefresh)
    }

    fun loadNextPage() {}

    private fun loadSearchHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                val jsonString = prefs.getString(KEY_HISTORY, "[]")
                val jsonArray = JSONArray(jsonString)
                val list = ArrayList<String>()
                for (i in 0 until jsonArray.length()) list.add(jsonArray.getString(i))
                _searchHistory.value = list
            } catch (e: Exception) {
                _searchHistory.value = emptyList()
            }
        }
    }

    private fun addSearchHistory(query: String) {
        val currentList = _searchHistory.value.toMutableList()
        currentList.remove(query); currentList.add(0, query)
        if (currentList.size > 5) currentList.removeAt(currentList.lastIndex)
        _searchHistory.value = currentList
        saveSearchHistory(currentList)
    }

    fun removeSearchHistory(query: String) {
        val currentList = _searchHistory.value.toMutableList()
        if (currentList.remove(query)) {
            _searchHistory.value = currentList
            saveSearchHistory(currentList)
        }
    }

    private fun saveSearchHistory(list: List<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                val jsonArray = JSONArray(list)
                prefs.edit().putString(KEY_HISTORY, jsonArray.toString()).apply()
            } catch (e: Exception) {
            }
        }
    }

    fun updateWatchHistory(program: RecordedProgram, positionSeconds: Double) {
        viewModelScope.launch {
            val backend = settingsRepository.backendType.first()
            historyRepository.saveWatchHistory(program, positionSeconds, backend)
        }
    }

    val recordHistoryAvailable: StateFlow<Boolean> = syncEngine.recordCacheReady
    private val _historyResumeError = MutableStateFlow<String?>(null)
    val historyResumeError: StateFlow<String?> = _historyResumeError.asStateFlow()

    fun clearHistoryResumeError() { _historyResumeError.value = null }

    /** 履歴の出所と録画実体を確かめる。表示上限20件には依存しない。 */
    suspend fun getResumableHistoryProgram(
        programId: Int, backend: String
    ): RecordedProgram? {
        _historyResumeError.value = null
        if (settingsRepository.backendType.first() != backend) {
            _historyResumeError.value = "録画履歴の取得元が現在のバックエンドと一致しません。"
            return null
        }
        val generation = syncEngine.recordCacheGeneration.value
        val saved = historyRepository.getHistoryEntityById(programId, backend)
        if (syncEngine.recordCacheGeneration.value != generation ||
            settingsRepository.backendType.first() != backend) {
            _historyResumeError.value = "バックエンドが変更されたため、履歴からの再生を中止しました。"
            return null
        }
        if (saved == null) {
            _historyResumeError.value = "視聴履歴が見つかりません。"
            return null
        }
        val entity = if (syncEngine.recordCacheReady.value)
            programDao.getById(programId) else null
        if (syncEngine.recordCacheGeneration.value != generation ||
            settingsRepository.backendType.first() != backend) {
            _historyResumeError.value = "バックエンドが変更されたため、履歴からの再生を中止しました。"
            return null
        }
        // 同じバックエンドの履歴と確認できれば、Roomに未同期でも元サーバーの
        // 詳細APIで実体を確認する。IDが他backendの録画を指す推測再生はしない。
        val remote = if (entity == null) {
            try {
                recordProvider.getRecordedProgram(programId).getOrNull()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        } else null
        if (syncEngine.recordCacheGeneration.value != generation ||
            settingsRepository.backendType.first() != backend ||
            (entity != null && !syncEngine.recordCacheReady.value)) {
            _historyResumeError.value = "バックエンドが変更されたため、履歴からの再生を中止しました。"
            return null
        }
        val program = if (entity != null) RecordDataMapper.toDomainModel(entity) else remote
        if (program == null || program.id != programId) {
            _historyResumeError.value = "録画詳細を取得できません。接続先と録画の状態を確認してください。"
            return null
        }
        return program.copy(playbackPosition = saved.playbackPosition)
    }

    fun clearWatchHistory() {
        viewModelScope.launch {
            try {
                historyRepository.clearWatchHistory()
            } catch (e: Exception) {
            }
        }
    }

    suspend fun getArchivedComments(videoId: Int): List<ArchivedComment> {
        return withContext(Dispatchers.IO) {
            recordProvider.getArchivedJikkyo(videoId).getOrDefault(emptyList()).sortedBy { it.time }
        }
    }

    fun buildSeriesIndex() {}

    fun setSeasonFilter(season: Pair<Int, String>?) {
        _selectedSeason.value = season
        rebuildEpgSeries()
    }

    fun setOnAirOnly(enabled: Boolean) {
        _isOnAirOnly.value = enabled
        rebuildEpgSeries()
    }

    fun setSeriesSort(type: SeriesSortType, order: RecordSortOrder) {
        _seriesSortType.value = type
        _seriesSortOrder.value = order
        if (epgSeriesItems.isEmpty()) {
            _groupedSeries.value = _groupedSeries.value.mapValues { (_, series) -> sortSeries(series) }
        } else {
            rebuildEpgSeries()
        }
    }

    fun sortSeriesForDisplay(series: List<SeriesInfo>): List<SeriesInfo> = sortSeries(series)

    fun searchSeries(title: String) = searchSeries(null, title)

    fun searchSeries(seriesId: Int?, title: String) {
        _seriesSearch.value = true
        _selectedSeriesId.value = seriesId
        _activeSearchQuery.value = TitleNormalizer.toSqlSearchQuery(title)
        _searchQuery.value = _activeSearchQuery.value
        currentSearchQuery = _activeSearchQuery.value
        viewModelScope.launch(Dispatchers.IO) {
            _seriesFocusProgramId.value = seriesId?.let { programDao.getSeriesFocusProgramIdById(it) }
                ?: programDao.getSeriesFocusProgramId(_activeSearchQuery.value)
        }
        _selectedCategory.value = RecordCategory.ALL
    }

    private fun buildEpgSeriesAndChannelMaps(
        items: List<com.beeregg2001.komorebi.data.model.EsSeriesListItem>,
        localSeries: List<SeriesProjection>,
        channelsList: List<ChannelProjection>
    ) {
        _isSeriesLoading.value = true
        try {
            // シリーズ一覧は EPGStation 由来だが、チャンネル絞り込みはローカルの録画情報から作る。
            buildChannelMap(channelsList)
            val localByTitle = localSeries.associateBy { it.seriesName }
            _availableSeasons.value = items.mapNotNull { item ->
                item.seasonYear?.let { year ->
                    item.seasonName?.let { name -> year to name }
                }
            }.distinct()
                .sortedWith(compareByDescending<Pair<Int, String>> { it.first }.thenBy { it.second })
            epgLocalByTitle = localByTitle
            rebuildEpgSeries(localByTitle)
        } catch (e: Exception) {
            // 例外でローディング表示が固まらないように必ず握って落とす
            Log.e(TAG, "EPGStation Series Map Build Error", e)
        } finally {
            _isSeriesLoading.value = false
        }
    }

    private fun rebuildEpgSeries(localByTitle: Map<String, SeriesProjection> = emptyMap()) {
        if (epgSeriesItems.isEmpty()) return
        val localMap = if (localByTitle.isEmpty()) epgLocalByTitle else localByTitle
        val selected = _selectedSeason.value
        val filtered = epgSeriesItems.filter { item ->
            (selected == null || item.seasonYear == selected.first && item.seasonName == selected.second) &&
                (!_isOnAirOnly.value || item.isOnAir)
        }
        val grouped = mutableMapOf<String, MutableList<SeriesInfo>>()
        filtered.forEach { item ->
            val local = localMap[item.title]
            val genre = local?.genres?.firstOrNull()?.major ?: "その他"
            grouped.getOrPut(genre) { mutableListOf() }.add(
                SeriesInfo(
                    displayTitle = item.title,
                    searchKeyword = TitleNormalizer.toSqlSearchQuery(item.title),
                    programCount = item.recordedCount,
                    representativeVideoId = local?.representativeVideoId ?: 0,
                    isEpisodic = true,
                    directThumbnailUrl = null,
                    apiThumbnailUrl = if (item.hasImage) {
                        UrlBuilder.getEpgStationSeriesImageUrl(
                            epgStationIp,
                            epgStationPort,
                            item.id
                        )
                    } else null,
                    seriesId = item.id,
                    lastAiredAt = item.lastAiredAt?.toString(),
                    seasonYear = item.seasonYear,
                    seasonName = item.seasonName,
                    unwatchedCount = item.unwatchedCount,
                    totalEpisodes = item.totalEpisodes,
                    isOnAir = item.isOnAir
                )
            )
        }
        _availableGenres.value = grouped.keys.sorted()
        _groupedSeries.value = grouped
            .toSortedMap()
            .mapValues { (_, series) -> sortSeries(series) }
    }

    /**
     * 録画のチャンネル絞り込みペイン用のマップを組み立てる。
     * シリーズ一覧をどこから作るか (ローカル集計 / EPGStation API) に関係なく必要なので切り出してある。
     */
    private fun buildChannelMap(channelsList: List<ChannelProjection>) {
        val allChannelMap =
            mutableMapOf<String, MutableMap<String, Triple<String, String, String>>>()
        channelsList.forEach { ch ->
            val type = if (ch.channelType == "GR") "地デジ" else ch.channelType ?: "その他"
            val channelTypeMap = allChannelMap.getOrPut(type) { mutableMapOf() }
            if (!channelTypeMap.containsKey(ch.channelId)) {
                channelTypeMap[ch.channelId] =
                    Triple(ch.channelName ?: "", ch.channelId, ch.channelId)
            }
        }

        val typePriority = listOf("地デジ", "BS", "BS4K", "CS", "SKY", "その他")
        val extractNumber = { idStr: String ->
            Regex("\\d+").find(idStr)?.value?.toIntOrNull() ?: Int.MAX_VALUE
        }
        _groupedChannels.value = allChannelMap.entries
            .sortedBy { (type, _) ->
                typePriority.indexOf(type).let { if (it != -1) it else typePriority.size }
            }
            .associate { entry ->
                entry.key to entry.value.values.sortedWith(
                    compareBy({ extractNumber(it.third) }, { it.third })
                ).map { Pair(it.first, it.second) }
            }
    }

    private fun buildSeriesAndChannelMaps(
        seriesList: List<SeriesProjection>,
        channelsList: List<ChannelProjection>
    ) {
        _isSeriesLoading.value = true
        try {
            buildChannelMap(channelsList)

            val genresSet = mutableSetOf<String>()
            val finalGroupedSeries = mutableMapOf<String, MutableList<SeriesInfo>>()

            seriesList.forEach { proj ->
                if (proj.programCount >= 2 || proj.isEpisodic) {
                    val majorGenre = proj.genres?.firstOrNull()?.major ?: "その他"
                    genresSet.add(majorGenre)

                    val searchKeyword = TitleNormalizer.toSqlSearchQuery(proj.seriesName)

                    val seriesInfo = SeriesInfo(
                        displayTitle = proj.seriesName,
                        searchKeyword = searchKeyword,
                        programCount = proj.programCount,
                        representativeVideoId = proj.representativeVideoId,
                        isEpisodic = proj.isEpisodic,
                        directThumbnailUrl = proj.directThumbnailUrl,
                        apiThumbnailUrl = proj.apiThumbnailUrl,
                        lastAiredAt = proj.lastAiredAt
                    )

                    val list = finalGroupedSeries.getOrPut(majorGenre) { mutableListOf() }
                    list.add(seriesInfo)
                }
            }

            _availableGenres.value = genresSet.sorted()

            _groupedSeries.value = finalGroupedSeries.toSortedMap().mapValues { (_, series) ->
                sortSeries(series)
            }.filterValues { it.isNotEmpty() }

        } catch (e: Exception) {
            Log.e(TAG, "Map Build Error", e)
        } finally {
            _isSeriesLoading.value = false
        }
    }

    private fun sortSeries(series: List<SeriesInfo>): List<SeriesInfo> {
        val comparator = when (_seriesSortType.value) {
            SeriesSortType.LAST_AIRED -> compareBy<SeriesInfo> { lastAiredAtKey(it.lastAiredAt) }
            SeriesSortType.TITLE -> compareBy<SeriesInfo> { it.displayTitle.lowercase() }
            SeriesSortType.PROGRAM_COUNT -> compareBy { it.programCount }
            SeriesSortType.UNWATCHED_COUNT -> compareBy { it.unwatchedCount }
        }
        return if (_seriesSortOrder.value == RecordSortOrder.ASC) {
            series.sortedWith(comparator)
        } else {
            series.sortedWith(comparator.reversed())
        }
    }

    private fun lastAiredAtKey(value: String?): Long {
        value?.toLongOrNull()?.let { return it }
        return runCatching { Instant.parse(value).toEpochMilli() }
            .recoverCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }
            .getOrDefault(0L)
    }
}
