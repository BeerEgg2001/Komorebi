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
import com.beeregg2001.komorebi.common.requestFocusWhenReady
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.data.keybinding.ActionScope
import com.beeregg2001.komorebi.data.keybinding.ChannelAssignMode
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

/**
 * リモコンキー設定の下位ページ。
 *
 * **1つの画面にすべて出すとスクロールが長くなりすぎる**ため、入口のメニューから
 * 目的の節へ入る形にしている。右ペインの中身を差し替える方式で、別画面は作らない。
 */
enum class KeyBindingPage { ACTIONS, NUMBERS, DIAGNOSTIC }

/** 放送波の表示名。[Channel.type] の値をそのまま出すと分かりにくいため。 */
fun describeChannelType(type: String): String = when (type) {
    "GR" -> "地デジ"
    "BS" -> "BS"
    "CS" -> "CS"
    "SKY" -> "スカパー！"
    "STARDIGIO" -> "StarDigio"
    else -> type
}

@Composable
fun KeyBindingSettingsContent(
    // ★ 追加: 表示中の下位ページ。null なら入口のメニュー (項目5 段階7)
    page: KeyBindingPage?,
    onOpenPage: (KeyBindingPage) -> Unit,
    bindings: Map<KeyAction, Set<Int>>,
    lastUnassignedKeyCode: Int?,
    onAssign: (KeyAction) -> Unit,
    onResetAll: () -> Unit,
    // ★ 追加: 数字キーの割り当て (項目5 段階6)
    assignMode: ChannelAssignMode,
    onAssignModeChange: (ChannelAssignMode) -> Unit,
    // 編集中の放送波。SHARED のときは使わない。
    assignType: String?,
    availableTypes: List<String>,
    onAssignTypeChange: (String) -> Unit,
    // いま編集している組の割り当て (リモコン番号 → チャンネル表示ID)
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
    // ★ 下位ページへ入ったら先頭の項目へフォーカスを移す。
    // ページを切り替えると前の画面の項目が消えるため、何もしないと
    // フォーカスの行き先が無くなり操作できなくなる。
    // メニューへ戻るときは戻るキーの処理が元の項目へ復帰させるので、ここでは何もしない。
    LaunchedEffect(page) {
        // 固定時間の delay ではなくフレーム単位で待つ (docs/design/focus_management.md 方針A)。
        // 組み上がっていれば待ち時間ゼロで当たり、間に合わなければ次フレームで再試行する。
        if (page != null) firstItemR.requestFocusWhenReady("KeyBindingPage_Enter")
    }

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            when (page) {
                null -> AppStrings.SETTINGS_CATEGORY_KEY_BINDING
                KeyBindingPage.ACTIONS -> AppStrings.KEY_BINDING_PAGE_ACTIONS
                KeyBindingPage.NUMBERS -> AppStrings.CH_ASSIGN_SECTION
                KeyBindingPage.DIAGNOSTIC -> AppStrings.KEY_BINDING_SECTION_DIAGNOSTIC
            },
            style = MaterialTheme.typography.headlineSmall,
            color = KomorebiTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )

        when (page) {
            null -> KeyBindingMenu(onOpenPage, firstItemR, sidebarR, onClick)
            KeyBindingPage.ACTIONS ->
                KeyBindingActionsPage(bindings, onAssign, onResetAll, firstItemR, sidebarR, onClick)
            KeyBindingPage.NUMBERS -> ChannelNumberPage(
                assignMode, onAssignModeChange, assignType, availableTypes, onAssignTypeChange,
                channelAssignments, onOpenChannelNumber, onResetAllChannelNumbers,
                channelNameOf, firstItemR, sidebarR, onClick
            )
            KeyBindingPage.DIAGNOSTIC ->
                KeyBindingDiagnosticPage(lastUnassignedKeyCode, firstItemR, sidebarR, onClick)
        }
    }
}

/**
 * 項目を縦に並べ、上下の繋がりを通しで張る。
 *
 * **先頭だけは呼び出し元から受け取った FocusRequester を使う。**
 * サイドバーの右移動先がそこを指しているため、別のものを使うと右キーで入れなくなる。
 */
@Composable
private fun rememberPaneRequesters(count: Int, firstItemR: FocusRequester): List<FocusRequester> =
    remember(count, firstItemR) { listOf(firstItemR) + List((count - 1).coerceAtLeast(0)) { FocusRequester() } }

