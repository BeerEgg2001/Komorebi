package com.beeregg2001.komorebi.ui.video.player

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import com.beeregg2001.komorebi.data.model.StreamEncoding
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.AudioMode
import com.beeregg2001.komorebi.data.keybinding.KeyBindingResolver
import com.beeregg2001.komorebi.data.keybinding.KeyAction
import dagger.hilt.android.EntryPointAccessors
import com.beeregg2001.komorebi.di.KeyBindingEntryPoint
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.LaunchedEffect
import android.util.Log

enum class LCropMode { HIDDEN, MENU, DIRECT_ADJUST }
enum class ZoomOrigin { TopLeft, TopRight, BottomLeft, BottomRight }

data class ChapterInfo(
    val startTimeMs: Long,
    val endTimeMs: Long,
    val isCm: Boolean,
    val isMarkerOnly: Boolean = false, // trueなら「区間」ではなく「点（マーカー）」として扱う
    val label: String = ""             // UIに表示するチャプター名（例: "Aパート", "oxA" など）
)

@Stable
class VideoPlayerState {
    /**
     * keyCode と論理アクションの対応。
     *
     * DataStore から読み込むまでは既定値を使う。起動直後にキーを押されても
     * 標準的な keyCode なら効く (既定値が従来のハードコードと同じ対応を持つ) ため、
     * 読み込み待ちで操作を取りこぼすことがない。
     */
    var keyBindings by mutableStateOf(KeyBindingResolver.DEFAULT)

    // 再生設定
    var currentAudioMode by mutableStateOf(AudioMode.MAIN)
    var currentSpeed by mutableFloatStateOf(1.0f)
    var currentQuality by mutableStateOf(StreamQuality("", ""))
    var currentEncoding by mutableStateOf(StreamEncoding.fromValue("h264"))
    var isSubtitleEnabled by mutableStateOf(false)
    var isCommentEnabled by mutableStateOf(false)

    var lCropEnabled by mutableStateOf(false)
    var lCropMode by mutableStateOf(LCropMode.HIDDEN)
    var lCropZoom by mutableFloatStateOf(100f)
    var lCropX by mutableFloatStateOf(0f)
    var lCropY by mutableFloatStateOf(0f)
    var lCropOrigin by mutableStateOf(ZoomOrigin.TopRight)
    var isAutoCmSkipEnabled by mutableStateOf(true)

    var playbackOffsetMs by mutableLongStateOf(0L)
    var pendingSeekPositionMs by mutableStateOf<Long?>(null)

    var isPlayerPlaying by mutableStateOf(true)
    // ★ 追加: プレイヤーが実際に受け取っている音声トラック数(0 = まだ不明)。
    // 主/副音声の切替可否はこの値だけで判定する(1 のときだけ無効)。
    // SMB(libVLC)再生ではこの値を更新しないため 0 のまま=従来どおり切替可能。
    var availableAudioTrackCount by mutableIntStateOf(0)

    var indicatorState by mutableStateOf<IndicatorState?>(null)

    var lastInteractionTime by mutableLongStateOf(0L)
    var isSeekBarFocused by mutableStateOf(false)

    var wasPlayingBeforeSceneSearch = false
    var downKeyDownTime = 0L
    var isDownKeyLongPressed = false
    var isMediaSeekLongPressHandled = false
    // チャプタースキップの長押し連続発火用に、最後に発火した時刻を保持する
    var lastMediaSeekRepeatTime = 0L

    // ★ 新規追加: クイックシーク状態の追跡
    var isQuickSeeking by mutableStateOf(false)

    fun togglePlayPause(isPlaying: Boolean) {
        isPlayerPlaying = !isPlaying
        indicatorState = if (isPlaying) {
            IndicatorState(icon = Icons.Default.Pause, label = "一時停止")
        } else {
            IndicatorState(icon = Icons.Default.PlayArrow, label = "再生")
        }
    }

