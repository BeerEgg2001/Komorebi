package com.beeregg2001.komorebi.ui.setting

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.common.AppStrings
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.data.keybinding.ActionScope
import com.beeregg2001.komorebi.data.keybinding.KeyAction
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue

/**
 * keyCode を利用者に見せるための表記。
 *
 * Android が名前を持っているキーはその名前を添える。知らないキーコードでも
 * 数値だけは出す。**利用者が自分のリモコンのキーを識別できることが目的**なので、
 * 名前が分からないからといって伏せてしまうと役に立たない。
 */
/** 数字キーの個数 (1〜12)。テレビのリモコンに合わせている。 */
private const val NUMBER_KEY_COUNT = 12

fun describeKeyCode(keyCode: Int): String {
    val name = runCatching { NativeKeyEvent.keyCodeToString(keyCode) }.getOrNull()
    // keyCodeToString は未知のキーに "KEYCODE_(1234)" のような文字列を返す
    val readable = name?.removePrefix("KEYCODE_")?.takeIf { it.isNotBlank() && !it.startsWith("(") }
    return if (readable != null) "$readable ($keyCode)" else "キーコード $keyCode"
}

/** 複数割り当てられている場合も含めた表記。未割り当てならその旨を返す。 */
fun describeKeyCodes(codes: Set<Int>): String =
    if (codes.isEmpty()) AppStrings.KEY_BINDING_UNASSIGNED
    else codes.sorted().joinToString(" / ") { describeKeyCode(it) }

