@file:OptIn(ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video.components

import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import android.annotation.SuppressLint
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.*
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import androidx.tv.material3.*
import com.beeregg2001.komorebi.common.requestFocusWhenReady
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.video.FocusTicket
import com.beeregg2001.komorebi.ui.video.FocusTicketManager
import com.beeregg2001.komorebi.util.TitleNormalizer
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp

@SuppressLint("RememberInComposition")
@RequiresApi(Build.VERSION_CODES.O)
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun RecordListContent(
    pagedRecordings: LazyPagingItems<RecordedProgram>,
    konomiIp: String,
    konomiPort: String,
    settingViewModel: SettingsViewModel = hiltViewModel(),
    isSearchBarVisible: Boolean,
    isKeyboardActive: Boolean,
    firstItemFocusRequester: FocusRequester,
    contentContainerFocusRequester: FocusRequester,
    searchInputFocusRequester: FocusRequester,
    backButtonFocusRequester: FocusRequester,
    onProgramClick: (RecordedProgram, Double?) -> Unit,
    onSeriesSearch: (RecordedProgram) -> Unit,
    isDetailVisible: Boolean,
    onDetailStateChange: (Boolean) -> Unit,
    // ★ 追加: サブメニューの開閉状態は呼び出し元（RecordListScreen）へホイストした。
    // プレイヤー表示中も本画面が破棄されないため、遷移時に外から閉じられる必要がある。
    isSideMenuOpen: Boolean,
    onSideMenuStateChange: (Boolean) -> Unit,
    onBackPress: () -> Unit,
    ticketManager: FocusTicketManager,
    listState: LazyListState = rememberLazyListState(),
    fetchedProgramDetail: RecordedProgram? = null,
    onFetchDetail: (Int) -> Unit = {},
    onClearDetail: () -> Unit = {},
    onFirstItemBound: (Boolean) -> Unit = {},
    onFocusedItemChanged: (RecordedProgram?) -> Unit = {},
    onOpenNavPane: () -> Unit = {},
    onTopBarDownRequesterChanged: (FocusRequester) -> Unit = {},
    timeFormat: String = "24H",
    // ★ 追加: 自動予約用のキーワードリストと、予約ボタン押下時のコールバック
    autoReserveKeywords: List<String> = emptyList(),
    onAutoReserveClick: (RecordedProgram) -> Unit = {}
) {
    val colors = KomorebiTheme.colors
    val scope = rememberCoroutineScope()

    var focusedProgram by remember { mutableStateOf<RecordedProgram?>(null) }
    var detailProgram by remember { mutableStateOf<RecordedProgram?>(null) }
    val backendType by settingViewModel.backendType.collectAsState()

    // サブメニューが閉じられたら、詳細パネル用に保持していた番組も破棄する
    LaunchedEffect(isSideMenuOpen) {
        if (!isSideMenuOpen) detailProgram = null
    }

    val itemFocusRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    val menuFirstItemRequester = remember { FocusRequester() }
    val detailButtonFocusRequester = remember { FocusRequester() }
    val detailPanelFocusRequester = remember { FocusRequester() }
    val menuAnchorRequester = remember { FocusRequester() }

    // サブメニューを閉じてから実フォーカスがリストへ戻るまでの数フレーム、
    // 疑似ハイライト(isPersistentFocused)を消さずに保つためのフラグ。
    // これが無いと「メニューが閉じた瞬間に無灯 → 実フォーカスが当たって再点灯」となり
    // 項目が一瞬点滅して見える。
    var isRestoringListFocus by remember { mutableStateOf(false) }

    val isAnyMenuOpen = isSideMenuOpen || isDetailVisible
    val menuTransitionState =
        remember { MutableTransitionState(false) }.apply { targetState = isAnyMenuOpen }

    LaunchedEffect(listState, pagedRecordings.itemCount) {
        snapshotFlow { listState.firstVisibleItemIndex }.collectLatest {
            // 通知すると親画面全体が作り直されるため、スクロールが落ち着くまで待つ
            delay(250)
            val firstVisibleId = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key as? Int
            val requester = if (firstVisibleId != null) {
                itemFocusRequesters[firstVisibleId] ?: firstItemFocusRequester
            } else {
                firstItemFocusRequester
            }
            onTopBarDownRequesterChanged(requester)
        }
    }

    LaunchedEffect(ticketManager.currentTicket, ticketManager.issueTime) {
        if (ticketManager.currentTicket == FocusTicket.TARGET_ID) {
            val targetId = ticketManager.targetProgramId
            val index = (0 until pagedRecordings.itemCount).firstOrNull {
                pagedRecordings.peek(it)?.id == targetId
            }
            if (index != null) {
                listState.scrollToItem(maxOf(0, index - 1))
            }
        } else if (ticketManager.currentTicket == FocusTicket.LIST_TOP && !ticketManager.isStale) {
            listState.scrollToItem(0)
        }
    }

    LaunchedEffect(pagedRecordings.itemCount) {
        if (pagedRecordings.itemCount == 0) focusedProgram = null
    }

    LaunchedEffect(isSideMenuOpen, menuTransitionState.isIdle) {
        if (isSideMenuOpen && !isDetailVisible && menuTransitionState.isIdle) {
            menuFirstItemRequester.safeRequestFocus("SideMenuOpened")
        }
    }

    LaunchedEffect(isDetailVisible) {
        if (isDetailVisible) {
            detailPanelFocusRequester.requestFocusWhenReady("DetailPanelOpened")
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 16.dp, bottom = 32.dp, end = 28.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(contentContainerFocusRequester)
                .focusGroup()
                .focusProperties { canFocus = !isAnyMenuOpen }
                .onKeyEvent { if (!menuTransitionState.isIdle) true else false }
                .simpleVerticalScrollbar(state = listState, color = colors.textPrimary)
        ) {
            items(
                count = pagedRecordings.itemCount,
                key = pagedRecordings.itemKey { it.id },
                contentType = pagedRecordings.itemContentType { "program_list" }
            ) { index ->
                val program = pagedRecordings[index]

                if (program != null) {
                    val specificRequester =
                        itemFocusRequesters.getOrPut(program.id) { FocusRequester() }

                    LaunchedEffect(ticketManager.currentTicket, ticketManager.issueTime) {
                        val ticket = ticketManager.currentTicket
                        if (ticket == FocusTicket.TARGET_ID && program.id == ticketManager.targetProgramId) {
                            // プレイヤーから戻った際の復帰。LazyColumn のスクロールと項目の描画を
                            // 待つ必要があるが、固定間隔(100ms×5回)ではなくフレーム単位で試す。
                            specificRequester.requestFocusWhenReady("Ticket_TARGET_ID")
                            ticketManager.consume(FocusTicket.TARGET_ID)
                        }
                    }

                    RecordListItem(
                        program = program, konomiIp = konomiIp, konomiPort = konomiPort,
                        backendType = backendType,
                        onClick = { onProgramClick(program, null) },
                        isPersistentFocused = (isSideMenuOpen || isDetailVisible || isRestoringListFocus) &&
                                (if (isDetailVisible) detailProgram?.id == program.id else focusedProgram?.id == program.id),
                        modifier = Modifier
                            .focusRequester(specificRequester)
                            .then(if (index == 0) Modifier.focusRequester(firstItemFocusRequester) else Modifier)
                            .focusProperties {
                                left = FocusRequester.Cancel; right = FocusRequester.Cancel
                            }
                            .onFocusChanged {
                                if (it.isFocused) {
                                    if (!isSideMenuOpen && !isDetailVisible) {
                                        focusedProgram = program
                                        onFocusedItemChanged(program)
                                    }
                                }
                            }
                            .onKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown) {
                                    if (event.key == Key.DirectionRight) {
                                        if (!listState.isScrollInProgress) onSideMenuStateChange(true)
                                        return@onKeyEvent true
                                    } else if (event.key == Key.DirectionLeft) {
                                        if (!listState.isScrollInProgress) onOpenNavPane()
                                        return@onKeyEvent true
                                    }
                                    if (event.key == Key.Back || event.key == Key.Escape) {
                                        onBackPress(); return@onKeyEvent true
                                    }
                                }
                                false
                            },
                        timeFormat = timeFormat
                    )
                } else {
                    // ★ 追加: まだ読み込まれていない場所用のプレースホルダー（空箱）
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(88.dp) // ※リストアイテムのおおよその高さに合わせて調整してください
                            .background(
                                colors.textPrimary.copy(alpha = 0.05f),
                                RoundedCornerShape(8.dp)
                            )
                    )
                }
            }
        }

        val overlayWidth by animateDpAsState(
            targetValue = when {
                isDetailVisible -> 350.dp; isSideMenuOpen -> 230.dp; else -> 0.dp
            },
            animationSpec = tween(250), label = "OverlayWidth"
        )

        AnimatedVisibility(
            visibleState = menuTransitionState,
            enter = slideInHorizontally(animationSpec = tween(250)) { it },
            exit = slideOutHorizontally(animationSpec = tween(250)) { it } + fadeOut(
                animationSpec = tween(
                    150
                )
            ),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .zIndex(50f)
        ) {
            Surface(
                modifier = Modifier
                    .width(overlayWidth)
                    .fillMaxHeight()
                    .focusRequester(menuAnchorRequester)
                    .focusable()
                    .focusGroup()
                    .focusProperties { left = FocusRequester.Cancel }
                    .onKeyEvent { event ->
                        if (!menuTransitionState.isIdle) return@onKeyEvent true

                        if (event.type == KeyEventType.KeyDown) {
                            val isLeftKey = event.key == Key.DirectionLeft
                            val isBackAction = event.key == Key.Back || event.key == Key.Escape

                            if (isLeftKey || isBackAction) {
                                if (isDetailVisible) {
                                    menuAnchorRequester.safeRequestFocus()
                                    onDetailStateChange(false)
                                    onClearDetail()
                                    scope.launch { detailButtonFocusRequester.requestFocusWhenReady("DetailPanelClosed") }
                                } else {
                                    onSideMenuStateChange(false)
                                    val id = focusedProgram?.id
                                    val itemRequester = id?.let { itemFocusRequesters[it] }
                                    if (itemRequester != null) {
                                        // サブメニューを開いている間リストはスクロールしないため、
                                        // 元の項目は画面内に残っている。TARGET_ID チケットで戻すと
                                        // LaunchedEffect が scrollToItem(index - 1) を実行して
                                        // リストが不要に動く(バウンドの原因)ので、ここでは配置済みの
                                        // FocusRequester へ直接フォーカスを戻す。
                                        isRestoringListFocus = true
                                        scope.launch {
                                            val restored =
                                                itemRequester.requestFocusWhenReady("SideMenuClosed")
                                            // 項目が破棄されていた場合だけ、従来のスクロール付き
                                            // 復帰へ退避する
                                            if (!restored) {
                                                ticketManager.issue(FocusTicket.TARGET_ID, id)
                                            }
                                            isRestoringListFocus = false
                                        }
                                    } else if (id != null) {
                                        ticketManager.issue(FocusTicket.TARGET_ID, id)
                                    } else {
                                        ticketManager.issue(FocusTicket.LIST_TOP)
                                    }
                                }
                                return@onKeyEvent true
                            }
                        }
                        false
                    },
                colors = SurfaceDefaults.colors(containerColor = colors.surface.copy(alpha = 0.98f)),
                shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp),
                border = Border(BorderStroke(1.dp, colors.textPrimary.copy(alpha = 0.1f)))
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowLeft,
                        contentDescription = null,
                        tint = colors.textPrimary.copy(alpha = 0.4f),
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 4.dp)
                            .size(24.dp)
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 28.dp)
                    ) {
                        if (isDetailVisible) {
                            RecordDetailPanel(
                                program = fetchedProgramDetail ?: detailProgram,
                                konomiIp = konomiIp,
                                konomiPort = konomiPort,
                                focusRequester = detailPanelFocusRequester,
                                onClose = {
                                    menuAnchorRequester.safeRequestFocus(); onDetailStateChange(
                                    false
                                ); onClearDetail()
                                    scope.launch { detailButtonFocusRequester.requestFocusWhenReady("DetailPanelClosed") }
                                },
                                modifier = Modifier.fillMaxSize(),
                                timeFormat = timeFormat
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                // ★ 自動予約済みかの判定ロジック
                                val displayTitle = focusedProgram?.title?.let {
                                    TitleNormalizer.extractDisplayTitle(it)
                                } ?: ""
                                val isAlreadyAutoReserved = autoReserveKeywords.any { kw ->
                                    kw.isNotBlank() && displayTitle.contains(kw, ignoreCase = true)
                                }

                                SideMenuItem(
                                    icon = Icons.Default.PlayArrow,
                                    label = "再生する",
                                    isExpanded = true,
                                    modifier = Modifier
                                        .focusRequester(menuFirstItemRequester)
                                        .focusProperties {
                                            up = FocusRequester.Cancel; right =
                                            FocusRequester.Cancel
                                        },
                                    onClick = { focusedProgram?.let { onProgramClick(it, null) } })
                                Spacer(Modifier.height(12.dp))
                                SideMenuItem(
                                    icon = Icons.Default.Replay,
                                    label = "最初から再生",
                                    isExpanded = true,
                                    modifier = Modifier.focusProperties {
                                        right = FocusRequester.Cancel
                                    },
                                    onClick = { focusedProgram?.let { onProgramClick(it, 0.0) } })
                                Spacer(Modifier.height(12.dp))
                                SideMenuItem(
                                    icon = Icons.Default.Info,
                                    label = "番組詳細",
                                    isExpanded = true,
                                    modifier = Modifier
                                        .focusRequester(detailButtonFocusRequester)
                                        .focusProperties { right = FocusRequester.Cancel },
                                    onClick = {
                                        detailProgram = focusedProgram
                                        focusedProgram?.id?.let { onFetchDetail(it) }
                                        // ここでフォーカスを要求してはいけない。パネルを表示するのは
                                        // この下の onDetailStateChange(true) であり、この時点では対象が
                                        // まだ配置されていないため requestFocus は必ず false を返す
                                        // (logcat に "Focus target is not ready" が出ていた原因)。
                                        // 実際のフォーカスは LaunchedEffect(isDetailVisible) が
                                        // requestFocusWhenReady で当てている。
                                        onDetailStateChange(true)
                                    })
                                Spacer(Modifier.height(12.dp))
                                SideMenuItem(
                                    icon = Icons.Default.LibraryBooks,
                                    label = "シリーズ検索",
                                    isExpanded = true,
                                    modifier = Modifier.focusProperties {
                                        right = FocusRequester.Cancel
                                    },
                                    onClick = {
                                        focusedProgram?.let {
                                            onSeriesSearch(it)
                                            onSideMenuStateChange(false)
                                        }
                                    })
                                Spacer(Modifier.height(12.dp))
                                // ★ 新規追加: 自動予約ボタン
                                SideMenuItem(
                                    icon = if (isAlreadyAutoReserved) Icons.Default.Check else Icons.Default.Schedule,
                                    label = if (isAlreadyAutoReserved) "自動予約済み" else "この番組を自動予約",
                                    isExpanded = true,
                                    modifier = Modifier.focusProperties {
                                        right = FocusRequester.Cancel
                                    },
                                    enabled = !isAlreadyAutoReserved,
                                    onClick = {
                                        focusedProgram?.let {
                                            if (!isAlreadyAutoReserved && displayTitle.isNotBlank()) {
                                                onSideMenuStateChange(false)
                                                onAutoReserveClick(it)
                                            }
                                        }
                                    })
                                Spacer(Modifier.height(12.dp))
                                SideMenuItem(
                                    icon = Icons.Default.Delete,
                                    label = "削除する",
                                    isExpanded = true,
                                    modifier = Modifier.focusProperties {
                                        down = FocusRequester.Cancel; right = FocusRequester.Cancel
                                    },
                                    enabled = false,
                                    onClick = { })
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SideMenuItem(
    icon: ImageVector,
    label: String,
    isExpanded: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val colors = KomorebiTheme.colors
    Surface(
        onClick = onClick, enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .alpha(if (enabled) 1f else 0.5f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = colors.textPrimary,
            contentColor = colors.accent, // ★ 非アクティブ（予約済み）のときも少し目立たせるため
            focusedContentColor = if (colors.isDark) Color.Black else Color.White
        ),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(4.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(24.dp),
                // ★ 予約済みの場合は色を変える
                tint = if (enabled) LocalContentColor.current else colors.accent
            )
            if (isExpanded) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontSize = 13.sp,
                    maxLines = 1,
                    // ★ 予約済みの場合は色を変える
                    color = if (enabled) LocalContentColor.current else colors.accent
                )
            }
        }
    }
}

