package com.beeregg2001.komorebi.ui.live

import android.content.Context
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import com.beeregg2001.komorebi.common.AppStrings
import com.beeregg2001.komorebi.data.model.AudioMode
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.StreamEncoding
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.StreamSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.beeregg2001.komorebi.data.keybinding.KeyBindingResolver
import com.beeregg2001.komorebi.data.keybinding.ChannelAssignMode
import com.beeregg2001.komorebi.data.keybinding.SHARED_ASSIGN_SCOPE
import com.beeregg2001.komorebi.data.keybinding.KeyAction
import com.beeregg2001.komorebi.data.keybinding.ChannelNumberKeys

data class SignalMetadata(
    val videoRes: String = "-",
    val videoCodec: String = "-",
    val videoBitrate: String = "-",
    val verticalFreq: String = "-",
    val audioCodec: String = "-",
    val audioChannels: String = "-",
    val audioSampleRate: String = "-",
    val bufferDuration: String = "-",
    val droppedFrames: String = "0"
)

enum class LCropMode { HIDDEN, MENU, DIRECT_ADJUST }
enum class ZoomOrigin { TopLeft, TopRight, BottomLeft, BottomRight }

@Stable

/**
 * 画面の操作に使うキー。未割当キーとして記録しない。
 *
 * これらは利用者が割り当てを変える対象ではなく、記録しても
 * 「最後に押された未割当キー」が十字キーで埋まるだけで役に立たない。
 */
private val NAVIGATION_KEY_CODES = setOf(
    android.view.KeyEvent.KEYCODE_DPAD_UP,
    android.view.KeyEvent.KEYCODE_DPAD_DOWN,
    android.view.KeyEvent.KEYCODE_DPAD_LEFT,
    android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
    android.view.KeyEvent.KEYCODE_DPAD_CENTER,
    android.view.KeyEvent.KEYCODE_ENTER,
    android.view.KeyEvent.KEYCODE_NUMPAD_ENTER,
    android.view.KeyEvent.KEYCODE_BACK,
    android.view.KeyEvent.KEYCODE_ESCAPE
)