/** 項目1つぶんの focusProperties。末尾では下を止める (指定しないとサイドバーへ飛ぶ)。 */
private fun Modifier.paneItem(
    rs: List<FocusRequester>,
    index: Int,
    sidebarR: FocusRequester
): Modifier = this
    .focusRequester(rs[index])
    .focusProperties {
        left = sidebarR
        up = rs.getOrNull(index - 1) ?: FocusRequester.Cancel
        down = rs.getOrNull(index + 1) ?: FocusRequester.Cancel
    }

/** 入口のメニュー。ここから各節へ入る。 */
@Composable
private fun KeyBindingMenu(
    onOpenPage: (KeyBindingPage) -> Unit,
    firstItemR: FocusRequester,
    sidebarR: FocusRequester,
    onClick: (FocusRequester) -> Unit
) {
    val entries = listOf(
        Triple(KeyBindingPage.ACTIONS, AppStrings.KEY_BINDING_PAGE_ACTIONS, Icons.Default.Keyboard),
        Triple(KeyBindingPage.NUMBERS, AppStrings.CH_ASSIGN_SECTION, Icons.Default.Tv),
        Triple(KeyBindingPage.DIAGNOSTIC, AppStrings.KEY_BINDING_SECTION_DIAGNOSTIC, Icons.Default.HelpOutline)
    )
    val rs = rememberPaneRequesters(entries.size, firstItemR)
    val descriptions = listOf(
        AppStrings.KEY_BINDING_PAGE_ACTIONS_DESC,
        AppStrings.KEY_BINDING_PAGE_NUMBERS_DESC,
        AppStrings.KEY_BINDING_PAGE_DIAGNOSTIC_DESC
    )

    SettingsSection("") {
        entries.forEachIndexed { index, (target, title, icon) ->
            SettingItem(
                title,
                descriptions[index],
                icon,
                modifier = Modifier.paneItem(rs, index, sidebarR),
                onClick = { onClick(rs[index]); onOpenPage(target) }
            )
        }
    }
}

/** キーの割り当てを変更する節。 */
@Composable
private fun KeyBindingActionsPage(
    bindings: Map<KeyAction, Set<Int>>,
    onAssign: (KeyAction) -> Unit,
    onResetAll: () -> Unit,
    firstItemR: FocusRequester,
    sidebarR: FocusRequester,
    onClick: (FocusRequester) -> Unit
) {
    val liveActions = remember { KeyAction.forScope(ActionScope.LIVE) }
    val videoActions = remember { KeyAction.forScope(ActionScope.VIDEO) }
    val rs = rememberPaneRequesters(liveActions.size + videoActions.size + 1, firstItemR)

    SettingsSection(AppStrings.KEY_BINDING_SECTION_LIVE) {
        liveActions.forEachIndexed { index, action ->
            KeyBindingItem(
                action = action,
                codes = bindings[action] ?: action.defaultKeyCodes,
                requester = rs[index],
                up = rs.getOrNull(index - 1),
                down = rs.getOrNull(index + 1),
                sidebarR = sidebarR,
                onClick = { onClick(rs[index]); onAssign(action) }
            )
        }
    }

    SettingsSection(AppStrings.KEY_BINDING_SECTION_VIDEO) {
        videoActions.forEachIndexed { i, action ->
            val index = liveActions.size + i
            KeyBindingItem(
                action = action,
                codes = bindings[action] ?: action.defaultKeyCodes,
                requester = rs[index],
                up = rs.getOrNull(index - 1),
                down = rs.getOrNull(index + 1),
                sidebarR = sidebarR,
                onClick = { onClick(rs[index]); onAssign(action) }
            )
        }
    }

    SettingsSection("") {
        val index = rs.lastIndex
        SettingItem(
            AppStrings.KEY_BINDING_RESET_ALL,
            "",
            Icons.Default.RestartAlt,
            modifier = Modifier.paneItem(rs, index, sidebarR),
            onClick = { onClick(rs[index]); onResetAll() }
        )
    }
}

/**
 * 数字キーの割り当てを変更する節。テレビの「チャンネル設定」に相当する。
 *
 * 放送波ごとに持つ設定のときは、どの放送波を編集するかもここで選ぶ。
 */