private fun Modifier.simpleVerticalScrollbar(
    state: LazyListState,
    color: Color,
    width: Dp = 4.dp,
    paddingEnd: Dp = 4.dp
): Modifier = drawWithContent {
    drawContent()
    val totalItems = state.layoutInfo.totalItemsCount
    val visibleItems = state.layoutInfo.visibleItemsInfo.size
    if (totalItems == 0 || visibleItems == 0 || visibleItems >= totalItems) return@drawWithContent

    val firstVisible = state.layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: 0
    val thumbHeightRatio = (visibleItems.toFloat() / totalItems.toFloat()).coerceIn(0.05f, 0.8f)
    val thumbHeight = size.height * thumbHeightRatio
    val thumbOffsetRatio =
        (firstVisible.toFloat() / (totalItems - visibleItems).coerceAtLeast(1).toFloat()).coerceIn(
            0f,
            1f
        )
    val thumbY = (size.height - thumbHeight) * thumbOffsetRatio

    drawRoundRect(
        color = color.copy(alpha = 0.5f),
        topLeft = Offset(size.width - width.toPx() - paddingEnd.toPx(), thumbY),
        size = Size(width.toPx(), thumbHeight),
        cornerRadius = CornerRadius(width.toPx() / 2f, width.toPx() / 2f)
    )
}
