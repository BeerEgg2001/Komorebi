@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.home

import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.snapshotFlow
import com.beeregg2001.komorebi.common.UserNavigation
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.*
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.ChannelLogoUrlCache
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.UiChannelState
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.viewmodel.*
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.delay
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val TAG = "LiveContent"

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun LiveContent(
    modifier: Modifier = Modifier,
    channelViewModel: ChannelViewModel,
    epgViewModel: EpgViewModel,
    groupedChannels: Map<String, List<Channel>>,
    selectedChannel: Channel?,
    onChannelClick: (Channel?) -> Unit,
    onFocusChannelChange: (String) -> Unit,
    mirakurunIp: String, mirakurunPort: String, konomiIp: String, konomiPort: String,
    topNavFocusRequester: FocusRequester, contentFirstItemRequester: FocusRequester,
    onPlayerStateChanged: (Boolean) -> Unit, lastFocusedChannelId: () -> String? = { null },
    isReturningFromPlayer: Boolean = false, onReturnFocusConsumed: () -> Unit = {},
    reserveViewModel: ReserveViewModel,
    timeFormat: String = "24H",
    isPiPMode: Boolean = false,
    aiFocusReturnTick: Int = 0,
    onAiReturnConsumed: () -> Unit = {},
    settingsViewModel: SettingsViewModel = hiltViewModel()
) {
    val liveRows by channelViewModel.liveRows.collectAsState()
    val listState = rememberLazyListState()

    val rowStates = remember { mutableMapOf<String, LazyListState>() }

    val targetChannelFocusRequester = remember { FocusRequester() }
    val isPlayerActive = selectedChannel != null
    val colors = KomorebiTheme.colors

    var pendingChannel by remember { mutableStateOf<UiChannelState?>(null) }
    var focusedChannel by remember { mutableStateOf<UiChannelState?>(null) }
    // フォーカスを戻す先。復帰処理の時だけ更新し、カーソル移動には追従させない
    var restoreTargetId by remember { mutableStateOf<String?>(null) }

    // ★ 追加: EDCBメイン判定（勢い表記の非表示制御用）
    val backendType by settingsViewModel.backendType.collectAsState(initial = "KONOMITV")

    LaunchedEffect(aiFocusReturnTick) {
        if (aiFocusReturnTick > 0) {
            delay(150)
            val targetId = lastFocusedChannelId()
            restoreTargetId = targetId
            if (targetId != null && liveRows.isNotEmpty()) {
                var rowIndex = -1
                var colIndex = -1
                var genreId = ""

                for (i in liveRows.indices) {
                    val idx = liveRows[i].channels.indexOfFirst { it.channel.id == targetId }
                    if (idx != -1) {
                        rowIndex = i
                        colIndex = idx
                        genreId = liveRows[i].genreId
                        break
                    }
                }

                if (rowIndex != -1 && colIndex != -1) {
                    listState.scrollToItem(maxOf(0, rowIndex))
                    val rState = rowStates.getOrPut(genreId) { LazyListState() }
                    rState.scrollToItem(maxOf(0, colIndex - 1))
                    val since = UserNavigation.generation
                    delay(200)
                    targetChannelFocusRequester.safeRequestFocusWithRetry("LiveChannelAiReturn") { UserNavigation.unchangedSince(since) }
                } else {
                    contentFirstItemRequester.safeRequestFocusWithRetry("LiveFirstItemAiReturn")
                }
            } else {
                contentFirstItemRequester.safeRequestFocusWithRetry("LiveFirstItemAiReturn")
            }
            onAiReturnConsumed()
        }
    }

    // コンポーズ中に読むと、カーソル移動のたびに画面全体が作り直される
    LaunchedEffect(Unit) {
        snapshotFlow { pendingChannel }.collectLatest {
            if (it != null) {
                delay(300)
                focusedChannel = it
            }
        }
    }

    LaunchedEffect(liveRows) {
        if (liveRows.isNotEmpty()) {
            val currentId = pendingChannel?.channel?.id ?: focusedChannel?.channel?.id

            if (currentId == null) {
                val firstChannel = liveRows.firstOrNull()?.channels?.firstOrNull()
                if (firstChannel != null) {
                    pendingChannel = firstChannel
                }
            } else {
                val updatedChannel = liveRows
                    .flatMap { it.channels }
                    .find { it.channel.id == currentId }

                if (updatedChannel != null) {
                    pendingChannel = updatedChannel
                    focusedChannel = updatedChannel
                }
            }
        }
    }

    LaunchedEffect(isPlayerActive) { onPlayerStateChanged(isPlayerActive) }

    LaunchedEffect(isReturningFromPlayer, liveRows.isNotEmpty()) {
        if (isReturningFromPlayer && liveRows.isNotEmpty()) {
            val targetId = lastFocusedChannelId()
            restoreTargetId = targetId
            if (targetId != null) {
                var rowIndex = -1
                var colIndex = -1
                var genreId = ""

                for (i in liveRows.indices) {
                    val idx = liveRows[i].channels.indexOfFirst { it.channel.id == targetId }
                    if (idx != -1) {
                        rowIndex = i
                        colIndex = idx
                        genreId = liveRows[i].genreId
                        break
                    }
                }

                if (rowIndex != -1 && colIndex != -1) {
                    listState.scrollToItem(maxOf(0, rowIndex))
                    val rState = rowStates.getOrPut(genreId) { LazyListState() }
                    rState.scrollToItem(maxOf(0, colIndex - 1))
                    val since = UserNavigation.generation
                    delay(200)
                    targetChannelFocusRequester.safeRequestFocusWithRetry("LiveChannelTarget") { UserNavigation.unchangedSince(since) }
                    onReturnFocusConsumed()
                } else {
                    val since = UserNavigation.generation
                    delay(200)
                    topNavFocusRequester.safeRequestFocusWithRetry("LiveNavFallback") { UserNavigation.unchangedSince(since) }
                    onReturnFocusConsumed()
                }
            } else {
                val since = UserNavigation.generation
                delay(200)
                topNavFocusRequester.safeRequestFocusWithRetry("LiveNavFallback") { UserNavigation.unchangedSince(since) }
                onReturnFocusConsumed()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (liveRows.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.textPrimary.copy(alpha = 0.5f))
            }
        } else {
            // ★ 修正: フルスクリーン再生中に上下左右をCancelする指定を削除した。
            // 背面ツリーへのフォーカス侵入はMainRootBackground側で遮断済みであり、
            // 万一フォーカスがここへ残ってしまった場合、この指定があると
            // 十字キーが完全に無反応(脱出不能)になり操作不能に見えてしまうため。
            Column(
                modifier = modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.55f)
                        .padding(start = 48.dp, end = 48.dp, top = 24.dp, bottom = 24.dp)
                ) {
                    LiveHeroArea(
                        channel = { focusedChannel },
                        channelViewModel = channelViewModel,
                        backendType = backendType, // ★ バックエンドタイプを渡す
                        timeFormat = timeFormat
                    )
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.45f)
                        .focusGroup(),
                    contentPadding = PaddingValues(bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    itemsIndexed(liveRows, key = { _, row -> row.genreId }) { rowIndex, row ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer(clip = false)
                        ) {
                            Text(
                                text = row.genreLabel,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = colors.textPrimary.copy(alpha = 0.8f),
                                modifier = Modifier.padding(start = 48.dp, bottom = 8.dp)
                            )

                            LazyRow(
                                state = rowStates.getOrPut(row.genreId) { LazyListState() },
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                contentPadding = PaddingValues(horizontal = 48.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup()
                                    .graphicsLayer(clip = false)
                            ) {
                                itemsIndexed(
                                    row.channels,
                                    key = { _, item -> item.channel.id }) { index, uiState ->
                                    val isTarget = uiState.channel.id == restoreTargetId
                                    val isLastItem = index == row.channels.lastIndex

                                    CompactChannelCard(
                                        uiState = uiState,
                                        channelViewModel = channelViewModel,
                                        onClick = { onChannelClick(uiState.channel) },
                                        modifier = Modifier
                                            .then(
                                                if (rowIndex == 0 && index == 0) Modifier.focusRequester(
                                                    contentFirstItemRequester
                                                ) else Modifier
                                            )
                                            .then(
                                                if (isTarget) Modifier.focusRequester(
                                                    targetChannelFocusRequester
                                                ) else Modifier
                                            )
                                            .focusProperties {
                                                if (row.genreId == liveRows.firstOrNull()?.genreId) {
                                                    up = topNavFocusRequester
                                                }
                                                if (index == 0) left = FocusRequester.Cancel
                                                if (isLastItem) right = FocusRequester.Cancel
                                            }
                                            .onFocusChanged {
                                                if (it.isFocused) {
                                                    pendingChannel = uiState
                                                    onFocusChannelChange(uiState.channel.id)
                                                }
                                            }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ★ 削除: ここに2つ目のLivePlayerScreenを生成していたが、ライブ再生は
        // MainRootScreenの前面レイヤー(zIndex=1)が唯一の担当であり、完全な重複だった。
        //
        // 以前は「プレイヤー表示中はホーム画面自体をComposeツリーから破棄する」実装だったため
        // この分岐は事実上到達不能な死にコードだったが、スクロール位置とフォーカスを保持するため
        // ホーム画面を破棄しない実装へ変更したことで生成されるようになり、
        // ・前面プレイヤーと同じLivePlayerViewModel(Activityスコープ)を二重に操作する
        // ・背面に隠れた2つ目のプレイヤーUIがフォーカスを奪い合う
        //   (十字キーは見えない背面リストの中で動くため無反応に見え、
        //    決定キーはそのリストのonChannelSelect→onChannelClickでメイン画面の選局が起きる)
        // という不具合を起こしていた。
    }
}

/** 選択中のチャンネルをこの中でだけ読み、作り直しを上部の表示に閉じ込める */
@RequiresApi(Build.VERSION_CODES.O)
@Composable
private fun LiveHeroArea(
    channel: () -> UiChannelState?,
    channelViewModel: ChannelViewModel,
    backendType: String,
    timeFormat: String
) {
    val uiState = channel() ?: return
    HeroDashboard(uiState, channelViewModel, backendType, timeFormat)
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun HeroDashboard(
    uiState: UiChannelState,
    channelViewModel: ChannelViewModel,
    backendType: String,
    timeFormat: String = "24H"
) {
    val colors = KomorebiTheme.colors
    val present = uiState.channel.programPresent
    val following = uiState.channel.programFollowing
    val isHot = (uiState.jikkyoForce ?: 0) > 500

    // ★ 修正: EDCB等で取得を成功させるため displayChannelId を使用する
    // ★ 最適化: 共有キャッシュから同期的に初期値を取得(チラつき・再解決の防止)
    var logoUrl by remember(uiState.channel.id) {
        mutableStateOf(ChannelLogoUrlCache.peek(uiState.channel.displayChannelId) ?: "")
    }
    LaunchedEffect(uiState.channel.id) {
        if (logoUrl.isEmpty()) {
            logoUrl = channelViewModel.getChannelLogoUrl(uiState.channel.displayChannelId)
        }
    }

    val formatTime = { timeStr: String? ->
        if (timeStr.isNullOrEmpty()) ""
        else try {
            val pattern = if (timeFormat == "12H") "a h:mm" else "HH:mm"
            OffsetDateTime.parse(timeStr)
                .format(DateTimeFormatter.ofPattern(pattern, java.util.Locale.JAPANESE))
        } catch (e: Exception) {
            ""
        }
    }

    AnimatedContent(
        targetState = uiState,
        transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(300)) },
        label = "HeroTransition",
        modifier = Modifier.fillMaxSize()
    ) { state ->
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxWidth(0.35f)
                    .aspectRatio(16f / 9f)
                    .alpha(0.12f)
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(clip = false)
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.65f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(64.dp, 36.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.textPrimary.copy(alpha = 0.1f)),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = logoUrl,
                                contentDescription = "Channel Logo",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Text(
                            text = state.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.textSecondary
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = state.programTitle,
                        style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.basicMarquee(
                            iterations = Int.MAX_VALUE,
                            initialDelayMillis = 1500,
                            spacing = MarqueeSpacing(48.dp)
                        )
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    if (state.hasProgram && present != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.height(24.dp)
                        ) {
                            Text(
                                text = formatTime(present.startTime),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = colors.textPrimary
                            )
                            Spacer(modifier = Modifier.width(12.dp))

                            Box(
                                modifier = Modifier
                                    .width(180.dp)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(colors.textSecondary.copy(0.2f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(state.progress)
                                        .fillMaxHeight()
                                        .background(colors.accent)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))

                            Text(
                                text = formatTime(present.endTime),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = colors.textPrimary
                            )

                            Spacer(modifier = Modifier.width(28.dp))


                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Whatshot,
                                    contentDescription = "Hot",
                                    tint = if (isHot) Color(0xFFE53935) else colors.textSecondary.copy(
                                        alpha = 0.7f
                                    ),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "勢い: ${state.jikkyoForce ?: 0}コメ/分",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (isHot) Color(0xFFE53935) else colors.textSecondary
                                )

                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = present.description.ifEmpty { "番組詳細がありません" },
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.textSecondary,
                            maxLines = 3,
                            minLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 24.sp,
                            modifier = Modifier.height(72.dp)
                        )
                    } else {
                        Spacer(modifier = Modifier.height(108.dp))
                    }
                }

                Spacer(modifier = Modifier.width(32.dp))

                Column(
                    modifier = Modifier
                        .weight(0.35f)
                        .fillMaxHeight()
                        .padding(bottom = 8.dp),
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Box(modifier = Modifier.height(84.dp)) {
                        if (following != null) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.Bottom
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(colors.accent.copy(alpha = 0.2f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "NEXT",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 1.sp
                                            ),
                                            color = colors.accent
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${formatTime(following.startTime)} - ${
                                            formatTime(
                                                following.endTime
                                            )
                                        }",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = colors.textPrimary
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = following.title,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colors.textPrimary,
                                    maxLines = 2,
                                    minLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CompactChannelCard(
    uiState: UiChannelState,
    channelViewModel: ChannelViewModel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KomorebiTheme.colors
    var isFocused by remember { mutableStateOf(false) }

    val animatedScale by animateFloatAsState(
        targetValue = if (isFocused) 1.08f else 1.0f,
        animationSpec = tween(durationMillis = 150),
        label = "cardScale"
    )

    // ★ 修正: EDCB等で取得を成功させるため displayChannelId を使用する
    // ★ 最適化: 共有キャッシュから同期的に初期値を取得(チラつき・再解決の防止)
    var logoUrl by remember(uiState.channel.id) {
        mutableStateOf(ChannelLogoUrlCache.peek(uiState.channel.displayChannelId) ?: "")
    }
    LaunchedEffect(uiState.channel.id) {
        if (logoUrl.isEmpty()) {
            logoUrl = channelViewModel.getChannelLogoUrl(uiState.channel.displayChannelId)
        }
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .width(140.dp)
            .height(76.dp)
            // ★ 修正: graphicsLayerでのscaleはレイアウト座標(bringIntoViewの対象矩形)にも
            // 反映されてしまい、Android TVの既定のPivotBringIntoViewSpecがこの拡大中の矩形を
            // 追いかけて親LazyColumnを毎フレーム再スクロールするため、フォーカス移動のたびに
            // 上下へ微妙にバウンドする不具合があった。描画時のみのスケールに変更し、見た目の
            // 拡大演出はそのままにレイアウト座標(=カードサイズ76dp固定)を変えないようにする。
            .drawWithContent { scale(animatedScale) { this@drawWithContent.drawContent() } }
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface.copy(alpha = if (isFocused) 1f else 0.6f),
            focusedContainerColor = colors.surface,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.textPrimary.copy(alpha = 0.1f))),
            focusedBorder = Border(BorderStroke(2.5.dp, colors.accent))
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 4.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp, 29.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.textPrimary.copy(alpha = 0.05f)),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = logoUrl,
                        contentDescription = uiState.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = uiState.name,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (isFocused) colors.textPrimary else colors.textPrimary.copy(alpha = 0.8f)
                )
            }

            if (uiState.hasProgram) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .align(Alignment.BottomCenter)
                        .background(colors.textPrimary.copy(alpha = 0.1f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(uiState.progress)
                            .fillMaxHeight()
                            .background(if (isFocused) colors.accent else colors.accent.copy(alpha = 0.6f))
                    )
                }
            }
        }
    }
}