    fun handleKeyEvent(
        keyEvent: KeyEvent,
        isPiPMode: Boolean,
        isModern: Boolean,
        showControls: Boolean,
        isSubOverlayOpen: Boolean,
        chapters: List<ChapterInfo>,
        totalDurationMs: Long,
        getCurrentPositionMs: () -> Long,
        performSeek: (Long) -> Unit,
        triggerSeekingPreview: () -> Unit,
        onShowControlsChange: (Boolean) -> Unit,
        onPiPRequested: () -> Unit,
        onBackPressed: () -> Unit,
        onSceneSearchToggle: (Boolean) -> Unit,
        onChapterListToggle: (Boolean) -> Unit,
        onSubMenuToggle: (Boolean) -> Unit,
        exoPlayerIsPlaying: Boolean,
        onPause: () -> Unit,
        onPlay: () -> Unit,
        onSkipPreviousChapter: () -> Unit = {},
        onSkipNextChapter: () -> Unit = {},
        // ★ 追加: 字幕キーから呼ばれる (項目5 段階3)。割り当てが無ければ呼ばれない。
        onToggleCaptions: () -> Unit = {}
    ): Boolean {
        if (isPiPMode) return false
        val keyCode = keyEvent.nativeKeyEvent.keyCode
        val isActionDown = keyEvent.nativeKeyEvent.action == NativeKeyEvent.ACTION_DOWN
        val isActionUp = keyEvent.nativeKeyEvent.action == NativeKeyEvent.ACTION_UP

        // ★ 安全装置: UIが非表示になったら必ずクイックシークモードを解除する
        if (!showControls) {
            isQuickSeeking = false
        }

        if (lCropMode == LCropMode.DIRECT_ADJUST) {
            if (isActionDown) {
                when (keyCode) {
                    // ★ 修正: 以前は 0〜100 に丸めていたが、lCropX/lCropY の初期値 0 が
                    // そのまま下限だったため、上キーと左キーが常に 0 へ丸められて効かなかった。
                    // translationX/Y は正負どちらも取れるので、中央 0 から両方向へ動かせるようにする。
                    NativeKeyEvent.KEYCODE_DPAD_UP -> {
                        lCropY = (lCropY - 5f).coerceIn(-100f, 100f); return true
                    }

                    NativeKeyEvent.KEYCODE_DPAD_DOWN -> {
                        lCropY = (lCropY + 5f).coerceIn(-100f, 100f); return true
                    }

                    NativeKeyEvent.KEYCODE_DPAD_LEFT -> {
                        lCropX = (lCropX - 5f).coerceIn(-100f, 100f); return true
                    }

                    NativeKeyEvent.KEYCODE_DPAD_RIGHT -> {
                        lCropX = (lCropX + 5f).coerceIn(-100f, 100f); return true
                    }

                    NativeKeyEvent.KEYCODE_PAGE_UP, NativeKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        lCropZoom = (lCropZoom + 5f).coerceAtMost(200f); return true
                    }

                    NativeKeyEvent.KEYCODE_PAGE_DOWN, NativeKeyEvent.KEYCODE_MEDIA_REWIND -> {
                        lCropZoom = (lCropZoom - 5f).coerceAtLeast(100f); return true
                    }

                    NativeKeyEvent.KEYCODE_DPAD_CENTER, NativeKeyEvent.KEYCODE_ENTER -> {
                        // ★ 修正: 以前のリファクタリング(56a872d)で誤って戻るキーの分岐と統合され、
                        // 決定キーを押すとダイレクト調整を抜けてクラシックUIのサブメニューが開いて
                        // しまう回帰バグが混入していた。オーバーレイの案内文言(「決定ボタン: 倍率切り替え」)
                        // 通り、決定キーは調整モードを維持したまま倍率をプリセット値でサイクルさせる。
                        lCropZoom = when {
                            lCropZoom < 125f -> 125f
                            lCropZoom < 150f -> 150f
                            lCropZoom < 175f -> 175f
                            lCropZoom < 200f -> 200f
                            else -> 100f
                        }
                        return true
                    }

                    NativeKeyEvent.KEYCODE_BACK, NativeKeyEvent.KEYCODE_ESCAPE -> {
                        // ★ 修正: メニューへ戻るだけでよく、クラシックUIのサブメニュー(isSubMenuOpen)を
                        // 開く必要はない(VideoLCropOverlay自身がlCropModeを見て描画を切り替える)。
                        lCropMode = LCropMode.MENU; return true
                    }
                }
            }
            return true
        }

        if (isSubOverlayOpen) return false

        // ★ 修正: 生の keyCode で直接分岐するのをやめ、論理アクション経由にした。
        // 機種ごとに違う keyCode へ実装側で追従するのは原理的に無理があるため、
        // keyCode とアクションの対応は KeyBindingRepository が持ち、利用者が変えられる。
        // 既定値は従来ここに書かれていた keyCode をそのまま引き継いでいるので挙動は変わらない。
        // 詳細は docs/design/key_binding.md を参照。
        val keyAction = keyBindings.actionOf(keyCode)

        // ★ 追加: 字幕キー (項目5 段階3)。KeyAction.TOGGLE_CAPTIONS は scope が BOTH なので、
        // ライブ視聴だけでなく録画再生でも効かないと筋が通らない。
        if (keyAction == KeyAction.TOGGLE_CAPTIONS) {
            // 再生位置を変えるキーと違い、字幕の切り替えではコントロールを出さない。
            // 操作の結果はトーストで分かるので、押すたびに UI が現れると邪魔になる。
            if (isActionUp) onToggleCaptions()
            return true
        }