@Composable
fun KeyBindingSettingsContent(
    bindings: Map<KeyAction, Set<Int>>,
    lastUnassignedKeyCode: Int?,
    onAssign: (KeyAction) -> Unit,
    onResetAll: () -> Unit,
    // ★ 追加: 数字キーの割り当て (項目5 段階6)
    channelAssignments: Map<Int, String>,
    onOpenChannelNumber: (Int) -> Unit,
    onResetAllChannelNumbers: () -> Unit,
    // チャンネル表示ID から名前を引く。設定画面側がチャンネル一覧を持っているため委譲する。
    channelNameOf: (String) -> String,
    // ★ サイドバーから右キーで入ってくる先。SettingScreen が持つ
    // itemFocusRequesters[カテゴリ番号][0] がここへ渡される。
    // 独自に remember したものを使うと、サイドバーの right が
    // どこにも付いていない FocusRequester を指すことになり、右キーで入れなくなる。
    firstItemR: FocusRequester,
    sidebarR: FocusRequester,
    onClick: (FocusRequester) -> Unit
) {
    val liveActions = remember { KeyAction.forScope(ActionScope.LIVE) }
    val videoActions = remember { KeyAction.forScope(ActionScope.VIDEO) }
    // 項目の数はアクションの数で決まるので、ここで確保する
    // 先頭だけは呼び出し元から受け取る (サイドバーの移動先になっているため)。
    // アクション + 数字キー 12 個 + 各セクションの「すべて既定に戻す」2つ を通しで持ち、
    // 上下の繋がりが途切れないようにする。
    // ★ 修正: 以前は数字キーの分を確保しておらず、FocusRequester も付けていなかったため、
    // 字幕の切り替えから下キーを押すと数字キーを飛ばして「すべて既定に戻す」へ飛んでいた。
    val itemCount = liveActions.size + videoActions.size + NUMBER_KEY_COUNT + 2
    val itemRs = remember(liveActions.size, videoActions.size, firstItemR) {
        listOf(firstItemR) + List(itemCount - 1) { FocusRequester() }
    }
    // 数字キーが始まる位置
    val numberKeyStart = liveActions.size + videoActions.size

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            AppStrings.SETTINGS_CATEGORY_KEY_BINDING,
            style = MaterialTheme.typography.headlineSmall,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )

        SettingsSection(AppStrings.KEY_BINDING_SECTION_LIVE) {
            liveActions.forEachIndexed { index, action ->
                KeyBindingItem(
                    action = action,
                    codes = bindings[action] ?: action.defaultKeyCodes,
                    requester = itemRs[index],
                    up = itemRs.getOrNull(index - 1),
                    down = itemRs.getOrNull(index + 1),
                    sidebarR = sidebarR,
                    onClick = { onClick(itemRs[index]); onAssign(action) }
                )
            }
        }

        SettingsSection(AppStrings.KEY_BINDING_SECTION_VIDEO) {
            videoActions.forEachIndexed { i, action ->
                val index = liveActions.size + i
                KeyBindingItem(
                    action = action,
                    codes = bindings[action] ?: action.defaultKeyCodes,
                    requester = itemRs[index],
                    up = itemRs.getOrNull(index - 1),
                    down = itemRs.getOrNull(index + 1),
                    sidebarR = sidebarR,
                    onClick = { onClick(itemRs[index]); onAssign(action) }
                )
            }
        }

        // ★ 追加: 数字キーの割り当て (項目5 段階6)。
        // テレビの「チャンネル設定」に相当し、同じリモコン番号に複数の局がある地域で
        // よく見る局を先頭に指定できる。
        SettingsSection(AppStrings.CH_ASSIGN_SECTION) {
            Text(
                AppStrings.CH_ASSIGN_DESCRIPTION,
                style = MaterialTheme.typography.bodySmall,
                color = KomorebiTheme.colors.textSecondary,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            // 1〜12 を並べる。番号ごとに割り当て先を表示する。
            (1..NUMBER_KEY_COUNT).forEach { number ->
                val index = numberKeyStart + number - 1
                val assignedName = channelAssignments[number]
                SettingItem(
                    "数字キー $number",
                    assignedName?.let { channelNameOf(it) } ?: AppStrings.CH_ASSIGN_DEFAULT,
                    Icons.Default.Tv,
                    modifier = Modifier
                        .focusRequester(itemRs[index])
                        .focusProperties {
                            left = sidebarR
                            itemRs.getOrNull(index - 1)?.let { up = it }
                            itemRs.getOrNull(index + 1)?.let { down = it }
                        },
                    onClick = { onClick(itemRs[index]); onOpenChannelNumber(number) }
                )
            }

            val chResetIndex = numberKeyStart + NUMBER_KEY_COUNT
            SettingItem(
                AppStrings.CH_ASSIGN_RESET_ALL,
                "",
                Icons.Default.RestartAlt,
                modifier = Modifier
                    .focusRequester(itemRs[chResetIndex])
                    .focusProperties {
                        left = sidebarR
                        up = itemRs[chResetIndex - 1]
                        itemRs.getOrNull(chResetIndex + 1)?.let { down = it }
                    },
                onClick = { onClick(itemRs[chResetIndex]); onResetAllChannelNumbers() }
            )
        }

        SettingsSection(AppStrings.KEY_BINDING_SECTION_DIAGNOSTIC) {
            // 割り当てのないキーが押されたら、その keyCode をここに出す。
            // 利用者が自分のリモコンのキーコードを自力で調べられるようにするためで、
            // 問い合わせを受けたときも「ここの表示を教えてください」で済む。
            SettingItem(
                AppStrings.KEY_BINDING_LAST_UNASSIGNED,
                lastUnassignedKeyCode?.let { describeKeyCode(it) }
                    ?: AppStrings.KEY_BINDING_LAST_UNASSIGNED_NONE,
                Icons.Default.HelpOutline,
                modifier = Modifier.focusProperties { left = sidebarR },
                onClick = {}
            )

            val resetIndex = itemRs.lastIndex   // 一覧全体の最後
            SettingItem(
                AppStrings.KEY_BINDING_RESET_ALL,
                "",
                Icons.Default.RestartAlt,
                modifier = Modifier
                    .focusRequester(itemRs[resetIndex])
                    .focusProperties {
                        left = sidebarR
                        up = itemRs.getOrNull(resetIndex - 1) ?: FocusRequester.Cancel
                        // ★ 末尾なので下は止める。指定しないと Compose が最も近い
                        // focusable を探しに行き、サイドバーの「ホームに戻る」へ飛ぶ。
                        down = FocusRequester.Cancel
                    },
                onClick = { onClick(itemRs[resetIndex]); onResetAll() }
            )
        }
    }
}

