@file:OptIn(ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.main

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.ColdStartDiag
import com.beeregg2001.komorebi.ui.home.LoadingScreen
import com.beeregg2001.komorebi.ui.live.LivePlayerScreen
import com.beeregg2001.komorebi.ui.video.player.VideoPlayerScreen
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.RecordedVideo
import com.beeregg2001.komorebi.viewmodel.*
import com.beeregg2001.komorebi.ui.theme.AppTheme
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.util.UpdateState
import com.beeregg2001.komorebi.ui.theme.getSeasonalBackgroundBrush
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalTime
import androidx.compose.runtime.collectAsState
import androidx.media3.common.util.Log

private const val TAG = "MainRootScreen"

@UnstableApi
@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun MainRootScreen(
    channelViewModel: ChannelViewModel,
    epgViewModel: EpgViewModel,
    homeViewModel: HomeViewModel,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    recordViewModel: RecordViewModel,
    reserveViewModel: ReserveViewModel = hiltViewModel(),
    aiConciergeViewModel: AiConciergeViewModel = hiltViewModel(),
    onExitApp: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = rememberMainRootState()
    // 後続の選局を古い非同期録画履歴再開で上書きしないための世代。
    val recordedSelectionEpoch = remember { mutableIntStateOf(0) }

    // =========================================================================================
    // ★ 追加: アプリのバックグラウンド移行（スリープ）と復帰を検知する機構
    // =========================================================================================
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var isAppInForeground by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    // 別のアプリを開いた、またはホーム画面に戻ってアプリが裏に回った（スリープ状態）
                    isAppInForeground = false
                }

                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                    // アプリ画面に戻ってきた時（かつ、一度裏に回っていた場合のみ実行）
                    if (!isAppInForeground) {
                        isAppInForeground = true

                        Log.i(
                            "KomorebiLifecycle",
                            "アプリがバックグラウンドから復帰しました。データをリフレッシュします。"
                        )

                        // 1. プロ野球タブやホーム画面のデータを最新に更新する
                        homeViewModel.refreshHomeData()
                        channelViewModel.fetchChannels()

                        // 2. プレイヤー（ライブ・ビデオ・SMB）を開いたまま裏に行っていた場合、強制的にホーム画面に戻す
                        if (state.selectedChannel != null || state.selectedProgram != null || state.selectedSmbItem != null) {
                            state.selectedChannel = null
                            state.selectedProgram = null
                            state.selectedSmbItem = null
                            state.isMiniPlayerMode = false
                            state.isReturningFromPlayer = true // ホーム画面側で適切にフォーカスを復元させる
                        }
                    }
                }

                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // =========================================================================================

    val timeFormat by settingsViewModel.timeFormat.collectAsState()
    val geminiApiKey by settingsViewModel.geminiApiKey.collectAsState(initial = "")

    val closeAiConcierge = { restoreFocus: Boolean ->
        state.isAiConciergeOpen = false
        aiConciergeViewModel.resetState()

        if (restoreFocus) {
            if (state.currentTabIndex == 3) epgViewModel.triggerRestore()
            else state.aiFocusReturnTick++
        }
        epgViewModel.clearSearch()
    }

    val backendType by homeViewModel.backendType.collectAsState()
    var previouslyAppliedBackend by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(backendType) {
        if (previouslyAppliedBackend != null && previouslyAppliedBackend != backendType) {
            if (state.selectedChannel != null ||
                (state.selectedProgram != null && state.selectedSmbItem == null)) {
                state.isMiniPlayerMode = false
            }
            if (state.selectedSmbItem == null) {
                state.selectedProgram = null
                state.lastSelectedProgramId = null
            }
            state.selectedChannel = null
            state.lastSelectedChannelId = null
            state.isReturningFromPlayer = false
            state.playerShowOverlay = false
        }
        previouslyAppliedBackend = backendType
        state.backendType = backendType
    }

    val favoriteBaseballTeams by homeViewModel.favoriteBaseballTeams.collectAsState()
    val tabs = remember(backendType, favoriteBaseballTeams) {
        visibleHomeTabs(backendType, favoriteBaseballTeams.isNotEmpty())
    }

    val safeTabIndex = state.currentTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))

    LaunchedEffect(tabs.size) {
        if (state.currentTabIndex >= tabs.size) state.currentTabIndex = 0
    }

    LaunchedEffect(Unit) {
        aiConciergeViewModel.pendingAction.collect { action ->
            when (action) {
                is AiConciergeAction.PlayLive -> {
                    closeAiConcierge(false)
                    val target = channelViewModel.groupedChannels.value.values.flatten()
                        .find { it.id == action.channelId }
                    if (target != null) {
                        state.selectedProgram = null; state.selectedSmbItem = null
                        state.isPlayerMiniListOpen = false; state.playerIsSubMenuOpen = false
                        state.isPlayerSubMenuOpen = false; state.isPlayerSceneSearchOpen = false
                        state.isMiniPlayerMode = false
                        state.hasAppliedStartupChannel = true
                        state.selectedChannel = target; state.lastSelectedChannelId = target.id
                        homeViewModel.saveLastChannel(target); state.isReturningFromPlayer = false
                    }
                }

                is AiConciergeAction.PlayRecorded -> {
                    closeAiConcierge(false)
                    val target =
                        recordViewModel.recentRecordings.value.find { it.id == action.videoId }
                    if (target != null) {
                        state.selectedChannel = null; state.selectedSmbItem = null
                        state.isPlayerMiniListOpen = false; state.playerIsSubMenuOpen = false
                        state.isPlayerSubMenuOpen = false; state.isPlayerSceneSearchOpen = false
                        state.isMiniPlayerMode = false
                        state.initialPlaybackPositionMs = 0L; state.selectedProgram = target
                        state.lastSelectedProgramId = target.id.toString()
                        state.showPlayerControls = true; state.isReturningFromPlayer = false
                    }
                }

                is AiConciergeAction.SearchEpg -> {
                    closeAiConcierge(false)
                    val isOnlyDate =
                        action.keyword.isBlank() && action.genre.isBlank() && action.date.isNotBlank() && !action.isLiveOnly && action.channelName.isBlank()
                    if (isOnlyDate) {
                        try {
                            val parsedDate =
                                java.time.LocalDate.parse(action.date.replace("/", "-"))
                            val jumpTime = java.time.OffsetDateTime.now().withYear(parsedDate.year)
                                .withMonth(parsedDate.monthValue)
                                .withDayOfMonth(parsedDate.dayOfMonth).withHour(4).withMinute(0)
                                .withSecond(0).withNano(0)
                            epgViewModel.updateTargetTime(jumpTime)
                            val tabIndex = tabs.indexOf("番組表")
                            if (tabIndex != -1) state.currentTabIndex = tabIndex
                            state.toastMessage = "${action.date} の番組表に移動しました"
                        } catch (e: Exception) {
                            state.toastMessage = "日付の指定が正しくありません"
                        }
                    } else {
                        epgViewModel.executeSearch(
                            action.keyword,
                            action.genre,
                            action.date,
                            action.isLiveOnly,
                            action.channelName
                        )
                        val tabIndex = tabs.indexOf("番組表")
                        if (tabIndex != -1) state.currentTabIndex = tabIndex
                        state.toastMessage =
                            if (action.keyword.isNotBlank()) "「${action.keyword}」の検索結果を表示します" else "検索結果を表示します"
                    }
                }

                is AiConciergeAction.SearchRecord -> {
                    closeAiConcierge(false)
                    val tabIndex = tabs.indexOf("ビデオ")
                    if (tabIndex != -1) {
                        state.currentTabIndex = tabIndex; state.isRecordListOpen = true
                        if (action.keyword.isNotBlank()) recordViewModel.searchRecordings(
                            action.keyword.split(
                                ","
                            ).firstOrNull()?.trim() ?: ""
                        )
                        if (action.genre.isNotBlank()) recordViewModel.updateGenre(action.genre)
                        state.toastMessage = if (action.keyword.isNotBlank()) "「${
                            action.keyword.split(",").firstOrNull()
                        }」の録画を検索します" else "録画リストを表示します"
                    } else state.toastMessage =
                        "現在設定されているシステムでは録画検索は利用できません"
                }

                is AiConciergeAction.ReqEpgSearch -> {
                    scope.launch {
                        val results = epgViewModel.searchSilently(
                            action.keyword,
                            action.genre,
                            action.date,
                            action.isLiveOnly,
                            action.channelName
                        )
                        aiConciergeViewModel.submitSilentSearchResult(action.keyword, results)
                    }
                }

                is AiConciergeAction.ReqRecSearch -> {
                    scope.launch {
                        val allRecs = recordViewModel.recentRecordings.value
                        val keywords =
                            action.keyword.split(",").map { it.trim() }.filter { it.isNotBlank() }
                        val results = allRecs.filter { program ->
                            val matchKeyword = keywords.isEmpty() || keywords.any { kw ->
                                program.title.contains(
                                    kw,
                                    ignoreCase = true
                                ) || program.description.contains(kw, ignoreCase = true)
                            }
                            val matchGenre = action.genre.isBlank() || program.genres?.any { g ->
                                g.major.contains(action.genre)
                            } == true
                            matchKeyword && matchGenre
                        }
                        aiConciergeViewModel.submitSilentRecordSearchResult(action.keyword, results)
                    }
                }

                is AiConciergeAction.ReserveSingle -> {
                    closeAiConcierge(true)
                    reserveViewModel.addReserve(
                        programId = action.programId,
                        onFailure = { state.toastMessage = it }
                    ) {
                        state.toastMessage = "番組の録画予約を完了しました"
                    }
                }

                is AiConciergeAction.ReserveAuto -> {
                    closeAiConcierge(true)
                    reserveViewModel.addEpgReserve(
                        keyword = action.keyword,
                        networkId = 0,
                        transportStreamId = 0,
                        serviceId = 0,
                        daysOfWeek = setOf(0, 1, 2, 3, 4, 5, 6),
                        startHour = 0,
                        startMinute = 0,
                        endHour = 23,
                        endMinute = 59,
                        excludeKeyword = "",
                        isTitleOnly = false,
                        // broadcast_type は「すべて / 無料のみ / 有料のみ」の3択で、
                        // 放送波の種別を並べるフィールドではない。KonomiTV 側は
                        // Literal['All', 'FreeOnly', 'PaidOnly'] のため、以前渡していた
                        // "GR,BS,BS4K,CS,SKY" はバリデーションで弾かれて HTTP 422 になっていた
                        // (EDCB 側は == "FreeOnly" / == "PaidOnly" の比較なので既定動作に落ちていた)。
                        broadcastType = "All",
                        isFuzzySearch = true,
                        // duplicate_title_check_scope も同様に3択
                        // (None / SameChannelOnly / AllChannels)。"SameTitle" は不正値で、
                        // KonomiTV では 422 の原因になっていた。EDCB 側の変換は
                        // 「"None" 以外なら重複チェック有効」「"AllChannels" ならサービス横断」
                        // なので、"SameChannelOnly" にすると従来の EDCB 挙動と一致する。
                        duplicateScope = "SameChannelOnly",
                        priority = 3,
                        isEventRelay = true,
                        isExactRecord = true,
                        onFailure = { state.toastMessage = it },
                        onSuccess = {
                            state.toastMessage = "「${action.keyword}」の自動録画条件を登録しました"
                        }
                    )
                }
            }
        }
    }

    val themeName by settingsViewModel.appTheme.collectAsState(initial = "MONOTONE")
    val currentTheme =
        remember(themeName) { runCatching { AppTheme.valueOf(themeName) }.getOrDefault(AppTheme.MONOTONE) }
    val themeSeason = remember(themeName) {
        when (themeName) {
            "SPRING", "SPRING_LIGHT" -> "SPRING"
            "SUMMER", "SUMMER_LIGHT" -> "SUMMER"
            "AUTUMN", "AUTUMN_LIGHT" -> "AUTUMN"
            "WINTER_DARK", "WINTER_LIGHT" -> "WINTER"
            "KOMOREBI", "KOMOREBI_DAY", "KOMOREBI_NIGHT" -> "KOMOREBI"
            "KYLE", "KYLE_DAY", "KYLE_NIGHT" -> "KYLE"
            else -> "DEFAULT"
        }
    }

    var currentTime by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            currentTime = LocalTime.now(); delay(60000)
        }
    }

    val detailFocusRequester = remember { FocusRequester() }

    val groupedChannels by channelViewModel.groupedChannels.collectAsState()
    val isChannelLoading by channelViewModel.isLoading.collectAsState()
    val isHomeLoading by homeViewModel.isLoading.collectAsState()
    val isChannelError by channelViewModel.connectionError.collectAsState()
    val isSettingsInitialized by settingsViewModel.isSettingsInitialized.collectAsState()
    val watchHistory by homeViewModel.watchHistory.collectAsState()
    val recentRecordings by recordViewModel.recentRecordings.collectAsState()
    val lastChannels by homeViewModel.lastWatchedChannelFlow.collectAsState(initial = emptyList())
    val conditions by reserveViewModel.conditions.collectAsState()
    val reserves by reserveViewModel.reserves.collectAsState()

    val updateState by homeViewModel.updateState.collectAsState()

    val autoReserveKeywords = remember(conditions) {
        conditions.map { it.programSearchCondition.keyword }.filter { it.isNotBlank() }
    }
    val isSyncingInitial by remember(recordViewModel) {
        recordViewModel.syncProgress.map { it.isSyncing && it.isInitialBuild }
            .distinctUntilChanged()
    }.collectAsState(initial = false)
    val hasSyncError by remember(recordViewModel) {
        recordViewModel.syncProgress.map { it.error != null }.distinctUntilChanged()
    }.collectAsState(initial = false)

    // 同期エラーダイアログの表示可否はここで一元的に判定し、state 経由で共有する。
    // ダイアログ本体(MainRootDialogs)の表示条件と、背面ツリーのフォーカス抑制
    // (MainRootBackground の isBackgroundFocusBlocked / HomeLauncherScreen の
    //  フォーカス迷子検知) が同じ値を見る必要があるため。
    //
    // 初期設定が未完了のうちは表示しない。接続先が無いのだから失敗して当然であり、
    // 初回起動時に「初期設定が必要です」の案内と重なってしまう。
    LaunchedEffect(hasSyncError, isSettingsInitialized) {
        state.isSyncErrorVisible = hasSyncError && isSettingsInitialized
    }

    // ★ 追加: HTTPS の証明書検証についての初回案内 (Issue #136)。
    // 1.1.x までは検証を省略していたため、更新した利用者へ一度だけ知らせる。
    // 初期設定が未完了のうちは出さない。接続先すら無い段階で証明書の話をしても仕方がなく、
    // 「初期設定が必要です」の案内と重なってしまうため。
    val certNoticeShown by settingsViewModel.certNoticeShown.collectAsState()
    LaunchedEffect(certNoticeShown, isSettingsInitialized) {
        state.isCertNoticeVisible = !certNoticeShown && isSettingsInitialized
    }

    // アップデート案内ダイアログも同様に、表示条件をここで一元化しておく。
    // 実際の描画は MainRootDialogs 側だが、背面ツリーのフォーカスを止める判定
    // (MainRootState.isForegroundOverlayVisible) がこの値を見る。
    LaunchedEffect(updateState) {
        state.isUpdateDialogVisible = updateState is UpdateState.UpdateAvailable
    }
    val isEpgReady by epgViewModel.isInitialLoadComplete.collectAsState()

    val mirakurunIp by settingsViewModel.mirakurunIp.collectAsState(initial = "")
    val mirakurunPort by settingsViewModel.mirakurunPort.collectAsState(initial = "")
    val konomiIp by settingsViewModel.konomiIp.collectAsState(initial = "")
    val konomiPort by settingsViewModel.konomiPort.collectAsState(initial = "")
    val edcbIp by settingsViewModel.edcbIp.collectAsState(initial = "")
    val edcbPort by settingsViewModel.edcbPort.collectAsState(initial = "")

    val defaultLiveQuality by settingsViewModel.liveQuality.collectAsState(initial = "1080p-60fps")
    val defaultVideoQuality by settingsViewModel.videoQuality.collectAsState(initial = "1080p-60fps")

    val startupChannelSetting by settingsViewModel.startupChannel.collectAsState()
    var isLongPressHandled by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!state.hasAppliedStartupTab) {
            val tab = settingsViewModel.getStartupTabOnce()
            val index = tabs.indexOf(tab)
            state.currentTabIndex = if (index != -1) index else 0
            channelViewModel.fetchChannels()
            state.hasAppliedStartupTab = true
        }
    }

    LaunchedEffect(
        groupedChannels,
        state.hasAppliedStartupTab,
        isSettingsInitialized,
        isChannelLoading,
        isHomeLoading,
        lastChannels,
        state.selectedChannel,
        backendType,
        startupChannelSetting
    ) {
        if (isSettingsInitialized && state.hasAppliedStartupTab && !state.hasAppliedStartupChannel &&
            state.selectedChannel == null && !isChannelLoading && !isHomeLoading && groupedChannels.isNotEmpty()) {
            val flatChannels = groupedChannels.values.flatten()
            if (flatChannels.isNotEmpty() && startupChannelSetting != "OFF") {
                val targetChannel = if (startupChannelSetting == "LAST_WATCHED") {
                    homeViewModel.recentStartupChannelIds(flatChannels.map { it.id }).firstNotNullOfOrNull { id ->
                        flatChannels.find { it.id == id }
                    } ?: flatChannels.first()
                } else flatChannels.find { it.id == startupChannelSetting } ?: flatChannels.first()
                if (!state.hasAppliedStartupChannel && state.selectedChannel == null) {
                    recordedSelectionEpoch.intValue++
                    state.selectedChannel = targetChannel
                    state.isBaseballMode = false
                    state.lastSelectedChannelId = targetChannel.id
                    state.lastSelectedProgramId = null
                    homeViewModel.saveLastChannel(targetChannel)
                    state.isReturningFromPlayer = false
                    val liveIndex = tabs.indexOf("ライブ")
                    if (liveIndex != -1) state.currentTabIndex = liveIndex
                    state.isUiReady = true
                }
            }
            state.hasAppliedStartupChannel = true
        }
    }

    LaunchedEffect(state.isRecordListOpen) { if (state.isRecordListOpen) recordViewModel.triggerSmartSync() }

    val closeSettingsAndRefresh = {
        state.isSettingsOpen = false; state.isDataReady = false; state.isUiReady =
        false; state.showConnectionErrorDialog = false
        state.currentTabIndex = 0
        // 設定変更を確実に反映させるため、間引きを無視して更新する。
        channelViewModel.fetchChannels(force = true); epgViewModel.preloadAllEpgData(); homeViewModel.refreshHomeData(force = true)
        recordViewModel.fetchRecentRecordings(forceRefresh = false); reserveViewModel.fetchReserves()
        state.settingsInitialCategoryIndex = 0
        state.settingsInitialFocusItemIndex = null
    }

    LaunchedEffect(state.toastMessage) {
        if (state.toastMessage != null) {
            delay(3000); state.toastMessage = null
        }
    }

    BackHandler(enabled = true) {
        if (!state.canProcessBackPress()) return@BackHandler

        when {
            state.isAiConciergeOpen -> closeAiConcierge(true)
            state.selectedConditionReserveItem != null -> state.selectedConditionReserveItem = null
            state.editingNewProgram != null -> state.editingNewProgram = null
            state.editingReserveItem != null -> state.editingReserveItem = null
            state.reserveToDelete != null -> state.reserveToDelete = null
            state.selectedProgramForAutoReserve != null -> state.selectedProgramForAutoReserve =
                null

            state.showDeleteConfirmDialog -> state.showDeleteConfirmDialog = false

            // ★ 修正: 設定画面はプレイヤーより手前(MainRootDialogs)で画面全体を覆って描画される。
            // プレイヤー系の分岐より後ろに置いていたため、ミニプレイヤー表示中に設定画面を開くと
            // 戻るキーを押しても設定画面が閉じず、isMiniPlayerModeの解除→プレイヤーの終了…と
            // 背面の状態だけが消化されてしまい、最後にはホーム画面の戻る処理まで到達して
            // アプリ終了確認ダイアログが表示されていた。前面にあるものから閉じる順序へ修正する。
            state.isSettingsOpen -> closeSettingsAndRefresh()

            state.isMiniPlayerMode -> {
                state.isMiniPlayerMode = false; state.toastMessage = "フルスクリーンに戻りました"
            }

            state.isPlayerMiniListOpen -> state.isPlayerMiniListOpen = false
            state.playerIsSubMenuOpen -> state.playerIsSubMenuOpen = false
            state.isPlayerSubMenuOpen -> state.isPlayerSubMenuOpen = false
            state.isPlayerSceneSearchOpen -> {
                state.isPlayerSceneSearchOpen = false; state.showPlayerControls = false
            }

            state.selectedChannel != null -> {
                state.selectedChannel = null; state.isReturningFromPlayer =
                    true; state.isMiniPlayerMode = false
            }

            state.selectedProgram != null || state.selectedSmbItem != null -> {
                state.selectedProgram = null
                state.selectedSmbItem = null
                state.showPlayerControls = true
                state.isReturningFromPlayer = true
                state.isMiniPlayerMode = false
            }

            state.epgSelectedProgram != null -> state.epgSelectedProgram = null
            state.selectedReserve != null -> state.selectedReserve = null
            state.isEpgJumpMenuOpen -> state.isEpgJumpMenuOpen = false

            state.isSmbLibraryOpen -> state.isSmbLibraryOpen = false

            state.isRecordListOpen -> {
                state.isRecordListOpen = false
                if (state.openedSeriesTitle != null) {
                    state.isSeriesListOpen = true; state.openedSeriesTitle = null
                }
                recordViewModel.searchRecordings("")
            }

            state.isSeriesListOpen -> {
                state.isSeriesListOpen = false; recordViewModel.searchRecordings("")
            }

            state.showConnectionErrorDialog -> onExitApp()
            !(state.isDataReady && state.isUiReady) -> {}
            else -> state.triggerHomeBack = true
        }
    }

    // 起動シーケンスの判定。
    //
    // 以前はここに delay(300) → delay(300)(または delay(500))が直列に積まれており、
    // 「チャンネル一覧の取得が終わっているのに600ms何も起きない」時間が生まれていた。
    // さらに下のLaunchedEffectはisEpgReady/isSettingsInitializedをキーに持つため、
    // 番組表の初回読み込みが完了するたびにdelayがやり直され、待ち時間が伸びていた。
    //
    // isChannelLoadingはChannelViewModelの初期値がtrueで、取得完了時に一度だけ
    // falseになる(取得の重複起動もChannelViewModel側で抑止済み)ため、
    // この時点でチャンネル一覧・エラー状態はどちらも確定している。待つ必要はない。
    LaunchedEffect(isChannelLoading, isHomeLoading, isChannelError) {
        if (!isChannelLoading && !isHomeLoading) {
            if (isChannelError) {
                state.showConnectionErrorDialog = true; state.isDataReady = false
            } else {
                state.showConnectionErrorDialog = false; state.isDataReady = true
                ColdStartDiag.mark("isDataReady=true (channel+home data loaded)")
            }
        }
    }

    LaunchedEffect(isEpgReady, state.isDataReady, isSettingsInitialized, state.currentTabIndex) {
        if (!isSettingsInitialized) {
            // 初期設定が未完了なら、セットアップ画面をできるだけ早く出す。
            state.isSplashFinished = true
        } else if (state.currentTabIndex == tabs.indexOf("番組表")) {
            if (isEpgReady && state.isDataReady) {
                state.isSplashFinished = true
            }
        } else {
            if (state.isDataReady) {
                state.isSplashFinished = true
            }
        }
        if (state.isSplashFinished) {
            ColdStartDiag.mark("isSplashFinished=true")
        }
    }

    val isSystemReady =
        ((state.isDataReady && state.isSplashFinished) || (!isSettingsInitialized && state.isSplashFinished)) &&
                state.hasAppliedStartupTab && (startupChannelSetting == "OFF" || state.hasAppliedStartupChannel)

    KomorebiTheme(theme = currentTheme) {
        val colors = KomorebiTheme.colors
        val backgroundBrush = getSeasonalBackgroundBrush(KomorebiTheme.theme, currentTime)

        Box(
            modifier = Modifier
                .fillMaxSize()
                // ★ 修正: onPreviewKeyEvent（トップダウン）に戻し、グローバルショートカットの確実性を復活
                .onPreviewKeyEvent { event ->
                    val isCenterKey =
                        event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter

                    // ★ 追加: 「プレイヤーのUI（シークバーやボタン）が表示されている時」は、
                    // 親玉（MainRoot）がイベントを横取りせず、子要素（PlayerControlsの早送り連打など）にイベントを譲る！
                    val isVideoUiVisible =
                        (state.selectedProgram != null || state.selectedSmbItem != null) && state.showPlayerControls
                    val isLiveUiVisible = (state.selectedChannel != null) && state.playerShowOverlay
                    if ((isVideoUiVisible || isLiveUiVisible) && isCenterKey) {
                        return@onPreviewKeyEvent false // 横取りせず、子要素へスルーさせる
                    }

                    // --- 以下、通常のグローバルAIコンシェルジュ起動処理 ---
                    if (isCenterKey && event.type == KeyEventType.KeyUp) {
                        if (isLongPressHandled) {
                            isLongPressHandled = false; return@onPreviewKeyEvent true
                        }
                    }
                    if (state.isAiConciergeOpen || state.showAiKeyboardInput) return@onPreviewKeyEvent false
                    if (isCenterKey && event.type == KeyEventType.KeyDown) {
                        if ((event.nativeKeyEvent.isLongPress || event.nativeKeyEvent.repeatCount > 0) && !isLongPressHandled) {
                            isLongPressHandled = true; state.isAiConciergeOpen = true
                            state.aiTicketManager.issue(AiFocusTicket.PANEL_DEFAULT); return@onPreviewKeyEvent true
                        }
                        if (isLongPressHandled) return@onPreviewKeyEvent true
                    }
                    false
                }
                .background(colors.background)
                .background(backgroundBrush)
        ) {
            if (state.selectedChannel == null && state.selectedProgram == null && state.selectedSmbItem == null) {
                SeasonalDecor(
                    season = themeSeason,
                    isDark = colors.isDark,
                    modifier = Modifier.align(Alignment.BottomEnd)
                )
            }

            val showMainContent =
                isSystemReady && isSettingsInitialized && !state.showConnectionErrorDialog

            if (showMainContent) {
                Box(modifier = Modifier.fillMaxSize()) {

                    MainRootBackground(
                        state = state,
                        recordedSelectionEpoch = recordedSelectionEpoch,
                        channelViewModel = channelViewModel,
                        homeViewModel = homeViewModel,
                        epgViewModel = epgViewModel,
                        recordViewModel = recordViewModel,
                        reserveViewModel = reserveViewModel,
                        settingsViewModel = settingsViewModel,
                        groupedChannels = groupedChannels,
                        watchHistory = watchHistory,
                        conditions = conditions,
                        reserves = reserves,
                        autoReserveKeywords = autoReserveKeywords,
                        mirakurunIp = mirakurunIp,
                        mirakurunPort = mirakurunPort,
                        konomiIp = konomiIp,
                        konomiPort = konomiPort,
                        timeFormat = timeFormat,
                        safeTabIndex = safeTabIndex,
                        isSyncingInitial = isSyncingInitial,
                        backgroundBrush = backgroundBrush,
                        onExitApp = onExitApp
                    )

                    // ★ 前面のプレイヤー画面（Z-index: 1）
                    if (state.selectedChannel != null || state.selectedProgram != null || state.selectedSmbItem != null) {
                        val playerWidth by animateDpAsState(
                            targetValue = if (state.isMiniPlayerMode) 320.dp else 1920.dp,
                            label = "width",
                            animationSpec = tween(400)
                        )
                        val playerHeight by animateDpAsState(
                            targetValue = if (state.isMiniPlayerMode) 180.dp else 1080.dp,
                            label = "height",
                            animationSpec = tween(400)
                        )
                        val playerPadding by animateDpAsState(
                            targetValue = if (state.isMiniPlayerMode) 32.dp else 0.dp,
                            label = "padding",
                            animationSpec = tween(400)
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(1f)
                                .let {
                                    if (state.isMiniPlayerMode) it
                                        .padding(
                                            bottom = playerPadding,
                                            end = playerPadding
                                        )
                                        .wrapContentSize(Alignment.BottomEnd) else it
                                }
                                .size(playerWidth, playerHeight)
                                .clip(RoundedCornerShape(if (state.isMiniPlayerMode) 12.dp else 0.dp))
                        ) {
                            if (state.selectedChannel != null) {
                                LivePlayerScreen(
                                    channel = state.selectedChannel!!,
                                    initialQuality = defaultLiveQuality,
                                    isBaseballMode = state.isBaseballMode,
                                    isMiniListOpen = state.isPlayerMiniListOpen,
                                    onMiniListToggle = { state.isPlayerMiniListOpen = it },
                                    showOverlay = state.playerShowOverlay,
                                    onShowOverlayChange = { state.playerShowOverlay = it },
                                    isManualOverlay = state.playerIsManualOverlay,
                                    onManualOverlayChange = { state.playerIsManualOverlay = it },
                                    isPinnedOverlay = state.playerIsPinnedOverlay,
                                    onPinnedOverlayChange = { state.playerIsPinnedOverlay = it },
                                    isSubMenuOpen = state.playerIsSubMenuOpen,
                                    onSubMenuToggle = { state.playerIsSubMenuOpen = it },
                                    onChannelSelect = { newChannel ->
                                        recordedSelectionEpoch.intValue++
                                        state.selectedChannel =
                                            newChannel; state.lastSelectedChannelId = newChannel.id
                                        state.lastSelectedProgramId =
                                            null; homeViewModel.saveLastChannel(newChannel)
                                        state.isReturningFromPlayer = false
                                    },
                                    onBackPressed = {
                                        state.selectedChannel = null; state.isReturningFromPlayer =
                                        true; state.isMiniPlayerMode = false
                                    },
                                    onShowToast = { state.toastMessage = it },
                                    isPiPMode = state.isMiniPlayerMode,
                                    onPiPRequested = {
                                        state.isMiniPlayerMode = true; state.toastMessage =
                                        "ミニプレイヤーに変更しました"
                                    },
                                    // ★ 追加: リモコンの番組表キーから直接開く (項目5 段階3)。
                                    // 視聴を終了してから、表示中のタブ順で番組表へ移る。
                                    onOpenGuide = {
                                        val guideIndex = tabs.indexOf("番組表")
                                        if (guideIndex >= 0) {
                                            state.selectedChannel = null
                                            state.isReturningFromPlayer = true
                                            state.isMiniPlayerMode = false
                                            state.currentTabIndex = guideIndex
                                        }
                                    },
                                    timeFormat = timeFormat
                                )
                            } else if (state.selectedProgram != null) {
                                VideoPlayerScreen(
                                    program = state.selectedProgram!!,
                                    initialPositionMs = state.initialPlaybackPositionMs,
                                    initialQuality = defaultVideoQuality,
                                    showControls = state.showPlayerControls,
                                    onShowControlsChange = { state.showPlayerControls = it },
                                    isSubMenuOpen = state.isPlayerSubMenuOpen,
                                    onSubMenuToggle = { state.isPlayerSubMenuOpen = it },
                                    isSceneSearchOpen = state.isPlayerSceneSearchOpen,
                                    onSceneSearchToggle = { state.isPlayerSceneSearchOpen = it },
                                    onBackPressed = {
                                        state.selectedProgram = null
                                        state.isReturningFromPlayer = true
                                        state.isMiniPlayerMode = false
                                    },
                                    onShowToast = { state.toastMessage = it },
                                    isPiPMode = state.isMiniPlayerMode,
                                    onPiPRequested = {
                                        state.isMiniPlayerMode = true
                                        state.toastMessage = "ミニプレイヤーに変更しました"
                                    }
                                )
                            } else if (state.selectedSmbItem != null) {
                                val smbItem = requireNotNull(state.selectedSmbItem)
                                // SMB再生に必要な表示モデルはSMB項目から作る。録画履歴は一切参照しない。
                                // SmbVlcPlayerScreenの既存UI型に合わせるためだけのアダプターであり、
                                // 放送録画の実データがあるかのように扱わない。
                                val dummyProgram = remember(smbItem) {
                                    val fileTime = java.time.Instant.ofEpochMilli(
                                        smbItem.lastModified.coerceAtLeast(0L)
                                    ).toString()
                                    val playbackId = smbItem.path.hashCode()
                                    RecordedProgram(
                                        id = playbackId,
                                        title = smbItem.name,
                                        description = "SMBネットワーク再生: " + smbItem.path,
                                        startTime = fileTime,
                                        endTime = fileTime,
                                        duration = 0.0,
                                        isPartiallyRecorded = false,
                                        recordedVideo = RecordedVideo(
                                            id = playbackId,
                                            status = "SMB",
                                            filePath = smbItem.path,
                                            recordingStartTime = fileTime,
                                            recordingEndTime = fileTime,
                                            duration = 0.0,
                                            containerFormat = smbItem.name.substringAfterLast('.', ""),
                                            videoCodec = "",
                                            audioCodec = ""
                                        )
                                    )
                                }
                                com.beeregg2001.komorebi.ui.video.smb.player.SmbVlcPlayerScreen(
                                        program = dummyProgram,
                                        smbItem = smbItem,
                                        initialPositionMs = state.initialPlaybackPositionMs,
                                        showControls = state.showPlayerControls,
                                        onShowControlsChange = { state.showPlayerControls = it },
                                        isSubMenuOpen = state.isPlayerSubMenuOpen,
                                        onSubMenuToggle = { state.isPlayerSubMenuOpen = it },
                                        isSceneSearchOpen = state.isPlayerSceneSearchOpen,
                                        onSceneSearchToggle = {
                                            state.isPlayerSceneSearchOpen = it
                                        },
                                        onBackPressed = {
                                            state.selectedSmbItem = null
                                            state.isReturningFromPlayer = true
                                            state.isMiniPlayerMode = false
                                        },
                                        onShowToast = { state.toastMessage = it },
                                        isPiPMode = state.isMiniPlayerMode,
                                        onPiPRequested = {
                                            state.isMiniPlayerMode = true
                                            state.toastMessage = "ミニプレイヤーに変更しました"
                                        },
                                        settingsViewModel = settingsViewModel
                                    )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = !state.isUiReady && !state.showConnectionErrorDialog && isSettingsInitialized,
                enter = fadeIn(),
                exit = fadeOut(tween(250))
            ) {
                if (isSyncingInitial) {
                    val currentSync by recordViewModel.syncProgress.collectAsState()
                    val pRatio =
                        if (currentSync.total > 0) currentSync.current.toFloat() / currentSync.total.toFloat() else 0f
                    LoadingScreen(message = currentSync.progressText, progressRatio = pRatio)
                } else LoadingScreen()
            }

            MainRootDialogs(
                state = state,
                recordedSelectionEpoch = recordedSelectionEpoch,
                channelViewModel = channelViewModel,
                epgViewModel = epgViewModel,
                homeViewModel = homeViewModel,
                recordViewModel = recordViewModel,
                reserveViewModel = reserveViewModel,
                aiConciergeViewModel = aiConciergeViewModel,
                groupedChannels = groupedChannels,
                reserves = reserves,
                updateState = updateState,
                timeFormat = timeFormat,
                isSettingsInitialized = isSettingsInitialized,
                detailFocusRequester = detailFocusRequester,
                apiKey = geminiApiKey,
                onExitApp = onExitApp,
                closeSettingsAndRefresh = closeSettingsAndRefresh,
                closeAiConcierge = closeAiConcierge,
                onGoToSettings = {
                    closeAiConcierge(true)
                    // ★ 修正: Gemini APIキー設定は「ラボ設定」カテゴリ(SettingScreen.ktの
                    // categories定義でインデックス8、itemFocusRequesters[8][2]がAPIキー項目)にあるが、
                    // 番組表設定カテゴリの追加でカテゴリの並びがずれた後もここが7(コメント設定)の
                    // ままだったため、「設定画面へ進む」ボタンから遷移すると無関係なコメント設定に
                    // 着地していた。
                    state.settingsInitialCategoryIndex = 8
                    state.settingsInitialFocusItemIndex = 2
                    state.isSettingsOpen = true
                },
                onDismissCertNotice = {
                    state.isCertNoticeVisible = false
                    settingsViewModel.markCertNoticeShown()
                }
            )
        }
    }
}