        val isMediaRewind = keyAction == KeyAction.SEEK_BACKWARD
        val isMediaFastForward = keyAction == KeyAction.SEEK_FORWARD
        val isPreviousChapterKey = keyAction == KeyAction.CHAPTER_PREV
        val isNextChapterKey = keyAction == KeyAction.CHAPTER_NEXT

        if (isPreviousChapterKey || isNextChapterKey) {
            if (isActionDown && !isMediaSeekLongPressHandled) {
                onShowControlsChange(true)
                if (isPreviousChapterKey) onSkipPreviousChapter() else onSkipNextChapter()
                isMediaSeekLongPressHandled = true
            } else if (isActionUp) {
                isMediaSeekLongPressHandled = false
            }
            return true
        }

        if (isMediaRewind || isMediaFastForward) {
            if (isActionDown) {
                onShowControlsChange(true)
                if (keyEvent.nativeKeyEvent.repeatCount > 0 && chapters.size > 1) {
                    // 長押し中は400ms間隔でチャプタースキップを連続発火させる
                    val now = System.currentTimeMillis()
                    if (!isMediaSeekLongPressHandled || now - lastMediaSeekRepeatTime > 400) {
                        if (isMediaRewind) onSkipPreviousChapter() else onSkipNextChapter()
                        isMediaSeekLongPressHandled = true
                        lastMediaSeekRepeatTime = now
                    }
                } else if (!isMediaSeekLongPressHandled) {
                    val basePos = pendingSeekPositionMs ?: getCurrentPositionMs()
                    val amount = if (isMediaRewind) -10_000L else 30_000L
                    val newPos = (basePos + amount).coerceIn(
                        0L,
                        if (totalDurationMs > 0) totalDurationMs else Long.MAX_VALUE
                    )
                    performSeek(newPos)
                    triggerSeekingPreview()
                }
            } else if (isActionUp) {
                isMediaSeekLongPressHandled = false
                lastMediaSeekRepeatTime = 0L
            }
            return true
        }

        // PLAY_PAUSE はトグル、PLAY / PAUSE は方向が決まっているキーなので個別に扱う。
        // (Bluetooth キーボード等は PLAY と PAUSE を別々に送ってくるため、
        //  トグル扱いにすると「再生中に Play を押すと一時停止する」逆転が起きる)
        if (keyAction == KeyAction.PLAY_PAUSE) {
            if (isActionUp) {
                onShowControlsChange(true)
                togglePlayPause(exoPlayerIsPlaying)
                if (exoPlayerIsPlaying) onPause() else onPlay()
            }
            return true
        }

        if (keyAction == KeyAction.PLAY) {
            if (isActionUp) {
                onShowControlsChange(true)
                if (!exoPlayerIsPlaying) {
                    togglePlayPause(false)
                    onPlay()
                }
            }
            return true
        }

        if (keyAction == KeyAction.PAUSE) {
            if (isActionUp) {
                onShowControlsChange(true)
                if (exoPlayerIsPlaying) {
                    togglePlayPause(true)
                    onPause()
                }
            }
            return true
        }

        if (keyAction == KeyAction.STOP) {
            if (isActionDown) {
                onShowControlsChange(true)
                isPlayerPlaying = false
                onPause()
            }
            return true
        }

        if (keyCode == NativeKeyEvent.KEYCODE_BACK || keyCode == NativeKeyEvent.KEYCODE_ESCAPE) {
            if (isActionDown) {
                if (showControls) {
                    onShowControlsChange(false)
                    isQuickSeeking = false // 手動で閉じた時も解除
                } else {
                    onBackPressed()
                }
            }
            return true
        }

        // UI非表示時の安全装置
        if (!showControls) {
            if (keyCode in listOf(
                    NativeKeyEvent.KEYCODE_DPAD_CENTER,
                    NativeKeyEvent.KEYCODE_ENTER,
                    NativeKeyEvent.KEYCODE_DPAD_UP,
                    NativeKeyEvent.KEYCODE_DPAD_DOWN
                )
            ) {
                if (isActionUp) {
                    onShowControlsChange(true)
                }
                return true
            }
        }