@Composable
private fun ChannelNumberPage(
    assignMode: ChannelAssignMode,
    onAssignModeChange: (ChannelAssignMode) -> Unit,
    assignType: String?,
    availableTypes: List<String>,
    onAssignTypeChange: (String) -> Unit,
    channelAssignments: Map<Int, String>,
    onOpenChannelNumber: (Int) -> Unit,
    onResetAllChannelNumbers: () -> Unit,
    channelNameOf: (String) -> String,
    firstItemR: FocusRequester,
    sidebarR: FocusRequester,
    onClick: (FocusRequester) -> Unit
) {
    val perType = assignMode == ChannelAssignMode.PER_TYPE
    // 「割り当て方」 + (放送波) + 数字キー12個 + 「すべて既定に戻す」
    val typeRow = if (perType) 1 else 0
    val rs = rememberPaneRequesters(1 + typeRow + NUMBER_KEY_COUNT + 1, firstItemR)

    SettingsSection("") {
        SettingItem(
            AppStrings.CH_ASSIGN_MODE,
            when (assignMode) {
                ChannelAssignMode.PER_TYPE -> AppStrings.CH_ASSIGN_MODE_PER_TYPE
                ChannelAssignMode.SHARED -> AppStrings.CH_ASSIGN_MODE_SHARED
            },
            Icons.Default.Tune,
            modifier = Modifier.paneItem(rs, 0, sidebarR),
            onClick = {
                onClick(rs[0])
                // 2択なので押すたびに入れ替える
                onAssignModeChange(
                    if (perType) ChannelAssignMode.SHARED else ChannelAssignMode.PER_TYPE
                )
            }
        )

        if (perType) {
            SettingItem(
                AppStrings.CH_ASSIGN_TYPE,
                assignType?.let { describeChannelType(it) } ?: "-",
                Icons.Default.SettingsInputAntenna,
                modifier = Modifier.paneItem(rs, 1, sidebarR),
                onClick = {
                    onClick(rs[1])
                    // 押すたびに次の放送波へ送る。数が少ないのでダイアログは出さない。
                    if (availableTypes.isNotEmpty()) {
                        val i = availableTypes.indexOf(assignType)
                        onAssignTypeChange(availableTypes[(i + 1) % availableTypes.size])
                    }
                }
            )
        }
    }

    SettingsSection("") {
        Text(
            if (perType) AppStrings.CH_ASSIGN_DESCRIPTION_PER_TYPE
            else AppStrings.CH_ASSIGN_DESCRIPTION_SHARED,
            style = MaterialTheme.typography.bodySmall,
            color = KomorebiTheme.colors.textSecondary,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        (1..NUMBER_KEY_COUNT).forEach { number ->
            val index = 1 + typeRow + number - 1
            val assignedId = channelAssignments[number]
            SettingItem(
                "数字キー $number",
                assignedId?.let { channelNameOf(it) } ?: AppStrings.CH_ASSIGN_DEFAULT,
                Icons.Default.Tv,
                modifier = Modifier.paneItem(rs, index, sidebarR),
                onClick = { onClick(rs[index]); onOpenChannelNumber(number) }
            )
        }

        val resetIndex = rs.lastIndex
        SettingItem(
            AppStrings.CH_ASSIGN_RESET_ALL,
            "",
            Icons.Default.RestartAlt,
            modifier = Modifier.paneItem(rs, resetIndex, sidebarR),
            onClick = { onClick(rs[resetIndex]); onResetAllChannelNumbers() }
        )
    }
}

/** 押されたキーのキーコードを確認する節。 */
@Composable
private fun KeyBindingDiagnosticPage(
    lastUnassignedKeyCode: Int?,
    firstItemR: FocusRequester,
    sidebarR: FocusRequester,
    onClick: (FocusRequester) -> Unit
) {
    val rs = rememberPaneRequesters(1, firstItemR)
    SettingsSection("") {
        // 割り当てのないキーが押されたら、その keyCode をここに出す。
        // 利用者が自分のリモコンのキーコードを自力で調べられるようにするためで、
        // 問い合わせを受けたときも「ここの表示を教えてください」で済む。
        SettingItem(
            AppStrings.KEY_BINDING_LAST_UNASSIGNED,
            lastUnassignedKeyCode?.let { describeKeyCode(it) }
                ?: AppStrings.KEY_BINDING_LAST_UNASSIGNED_NONE,
            Icons.Default.HelpOutline,
            modifier = Modifier.paneItem(rs, 0, sidebarR),
            onClick = { onClick(rs[0]) }
        )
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