class LivePlayerState(
    val context: Context
) {
    var currentAudioMode by mutableStateOf(AudioMode.MAIN)

    // ★ 修正: initialQuality 引数に頼らず、空の状態で安全に初期化する
    var currentQuality by mutableStateOf(
        StreamQuality(
            label = "読み込み中...",
            value = "",
            isRawTs = false
        )
    )
    var currentStreamSource by mutableStateOf(StreamSource.KONOMITV)

    var isEdcbDirect by mutableStateOf(false)

    var playerError by mutableStateOf<String?>(null)
    var isPlayerPlaying by mutableStateOf(false)
    var signalInfo by mutableStateOf(SignalMetadata())
    var sseStatus by mutableStateOf("Standby")
    var sseDetail by mutableStateOf(AppStrings.SSE_CONNECTING)
    var dualSseStatus by mutableStateOf("Standby")
    var dualSseDetail by mutableStateOf(AppStrings.SSE_CONNECTING)

    var retryKey by mutableIntStateOf(0)
    var isSignalInfoVisible by mutableStateOf(false)

    var isDualDisplayMode by mutableStateOf(false)
    var activeDualPlayerIndex by mutableIntStateOf(0)
    var dualRightChannel by mutableStateOf<Channel?>(null)

    var leftScreenWeight by mutableFloatStateOf(1f)
    var rightScreenWeight by mutableFloatStateOf(1f)

    var isCenterLongPressHandled by mutableStateOf(false)
    var lastInteractionTime by mutableLongStateOf(System.currentTimeMillis())

    var backKeyDownTime by mutableLongStateOf(0L)
    var isBackKeyLongPressed by mutableStateOf(false)

    var previousStreamSource by mutableStateOf<StreamSource?>(null)

    var currentEncoding by mutableStateOf(StreamEncoding.fromValue("h264"))
    // ★ 追加: KonomiTVのoriginal画質選択中にデュアル表示/PiPへ入った際の自動ダウングレード用。
    // originalはソース自体はKonomiTVのままなので、previousStreamSourceと違い画質とエンコードを退避・復元する
    var previousEncoding by mutableStateOf<StreamEncoding?>(null)
    var previousQuality by mutableStateOf<StreamQuality?>(null)

    var lCropEnabled by mutableStateOf(false)
    var lCropMode by mutableStateOf(LCropMode.HIDDEN)
    /**
     * keyCode と論理アクションの対応。
     *
     * DataStore から読み込むまでは既定値を使う。標準的な keyCode なら既定値で効くため、
     * 読み込み待ちで操作を取りこぼすことがない。詳細は docs/design/key_binding.md を参照。
     */
    var keyBindings by mutableStateOf(KeyBindingResolver.DEFAULT)

    /**
     * 数字キーに割り当てられたチャンネル (放送波 → リモコン番号 → チャンネル表示ID)。
     *
     * テレビの「チャンネル設定」に相当する。設定していない番号は含まれず、
     * その場合は remocon_Id による既定の選局になる。
     */
    var channelNumberAssignments by mutableStateOf<Map<String, Map<Int, String>>>(emptyMap())

    /** 数字キーの割り当てを放送波ごとに持つか、1組だけ持つか。 */
    var channelNumberAssignMode by mutableStateOf(ChannelAssignMode.DEFAULT)

    var lCropZoom by mutableFloatStateOf(100f)
    var lCropX by mutableFloatStateOf(0f)
    var lCropY by mutableFloatStateOf(0f)
    var lCropOrigin by mutableStateOf(ZoomOrigin.TopRight)

    fun toggleDualScreenSize() {
        if (activeDualPlayerIndex == 0) {
            if (leftScreenWeight == 1f && rightScreenWeight == 1f) {
                leftScreenWeight = 0.6f
                rightScreenWeight = 1.4f
            } else if (leftScreenWeight < 1f) {
                leftScreenWeight = 1.4f
                rightScreenWeight = 0.6f
            } else {
                leftScreenWeight = 1f
                rightScreenWeight = 1f
            }
        } else {
            if (rightScreenWeight == 1f && leftScreenWeight == 1f) {
                rightScreenWeight = 0.6f
                leftScreenWeight = 1.4f
            } else if (rightScreenWeight < 1f) {
                rightScreenWeight = 1.4f
                leftScreenWeight = 0.6f
            } else {
                rightScreenWeight = 1f
                leftScreenWeight = 1f
            }
        }
    }

    fun retry() {
        playerError = null
        retryKey++
    }

    /**
     * リモコンキーID が [remoconId] の放送局へ切り替える。
     *
     * 同じ番号に複数の放送局がある場合 (地域違いやサブチャンネルなど) は、
     * **いま見ているものが候補に含まれていれば次の候補へ送る。** テレビのリモコンで
     * 同じ数字を続けて押したときの挙動に合わせている。
     *
     * 猶予時間は設けていない。「現在のチャンネルが候補の何番目か」だけで次を決められるため、
     * 最後に押した時刻を覚えておく必要がない。間を空けて押しても同じように送られる。
     */
    private fun selectChannelByRemoconId(
        remoconId: Int,
        currentChannelItem: Channel,
        groupedChannels: Map<String, List<Channel>>,
        onChannelSelect: (Channel) -> Unit,
        onShowOverlayChange: (Boolean) -> Unit,
        onManualOverlayChange: (Boolean) -> Unit,
        onPinnedOverlayChange: (Boolean) -> Unit,
        onShowToast: (String) -> Unit
    ) {
        val allChannels = groupedChannels.values.flatten()
        // いま見ている放送種別。地デジを見ているときに BS の同じ番号へ飛ぶと、
        // 利用者の意図と違う動きになるため、既定ではこの中だけで探す。
        val currentType = groupedChannels.entries
            .find { (_, list) -> list.any { it.id == currentChannelItem.id } }?.key

        // 割り当てをどの組から引くか。放送波ごとに持つ設定ならいま見ている放送波、
        // 1組だけ持つ設定なら放送波によらない擬似的なキーを使う。
        val scope = when (channelNumberAssignMode) {
            ChannelAssignMode.SHARED -> SHARED_ASSIGN_SCOPE
            ChannelAssignMode.PER_TYPE -> currentType
        }
        val assignedId = scope?.let { channelNumberAssignments[it]?.get(remoconId) }

        // ★ 重要: 割り当て先は remocon_Id が番号と一致するとは限らない。
        // テレビの「チャンネル設定」と同じく、放送波の中であれば任意の局を
        // 任意の番号へ割り当てられるようにしたため、
        // 「その番号の局」の中から探すと指定が無視されてしまう。全体から引く。
        val assigned = assignedId?.let { id -> allChannels.firstOrNull { it.displayChannelId == id } }

        val ordered = if (assigned != null) {
            // 指定された局を先頭に、**その局と同じリモコン番号の局**を続ける。
            // 固定にせず続けて押せるようにするのは、サブチャンネルへ移れるようにするため。
            // 「その番号の局」ではなく「指定した局の仲間」を続けるので、
            // 例えば 4 に NHK を指定すると、続けて押したときに NHK のサブチャンネルへ送れる。
            val siblings = allChannels.filter {
                it.type == assigned.type && it.remocon_Id == assigned.remocon_Id
            }
            listOf(assigned) + (siblings - assigned)
        } else {
            // 未設定の番号は従来どおり remocon_Id で選ぶ。
            val pool = if (currentType != null) groupedChannels[currentType].orEmpty() else allChannels
            pool.filter { it.remocon_Id == remoconId }
        }

        if (ordered.isEmpty()) {
            onShowToast("リモコン $remoconId のチャンネルは見つかりませんでした")
            return
        }

        val currentIndex = ordered.indexOfFirst { it.id == currentChannelItem.id }
        // 候補に入っていなければ先頭、入っていれば次へ (末尾なら先頭へ戻る)
        val next = ordered[(currentIndex + 1) % ordered.size]

        onManualOverlayChange(false)
        onPinnedOverlayChange(false)
        onShowOverlayChange(false)
        onChannelSelect(next)
        // 選局が成功したときはトーストを出さない。
        // ライブ視聴では選局時にオーバーレイがチャンネル名を表示するため、
        // トーストと二重になる。見つからなかったときだけ知らせる。
    }

    /**
     * 現在のチャンネルから [direction] 個ぶん離れたチャンネルへ切り替える。
     *
     * [direction] は +1 で次、-1 で前。同じ放送種別のグループ内で巡回し、
     * 端まで来たら反対側の端へ回る (従来の左右キーの挙動をそのまま踏襲している)。
     *
     * 切り替えるときはオーバーレイを畳む。選局したのに前の番組の情報が
     * 残って見えると紛らわしいため。
     */
    private fun switchChannelRelative(
        currentChannelItem: Channel,
        groupedChannels: Map<String, List<Channel>>,
        direction: Int,
        onChannelSelect: (Channel) -> Unit,
        onShowOverlayChange: (Boolean) -> Unit,
        onManualOverlayChange: (Boolean) -> Unit,
        onPinnedOverlayChange: (Boolean) -> Unit
    ) {
        val group = groupedChannels.values
            .find { list -> list.any { it.id == currentChannelItem.id } } ?: return
        val index = group.indexOfFirst { it.id == currentChannelItem.id }
        if (index == -1 || group.isEmpty()) return

        // 剰余が負になり得るので size を足してから丸める
        val next = ((index + direction) % group.size + group.size) % group.size

        onManualOverlayChange(false)
        onPinnedOverlayChange(false)
        onShowOverlayChange(false)
        onChannelSelect(group[next])
    }

    fun handleKeyEvent(
        keyEvent: KeyEvent,
        isSubMenuOpen: Boolean,
        isMiniListOpen: Boolean,
        showOverlay: Boolean,
        isManualOverlay: Boolean,
        isPinnedOverlay: Boolean,
        currentChannelItem: Channel,
        groupedChannels: Map<String, List<Channel>>,
        scrollState: ScrollState,
        scope: CoroutineScope,
        onChannelSelect: (Channel) -> Unit,
        onShowOverlayChange: (Boolean) -> Unit,
        onManualOverlayChange: (Boolean) -> Unit,
        onPinnedOverlayChange: (Boolean) -> Unit,
        onSubMenuToggle: (Boolean) -> Unit,
        onMiniListToggle: (Boolean) -> Unit,
        onShowToast: (String) -> Unit,
        onPiPRequested: () -> Unit,
        onBackPressed: () -> Unit,
        // ★ 追加: 論理アクションに対応する処理 (項目5 段階3)。
        // リモコンの専用キーから直接呼べるようにするためのもので、
        // キーが割り当てられていなければ呼ばれない。
        onOpenGuide: () -> Unit = {},
        onToggleCaptions: () -> Unit = {},
        // ★ 追加: 割り当てのないキーが押されたときに呼ばれる (項目5 段階5)
        onUnassignedKey: (Int) -> Unit = {},
        // ★ 追加: 音声切替キーから呼ばれる (項目5 段階4 / Issue #102)
        onToggleAudio: () -> Unit = {}
    ): Boolean {
        if (lCropMode == LCropMode.DIRECT_ADJUST) {
            val keyCode = keyEvent.nativeKeyEvent.keyCode
            val isTargetKey = keyCode in listOf(
                android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN,
                android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
                android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER,
                android.view.KeyEvent.KEYCODE_BACK, android.view.KeyEvent.KEYCODE_ESCAPE
            )

            if (isTargetKey) {
                val isActionDown = keyEvent.type == KeyEventType.KeyDown
                if (!isActionDown) return true

                when (keyCode) {
                    // ★ 修正: 以前は範囲制限が無く、押し続けると映像を画面外まで飛ばせてしまい、
                    // 戻すには逆方向へ同じ回数押すしかなかった。録画再生側と同じ範囲に揃える。
                    // 刻み幅 (2f) はライブ側の従来値のまま。
                    android.view.KeyEvent.KEYCODE_DPAD_UP -> lCropY = (lCropY - 2f).coerceIn(-100f, 100f)
                    android.view.KeyEvent.KEYCODE_DPAD_DOWN -> lCropY = (lCropY + 2f).coerceIn(-100f, 100f)
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> lCropX = (lCropX - 2f).coerceIn(-100f, 100f)
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> lCropX = (lCropX + 2f).coerceIn(-100f, 100f)
                    android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER -> {
                        lCropZoom = when {
                            lCropZoom < 125f -> 125f
                            lCropZoom < 150f -> 150f
                            lCropZoom < 175f -> 175f
                            lCropZoom < 200f -> 200f
                            else -> 100f
                        }
                    }

                    android.view.KeyEvent.KEYCODE_BACK, android.view.KeyEvent.KEYCODE_ESCAPE -> lCropMode =
                        LCropMode.MENU
                }
                return true
            }
            return false
        }

        if (lCropMode == LCropMode.MENU) return false
        if (this.playerError != null || isSubMenuOpen || isMiniListOpen) return false

        val keyCode = keyEvent.nativeKeyEvent.keyCode
        val isActionDown = keyEvent.type == KeyEventType.KeyDown
        val isActionUp = keyEvent.type == KeyEventType.KeyUp
        val repeatCount = keyEvent.nativeKeyEvent.repeatCount

        if (isActionDown) {
            this.lastInteractionTime = System.currentTimeMillis()
        }

        // ★ 追加: 数字キーによる直接選局 (項目5 段階4)。
        // テレビのリモコンの「1」〜「12」と同じ操作で、放送局のリモコンキーID へ切り替える。
        // 論理アクションより先に見るのは、数字キーは割り当ての対象外で、
        // 他のアクションと衝突しないため。
        if (isActionDown) {
            ChannelNumberKeys.remoconIdOf(keyCode)?.let { remoconId ->
                selectChannelByRemoconId(
                    remoconId, currentChannelItem, groupedChannels,
                    onChannelSelect, onShowOverlayChange,
                    onManualOverlayChange, onPinnedOverlayChange, onShowToast
                )
                return true
            }
        }

        // ★ 追加: リモコンの専用キー (項目5 段階3)。
        // 十字キーや決定キーより先に見るのは、専用キーは画面の状態によらず
        // 同じ働きをするべきだから。サブメニューを開いていても選局できる。
        // 割り当てのないキーはここを素通りし、従来どおりの処理へ進む。
        if (isActionDown) {
            when (keyBindings.actionOf(keyCode)) {
                KeyAction.CHANNEL_UP -> {
                    switchChannelRelative(
                        currentChannelItem, groupedChannels, 1,
                        onChannelSelect, onShowOverlayChange,
                        onManualOverlayChange, onPinnedOverlayChange
                    )
                    return true
                }

                KeyAction.CHANNEL_DOWN -> {
                    switchChannelRelative(
                        currentChannelItem, groupedChannels, -1,
                        onChannelSelect, onShowOverlayChange,
                        onManualOverlayChange, onPinnedOverlayChange
                    )
                    return true
                }

                KeyAction.OPEN_GUIDE -> {
                    onOpenGuide()
                    return true
                }

                KeyAction.SHOW_INFO -> {
                    // 情報キーは「出す」だけでなく「消す」もできたほうが扱いやすい。
                    // 手動で出したオーバーレイが表示中なら畳む。
                    if (showOverlay && isManualOverlay) {
                        onManualOverlayChange(false)
                        onPinnedOverlayChange(false)
                        onShowOverlayChange(false)
                    } else {
                        onManualOverlayChange(true)
                        onShowOverlayChange(true)
                    }
                    return true
                }

                KeyAction.TOGGLE_CAPTIONS -> {
                    onToggleCaptions()
                    return true
                }

                KeyAction.TOGGLE_AUDIO -> {
                    onToggleAudio()
                    return true
                }

                // ★ 追加: どのアクションにも割り当てられていないキーを記録する (項目5 段階5)。
                // 利用者が設定画面で自分のリモコンの keyCode を調べられるようにするため。
                // 画面操作に使うキーは記録しない。十字キーで埋まってしまうと役に立たない。
                null -> if (keyCode !in NAVIGATION_KEY_CODES) onUnassignedKey(keyCode)

                else -> Unit
            }
        }

        if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || keyCode == android.view.KeyEvent.KEYCODE_ENTER) {
            if (isActionDown) {
                if (keyEvent.nativeKeyEvent.repeatCount > 0 && !isCenterLongPressHandled) {
                    isCenterLongPressHandled = true
                    return true
                }
                return true
            } else if (isActionUp) {
                if (isCenterLongPressHandled) {
                    isCenterLongPressHandled = false
                    return true
                } else {
                    if (this.isDualDisplayMode) {
                        this.toggleDualScreenSize()
                        return true
                    }
                    if (showOverlay) {
                        onShowOverlayChange(false)
                        onManualOverlayChange(false)
                        onPinnedOverlayChange(true)
                    } else if (isPinnedOverlay) {
                        onPinnedOverlayChange(false)
                    } else {
                        onShowOverlayChange(true)
                        onManualOverlayChange(true)
                        onPinnedOverlayChange(false)
                    }
                    return true
                }
            }
        }

        if (keyCode == android.view.KeyEvent.KEYCODE_BACK || keyCode == android.view.KeyEvent.KEYCODE_ESCAPE) {
            if (this.isDualDisplayMode) {
                if (isActionDown) {
                    if (repeatCount == 0) {
                        backKeyDownTime = System.currentTimeMillis()
                    }
                    return true
                } else if (isActionUp) {
                    if (backKeyDownTime > 0) {
                        this.isDualDisplayMode = false
                        this.leftScreenWeight = 1f
                        this.rightScreenWeight = 1f
                        this.previousStreamSource?.let {
                            this.currentStreamSource = it
                            this.previousStreamSource = null
                        }
                    }
                    backKeyDownTime = 0L
                    return true
                }
                return true
            }

            if (isActionDown) {
                if (repeatCount == 0) {
                    backKeyDownTime = System.currentTimeMillis()
                    isBackKeyLongPressed = false
                } else {
                    val elapsed = System.currentTimeMillis() - backKeyDownTime
                    if (!isBackKeyLongPressed && elapsed > 500) {
                        isBackKeyLongPressed = true
                        onPiPRequested()
                    }
                }
                return true
            } else if (isActionUp) {
                val elapsed = System.currentTimeMillis() - backKeyDownTime
                if (!isBackKeyLongPressed && elapsed < 500) {
                    onBackPressed()
                }
                backKeyDownTime = 0L
                isBackKeyLongPressed = false
                return true
            }
        }

        if (!isActionDown) return false

        if (!isMiniListOpen) {
            if (this.isDualDisplayMode) {
                if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT || keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
                    this.activeDualPlayerIndex =
                        if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT) 0 else 1
                    return true
                }
            } else {
                val currentGroupList =
                    groupedChannels.values.find { list -> list.any { it.id == currentChannelItem.id } }
                if (currentGroupList != null) {
                    val currentIndex =
                        currentGroupList.indexOfFirst { it.id == currentChannelItem.id }
                    if (currentIndex != -1) {
                        when (keyCode) {
                            // ★ 修正: 選局の処理は switchChannelRelative() へ寄せた。
                            // CHANNEL_UP / CHANNEL_DOWN キーと同じ道を通すことで、
                            // 片方だけ挙動が変わってしまうのを防ぐ。
                            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> {
                                switchChannelRelative(
                                    currentChannelItem, groupedChannels, -1,
                                    onChannelSelect, onShowOverlayChange,
                                    onManualOverlayChange, onPinnedOverlayChange
                                )
                                return true
                            }

                            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                switchChannelRelative(
                                    currentChannelItem, groupedChannels, 1,
                                    onChannelSelect, onShowOverlayChange,
                                    onManualOverlayChange, onPinnedOverlayChange
                                )
                                return true
                            }
                        }
                    }
                }
            }
        }

        when (keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                if (showOverlay && isManualOverlay) {
                    scope.launch { scrollState.animateScrollTo(scrollState.value - 200) }
                    return true
                }
                if (!showOverlay && !isPinnedOverlay && !isMiniListOpen) {
                    onSubMenuToggle(true)
                    return true
                }
            }

            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (showOverlay && isManualOverlay) {
                    scope.launch { scrollState.animateScrollTo(scrollState.value + 200) }
                    return true
                }
                if (!showOverlay && !isPinnedOverlay && !isMiniListOpen) {
                    onMiniListToggle(true)
                    return true
                }
            }
        }
        return false
    }
}

@Composable
fun rememberLivePlayerState(
    context: Context
): LivePlayerState {
    return remember {
        LivePlayerState(context)
    }
}