        // ★ モダンUI表示時のフォーカスとクイックシークの制御
        if (isModern && showControls) {
            if (isQuickSeeking) {
                // クイックシーク中に別のナビゲーションキー（上下決定）が押されたら、
                // モードを解除してCompose側に処理（フォーカス移動やボタン押下）を譲る
                if (keyCode in listOf(
                        NativeKeyEvent.KEYCODE_DPAD_UP,
                        NativeKeyEvent.KEYCODE_DPAD_DOWN,
                        NativeKeyEvent.KEYCODE_DPAD_CENTER,
                        NativeKeyEvent.KEYCODE_ENTER
                    )
                ) {
                    if (isActionDown) {
                        isQuickSeeking = false
                    }
                    return false
                }
            }

            if (!isQuickSeeking) {
                // クイックシーク中でなければ、ナビゲーションキーはすべてCompose（UI操作）に譲る
                if (keyCode in listOf(
                        NativeKeyEvent.KEYCODE_DPAD_LEFT,
                        NativeKeyEvent.KEYCODE_DPAD_RIGHT,
                        NativeKeyEvent.KEYCODE_DPAD_UP,
                        NativeKeyEvent.KEYCODE_DPAD_DOWN,
                        NativeKeyEvent.KEYCODE_DPAD_CENTER,
                        NativeKeyEvent.KEYCODE_ENTER
                    )
                ) {
                    return false
                }
            }
        }

        // -----------------------------------------------------------
        // 以下の処理は、UI表示中（または左右キー押下時）にのみ到達します
        // -----------------------------------------------------------

        if (keyCode == NativeKeyEvent.KEYCODE_DPAD_LEFT) {
            if (isActionDown) {
                isQuickSeeking = true // ★ クイックシークモード開始
                onShowControlsChange(true)
                indicatorState = IndicatorState(icon = Icons.Default.FastRewind, label = "巻き戻し")
                val basePos = pendingSeekPositionMs ?: getCurrentPositionMs()
                val skipAmount = if (keyEvent.nativeKeyEvent.repeatCount > 0) 15000L else 30000L
                val newPos = (basePos - skipAmount).coerceAtLeast(0L)
                performSeek(newPos)
                triggerSeekingPreview()
            }
            return true
        }

        if (keyCode == NativeKeyEvent.KEYCODE_DPAD_RIGHT) {
            if (isActionDown) {
                isQuickSeeking = true // ★ クイックシークモード開始
                onShowControlsChange(true)
                indicatorState = IndicatorState(icon = Icons.Default.FastForward, label = "早送り")
                val basePos = pendingSeekPositionMs ?: getCurrentPositionMs()
                val skipAmount = if (keyEvent.nativeKeyEvent.repeatCount > 0) 15000L else 30000L
                val newPos =
                    (basePos + skipAmount).coerceAtMost(if (totalDurationMs > 0) totalDurationMs else Long.MAX_VALUE)
                performSeek(newPos)
                triggerSeekingPreview()
            }
            return true
        }

        if (keyCode == NativeKeyEvent.KEYCODE_DPAD_DOWN) {
            val isChapterMode = !isModern || !showControls
            if (!isChapterMode) return false
            if (isActionDown) {
                if (downKeyDownTime == 0L) downKeyDownTime = System.currentTimeMillis()
                val elapsed = System.currentTimeMillis() - downKeyDownTime
                if (!isDownKeyLongPressed && elapsed > 500) {
                    isDownKeyLongPressed = true
                    if (chapters.size > 1) {
                        onChapterListToggle(true)
                        onShowControlsChange(true)
                    }
                }
            } else if (isActionUp) {
                if (!isDownKeyLongPressed) {
                    onShowControlsChange(true); onSceneSearchToggle(true)
                }
                downKeyDownTime = 0L; isDownKeyLongPressed = false
            }
            return true
        }

        if (keyCode == NativeKeyEvent.KEYCODE_DPAD_UP) {
            val isChapterMode = !isModern || !showControls
            if (!isChapterMode) return false
            if (isActionDown) {
                onShowControlsChange(true)
                if (!isModern) onSubMenuToggle(true)
            }
            return true
        }

        if (keyCode == NativeKeyEvent.KEYCODE_DPAD_CENTER || keyCode == NativeKeyEvent.KEYCODE_ENTER) {
            if (isActionDown) {
                return true
            } else if (isActionUp) {
                onShowControlsChange(true)
                togglePlayPause(exoPlayerIsPlaying)
                if (exoPlayerIsPlaying) onPause() else onPlay()
                return true
            }
        }

        return false
    }
}

@Composable
fun rememberVideoPlayerState(): VideoPlayerState {
    val state = remember { VideoPlayerState() }

    // ★ 追加: キー割り当てを読み込んで反映する。
    // Flow を購読しているため、設定画面で割り当てを変えると再起動せずに反映される
    // (OkHttpClient のように組み立て時点で確定するものとは違い、毎回引き直せるため)。
    val context = LocalContext.current
    LaunchedEffect(context) {
        runCatching {
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                KeyBindingEntryPoint::class.java
            ).keyBindingRepository().bindings.collect { state.keyBindings = KeyBindingResolver(it) }
        }.onFailure {
            // 読み込めなくても既定値で動くので、再生そのものは止めない
            Log.w("VideoPlayerState", "キー割り当ての読み込みに失敗したため既定値を使う", it)
        }
    }
    return state
}