@Composable
private fun KeyBindingItem(
    action: KeyAction,
    codes: Set<Int>,
    requester: FocusRequester,
    up: FocusRequester?,
    down: FocusRequester?,
    sidebarR: FocusRequester,
    onClick: () -> Unit
) {
    SettingItem(
        action.displayName,
        describeKeyCodes(codes),
        Icons.Default.Keyboard,
        modifier = Modifier
            .focusRequester(requester)
            .focusProperties {
                left = sidebarR
                up?.let { this.up = it }
                down?.let { this.down = it }
            },
        onClick = onClick
    )
}

/**
 * 押されたキーを受け取って割り当てるダイアログ。
 *
 * **ここだけはナビゲーションキーも含めてすべてのキーを横取りする。**
 * 「押されたキーを記録する」という性質上そうせざるを得ないが、
 * **戻るキーだけは割り当て対象から外し、常に取り消しとして扱う。**
 * これを忘れるとダイアログから出られなくなる。
 */
@Composable
fun KeyAssignDialog(
    action: KeyAction,
    currentCodes: Set<Int>,
    onAssign: (Int) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KomorebiTheme.colors
    val captureRequester = remember { FocusRequester() }
    LaunchedEffect(action) { captureRequester.safeRequestFocus("KeyAssignDialog") }

    // ★ 重要: このダイアログは決定キーで開かれるため、**開いた操作の KeyUp がここへ届く**。
    // それを拾ってしまうと、押した覚えのない決定キーが即座に割り当てられて閉じる。
    // Down と Up が揃ったものだけを受け付けることで、開く操作の Up を読み飛ばす。
    var sawKeyDown by remember(action) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.85f))
            .focusRequester(captureRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                val code = event.nativeKeyEvent.keyCode
                when (event.type) {
                    KeyEventType.KeyDown -> sawKeyDown = true

                    KeyEventType.KeyUp -> {
                        // このダイアログを開いた操作の Up は読み飛ばす
                        if (sawKeyDown) {
                            when (code) {
                                // 戻る系は取り消し専用。
                                // 割り当ててしまうと閉じる手段が無くなる
                                NativeKeyEvent.KEYCODE_BACK,
                                NativeKeyEvent.KEYCODE_ESCAPE -> onDismiss()

                                else -> onAssign(code)
                            }
                        }
                    }

                    else -> Unit
                }
                // 押されたキーは外へ漏らさない。背後の一覧が動いてしまうため
                true
            },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            colors = SurfaceDefaults.colors(containerColor = colors.surface),
            modifier = Modifier.width(560.dp)
        ) {
            Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = action.displayName,
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(16.dp)
                Text(
                    text = AppStrings.KEY_BINDING_DIALOG_MESSAGE,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(12.dp)
                Text(
                    text = "${AppStrings.KEY_BINDING_DIALOG_CURRENT}: ${describeKeyCodes(currentCodes)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
                Spacer(24.dp)
                Text(
                    text = AppStrings.KEY_BINDING_DIALOG_HINT,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                Spacer(24.dp)
                // ★ 修正: ここに「既定に戻す」ボタンを置いていたが、このダイアログは
                // 押されたキーをすべて拾うためボタンへフォーカスを渡せず、押せなかった。
                // 表示だけされて選べないのは紛らわしいので取り除き、
                // 既定へ戻す操作は一覧の「すべて既定に戻す」に集約する。
            }
        }
    }
}

@Composable
private fun Spacer(height: androidx.compose.ui.unit.Dp) {
    Box(modifier = Modifier.height(height))
}
