package com.beeregg2001.komorebi.ui.main

import androidx.compose.runtime.*
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.ui.video.smb.SmbItem

enum class AiFocusTicket { NONE, PANEL_DEFAULT }

@Stable
class AiFocusTicketManager {
    var currentTicket by mutableStateOf(AiFocusTicket.NONE)
        private set
    var issueTime by mutableLongStateOf(0L)
        private set

    fun issue(ticket: AiFocusTicket) {
        currentTicket = ticket
        issueTime = System.currentTimeMillis()
    }

    fun consume(ticket: AiFocusTicket) {
        if (currentTicket == ticket) {
            currentTicket = AiFocusTicket.NONE
        }
    }
}

/** 既存ネットワークバックエンドのホームタブを一か所で生成する。 */
fun visibleHomeTabs(backendType: String, hasBaseballTeams: Boolean): List<String> {
    val base = listOf("ホーム", "ライブ", "ビデオ", "番組表", "録画予約")
    return if (hasBaseballTeams) base + "プロ野球" else base
}

/**
 * MainRootScreenのすべてのUI状態(変数)を管理するState Holderクラス
 */
@Stable
class MainRootState {
    // タブ・選択状態
    var currentTabIndex by mutableIntStateOf(0)
    var selectedChannel by mutableStateOf<Channel?>(null)
    var selectedProgram by mutableStateOf<RecordedProgram?>(null)

    // SMB動画を保持
    var selectedSmbItem by mutableStateOf<SmbItem?>(null)
    var initialPlaybackPositionMs by mutableLongStateOf(0L)
    var epgSelectedProgram by mutableStateOf<EpgProgram?>(null)

    var backendType by mutableStateOf("KONOMITV")

    // 予約・リスト状態
    var selectedReserve by mutableStateOf<ReserveItem?>(null)
    var editingReserveItem by mutableStateOf<ReserveItem?>(null)
    var editingNewProgram by mutableStateOf<EpgProgram?>(null)
    var reserveToDelete by mutableStateOf<ReserveItem?>(null)
    var openedSeriesTitle by mutableStateOf<String?>(null)

    // 録画リストから自動予約へ進む際のターゲット番組
    var selectedProgramForAutoReserve by mutableStateOf<RecordedProgram?>(null)

    // AIコンシェルジュ
    var isAiConciergeOpen by mutableStateOf(false)

    /**
     * 同期エラーダイアログを表示中か。
     *
     * このダイアログも画面全体を覆う前面オーバーレイなので、設定画面・AIコンシェルジュと同様に
     * 背面ツリーのフォーカスを止める必要がある。止めないと、ホーム画面の「フォーカス迷子検知」が
     * ダイアログからフォーカスを奪い返し、ダイアログが表示されたまま操作できなくなる。
     */
    var isSyncErrorVisible by mutableStateOf(false)

    /**
     * アップデート案内ダイアログを表示中か。
     *
     * このダイアログも画面全体を覆う前面オーバーレイ(zIndex 1000)なので、背面ツリーの
     * フォーカスを止める必要がある。止めないと背面のホーム画面がフォーカス可能なまま残り、
     * 「フォーカス迷子検知」がダイアログからフォーカスを奪い返してしまう。
     *
     * 従来はダイアログ側が「フォーカスを失ったら150ms後に奪い返す」という自前の復帰処理を
     * 持っていたが、これは迷子検知と互いに奪い合う形であり廃止した
     * (`docs/design/focus_management.md` の設計方針 F)。
     */
    var isUpdateDialogVisible by mutableStateOf(false)

    // ★ 追加: HTTPS の証明書検証についての初回案内を表示中か (Issue #136)。
    // 1.1.x までは検証を省略していたため、更新した利用者へ一度だけ知らせる。
    var isCertNoticeVisible by mutableStateOf(false)

    /**
     * 画面全体を覆う前面オーバーレイが表示中か。
     *
     * **背面(ホーム画面など)のフォーカスを止める判定は、この1箇所に集約している。**
     * 以前は `MainRootBackground` の `isBackgroundFocusBlocked` と `HomeLauncherScreen` の
     * `isFocusSuspended` という2箇所へ個別に登録する必要があり、片方への登録漏れで
     * 「オーバーレイが表示されているのにフォーカスを奪われて操作できない」という不具合が
     * 繰り返し発生していた(同期エラーダイアログが両方から漏れていた。PR #123 で修正)。
     *
     * 新しい全画面オーバーレイを追加したときは、ここへ足すだけでよい。
     * 詳細は `docs/design/focus_management.md` の設計方針 D を参照。
     */
    val isForegroundOverlayVisible: Boolean
        get() = isSettingsOpen || isAiConciergeOpen || isSyncErrorVisible ||
                isUpdateDialogVisible || isCertNoticeVisible

    var showAiKeyboardInput by mutableStateOf(false)
    var toastMessage by mutableStateOf<String?>(null)

    val aiTicketManager = AiFocusTicketManager()

    var aiFocusReturnTick by mutableIntStateOf(0)

    // 各種オーバーレイの開閉状態
    var isEpgJumpMenuOpen by mutableStateOf(false)
    var isSettingsOpen by mutableStateOf(false)

    // ★ 追加: 設定画面を開く際のターゲット指定（ディープリンク用）
    var settingsInitialCategoryIndex by mutableIntStateOf(0)
    var settingsInitialFocusItemIndex by mutableStateOf<Int?>(null)

    var isRecordListOpen by mutableStateOf(false)
    var isSeriesListOpen by mutableStateOf(false)
    var isSmbLibraryOpen by mutableStateOf(false)

    var showDeleteConfirmDialog by mutableStateOf(false)

    var triggerHomeBack by mutableStateOf(false)

    // プレイヤー固有の状態
    var isPlayerMiniListOpen by mutableStateOf(false)
    var playerShowOverlay by mutableStateOf(true)
    var playerIsManualOverlay by mutableStateOf(false)
    var playerIsPinnedOverlay by mutableStateOf(false)
    var playerIsSubMenuOpen by mutableStateOf(false)
    var showPlayerControls by mutableStateOf(true)
    var isPlayerSubMenuOpen by mutableStateOf(false)
    var isPlayerSceneSearchOpen by mutableStateOf(false)

    // アプリ内ミニプレイヤー（PiP）のフラグ
    var isMiniPlayerMode by mutableStateOf(false)

    // 履歴・復帰状態
    var lastSelectedChannelId by mutableStateOf<String?>(null)
    var lastSelectedProgramId by mutableStateOf<String?>(null)
    var isReturningFromPlayer by mutableStateOf(false)

    // プロ野球特化モードのフラグ
    var isBaseballMode by mutableStateOf(false)

    // 再生から戻った際にフォーカスすべき録画番組のID
    var lastPlayedRecordingId by mutableStateOf<Int?>(null)

    // 再生から戻った際にフォーカスすべきSMBファイルのパス
    var lastPlayedSmbPath by mutableStateOf<String?>(null)

    // システム状態
    var isDataReady by mutableStateOf(false)
    var isUiReady by mutableStateOf(false)
    var isSplashFinished by mutableStateOf(false)
    var showConnectionErrorDialog by mutableStateOf(false)
    var hasAppliedStartupTab by mutableStateOf(false)

    var hasAppliedStartupChannel by mutableStateOf(false)

    var editingCondition by mutableStateOf<ReservationCondition?>(null)
    var selectedConditionReserveItem by mutableStateOf<ReserveItem?>(null)

    // 戻るボタンの連打ガード
    private var lastBackPressTime by mutableLongStateOf(0L)
    fun canProcessBackPress(): Boolean {
        val currentTime = System.currentTimeMillis()
        if (currentTime - lastBackPressTime < 500) return false
        lastBackPressTime = currentTime
        return true
    }

    fun isFullScreen(
        channel: Channel?,
        program: RecordedProgram?,
        epgProgram: EpgProgram?,
        settingsOpen: Boolean,
        recordListOpen: Boolean,
        reserveOverlayOpen: Boolean
    ): Boolean {
        if (isMiniPlayerMode) return false

        return channel != null || program != null || selectedSmbItem != null || epgProgram != null ||
                settingsOpen || recordListOpen || reserveOverlayOpen ||
                isSeriesListOpen || isAiConciergeOpen || isSmbLibraryOpen ||
                editingCondition != null || selectedConditionReserveItem != null ||
                selectedReserve != null || editingReserveItem != null ||
                editingNewProgram != null || reserveToDelete != null ||
                selectedProgramForAutoReserve != null
    }

}

@Composable
fun rememberMainRootState(): MainRootState {
    return remember { MainRootState() }
}