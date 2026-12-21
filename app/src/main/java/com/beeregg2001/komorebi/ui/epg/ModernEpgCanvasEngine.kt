@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.epg

import android.os.Build
import android.util.Log
import android.view.KeyEvent as NativeKeyEvent
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.*
import coil.compose.rememberAsyncImagePainter
import com.beeregg2001.komorebi.common.LiveChannelCategories
import com.beeregg2001.komorebi.data.model.EpgProgram
import com.beeregg2001.komorebi.data.model.ReserveItem
import com.beeregg2001.komorebi.ui.epg.engine.*
import com.beeregg2001.komorebi.viewmodel.EpgUiState
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import java.time.Duration
import java.time.OffsetDateTime
import kotlinx.coroutines.delay

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun ModernEpgCanvasEngine_Smooth(
    uiState: EpgUiState,
    logoUrls: List<String>,
    topTabFocusRequester: FocusRequester,
    headerFocusRequester: FocusRequester,
    jumpButtonFocusRequester: FocusRequester,
    gridFocusRequester: FocusRequester,
    onProgramSelected: (EpgProgram) -> Unit,
    onEpgJumpMenuStateChanged: (Boolean) -> Unit,
    currentType: String,
    onTypeChanged: (String) -> Unit,
    restoreChannelId: String? = null,
    restoreProgramStartTime: String? = null,
    availableTypes: List<String> = emptyList(),
    reserves: List<ReserveItem> = emptyList(),
    onUpdateTargetTime: (OffsetDateTime) -> Unit,
    onRequestJumpToNow: () -> Unit,
    searchButtonFocusRequester: FocusRequester,
    onSearchClick: () -> Unit,
    timeFormat: String,
    settingsViewModel: SettingsViewModel = hiltViewModel()
) {
    val density = LocalDensity.current
    val colors = KomorebiTheme.colors

    val hideSubChannels by settingsViewModel.hideSubChannels.collectAsState(initial = false)
    val epgColumnCountStr by settingsViewModel.epgColumnCount.collectAsState()
    val epgFontSizeScaleStr by settingsViewModel.epgFontSizeScale.collectAsState()
    val epgVisibleHoursStr by settingsViewModel.epgVisibleHours.collectAsState(initial = "6")

    val columnCount = remember(epgColumnCountStr) { epgColumnCountStr.toIntOrNull() ?: 7 }
    val fontSizeScale =
        remember(epgFontSizeScaleStr) { epgFontSizeScaleStr.toFloatOrNull() ?: 1.0f }
    val visibleHours = remember(epgVisibleHoursStr) { epgVisibleHoursStr.toIntOrNull() ?: 6 }

    val filteredLogoUrls = remember(uiState, hideSubChannels, logoUrls) {
        if (uiState is EpgUiState.Success) {
            val allChannels = uiState.data
            if (allChannels.size == logoUrls.size) {
                allChannels.mapIndexedNotNull { index, wrapper ->
                    if (hideSubChannels && wrapper.channel.is_subchannel) null else logoUrls[index]
                }
            } else {
                logoUrls
            }
        } else {
            emptyList()
        }
    }

    val filteredLogoPainters = filteredLogoUrls.map { url ->
        rememberAsyncImagePainter(model = url)
    }

    val clockPainter = rememberVectorPainter(Icons.Default.Schedule)
    val reserveMap = remember(reserves) { reserves.associateBy { it.program.id } }

    val visibleTabs = remember(availableTypes) {
        LiveChannelCategories.orderedTypes.filter { type ->
            if (availableTypes.isEmpty()) type != "CATV" else type in availableTypes
        }.map { type -> (if (type == "GR") "地デジ" else type) to type }
    }
    val subTabFocusRequesters =
        remember(visibleTabs.size) { List(visibleTabs.size) { FocusRequester() } }

    val epgViewModel: com.beeregg2001.komorebi.viewmodel.EpgViewModel =
        androidx.hilt.navigation.compose.hiltViewModel()

    var isHeaderVisible by remember { mutableStateOf(true) }
    var pendingHeaderFocusIndex by remember { mutableStateOf<Int?>(null) }
    var lastLoadedType by remember { mutableStateOf<String?>(null) }
    var hasRenderedFirstFrame by remember { mutableStateOf(false) }

    var isJumping by remember { mutableStateOf(false) }
    var isLongPressHandled by remember { mutableStateOf(false) }

    var lastRequestedTargetTime by remember { mutableStateOf<OffsetDateTime?>(null) }
    var isNextUpdateSeamless by remember { mutableStateOf(false) }

    BoxWithConstraints {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()

        val config = remember(
            density,
            colors,
            hideSubChannels,
            columnCount,
            fontSizeScale,
            visibleHours,
            w,
            h
        ) {
            EpgConfig(
                density,
                colors,
                w,
                h,
                columnCount,
                fontSizeScale,
                visibleHours,
                hideSubChannels
            )
        }
        val epgState = remember(config) { EpgState(config) }
        val textMeasurer = rememberTextMeasurer()
        val drawer = remember(config, textMeasurer) { EpgDrawer(config, textMeasurer) }

        LaunchedEffect(w, h) { epgState.updateScreenSize(w, h) }

        LaunchedEffect(epgViewModel.epgRestoreTrigger) {
            val triggerTime = epgViewModel.epgRestoreTrigger
            if (triggerTime > 0L) {
                val targetCh = epgViewModel.lastFocusedChannelId
                val targetTime = epgViewModel.lastFocusedTime
                val now = System.currentTimeMillis()

                if (now - triggerTime < 1000L && targetCh != null && targetTime != null) {
                    epgState.restoreFocus(targetCh, targetTime)
                    delay(150)
                    gridFocusRequester.safeRequestFocus()
                }
                epgViewModel.clearEpgFocus()
            }
        }

        androidx.compose.runtime.LaunchedEffect(
            epgState.focusedCol,
            epgState.focusedMin,
            epgState.currentFocusedProgram
        ) {
            val ch = epgState.uiChannels.getOrNull(epgState.focusedCol)
            val prog = epgState.currentFocusedProgram

            if (ch != null && prog != null && prog.title != "（番組情報なし）") {
                val time = com.beeregg2001.komorebi.ui.epg.EpgDataConverter.safeParseTime(
                    prog.start_time,
                    epgState.baseTime
                )
                epgViewModel.saveEpgFocus(ch.wrapper.channel.id, time)
            }
        }

        LaunchedEffect(epgState.hasData) {
            if (epgState.hasData && !hasRenderedFirstFrame) epgState.jumpToNow()
        }

        LaunchedEffect(isHeaderVisible, pendingHeaderFocusIndex) {
            if (isHeaderVisible && pendingHeaderFocusIndex != null) {
                val index = pendingHeaderFocusIndex!!
                delay(50)
                if (index == -2) topTabFocusRequester.safeRequestFocus("Epg_TopTab")
                else if (index in subTabFocusRequesters.indices) subTabFocusRequesters[index].safeRequestFocus(
                    "Epg_SubTab"
                )
                pendingHeaderFocusIndex = null
            }
        }

        LaunchedEffect(uiState, hideSubChannels, config) {
            if (uiState is EpgUiState.Success) {
                val isTypeChanged = lastLoadedType != null && lastLoadedType != currentType
                lastLoadedType = currentType
                if (isTypeChanged) hasRenderedFirstFrame = false

                isJumping = true
                lastRequestedTargetTime = null

                val prevChannelId = epgViewModel.lastFocusedChannelId

                epgState.updateData(
                    newData = uiState.data,
                    targetTime = uiState.targetTime,
                    currentType = currentType,
                    resetFocus = isTypeChanged
                )

                if (!isTypeChanged && prevChannelId != null) {
                    val targetTime =
                        uiState.targetTime ?: epgViewModel.lastFocusedTime ?: OffsetDateTime.now()
                    epgState.restoreFocus(prevChannelId, targetTime)
                }

                isNextUpdateSeamless = false

                delay(100)
                isJumping = false
            } else {
                // Loading/Errorでは旧backendを描画・選択させない。
                lastLoadedType = null
                hasRenderedFirstFrame = false
                epgState.clearData()
            }
        }

        val scrollSpec = if (isJumping) snap() else spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 2500f
        )

        // ★ 最適化(最重要): アニメーション値を「コンポーズ段階では読まない」。
        //
        // 従来は `val scrollX by animateFloatAsState(...)` のように委譲プロパティで
        // 値を読んでいたため、スクロール／フォーカス移動のアニメーション中は
        // 毎フレーム BoxWithConstraints 配下の巨大な Composable ツリー全体が
        // 再コンポーズされていた。1 フレームごとに
        //   - filteredLogoPainters の map と rememberAsyncImagePainter の再実行
        //   - EpgHeaderSection を含む全子要素の再評価
        //   - 全 remember キーの再比較と onKeyEvent ラムダの再生成
        // が走るため、非力な Android TV では番組表のスクロールが露骨に重くなる。
        //
        // State オブジェクトのまま保持し、`.value` の読み取りを onDrawBehind の中
        // （＝描画フェーズ）まで遅延させることで、アニメーション中の無効化を
        // 「描画のみ」に限定できる。アニメーション自体は内部のコルーチンで進むため、
        // コンポーズ段階で読まなくても正しく動作する。
        val scrollXState = animateFloatAsState(epgState.targetScrollX, scrollSpec, label = "sX")
        val scrollYState = animateFloatAsState(epgState.targetScrollY, scrollSpec, label = "sY")
        val animXState = animateFloatAsState(epgState.targetAnimX, scrollSpec, label = "aX")
        val animYState = animateFloatAsState(epgState.targetAnimY, scrollSpec, label = "aY")
        val animHState = animateFloatAsState(epgState.targetAnimH, scrollSpec, label = "aH")

        Column(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = isHeaderVisible,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                EpgHeaderSection(
                    topTabFocusRequester = topTabFocusRequester,
                    headerFocusRequester = headerFocusRequester,
                    jumpMenuFocusRequester = jumpButtonFocusRequester,
                    searchButtonFocusRequester = searchButtonFocusRequester,
                    gridFocusRequester = gridFocusRequester,
                    subTabFocusRequesters = subTabFocusRequesters,
                    availableBroadcastingTypes = visibleTabs,
                    onEpgJumpMenuStateChanged = onEpgJumpMenuStateChanged,
                    onSearchClick = onSearchClick,
                    onTypeChanged = onTypeChanged,
                    currentType = currentType
                )
            }

            var isContentFocused by remember { mutableStateOf(false) }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .focusRequester(gridFocusRequester)
                    .onFocusChanged {
                        isContentFocused = it.isFocused
                        if (it.isFocused) isHeaderVisible = false
                    }
                    .onKeyEvent { event ->
                        if (event.key == Key.Back) {
                            if (event.type == KeyEventType.KeyDown) {
                                if (event.nativeKeyEvent.isLongPress) {
                                    isJumping = true
                                    isLongPressHandled = true
                                    onRequestJumpToNow()
                                    return@onKeyEvent true
                                }
                                return@onKeyEvent true
                            }
                            if (event.type == KeyEventType.KeyUp) {
                                if (isLongPressHandled) {
                                    isLongPressHandled = false
                                    isJumping = false
                                    return@onKeyEvent true
                                } else {
                                    isJumping = false
                                    isHeaderVisible = true
                                    pendingHeaderFocusIndex =
                                        visibleTabs.indexOfFirst { it.second == currentType }
                                            .coerceAtLeast(0)
                                    return@onKeyEvent true
                                }
                            }
                        }

                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key) {
                                Key.DirectionRight -> {
                                    epgState.updatePositions(
                                        epgState.focusedCol + 1,
                                        epgState.focusedMin
                                    ); true
                                }

                                Key.DirectionLeft -> {
                                    epgState.updatePositions(
                                        epgState.focusedCol - 1,
                                        epgState.focusedMin
                                    ); true
                                }

                                Key.DirectionDown -> {
                                    val next = epgState.currentFocusedProgram?.let {
                                        Duration.between(
                                            epgState.baseTime,
                                            EpgDataConverter.safeParseTime(
                                                it.end_time,
                                                epgState.baseTime
                                            )
                                        ).toMinutes().toInt()
                                    } ?: (epgState.focusedMin + 30)

                                    if (next >= epgState.maxScrollMinutes) {
                                        val currentTarget =
                                            (uiState as? EpgUiState.Success)?.targetTime
                                                ?: OffsetDateTime.now()
                                        val nextDayStart =
                                            epgState.baseTime.plusDays(1).plusHours(1)
                                        if (lastRequestedTargetTime != nextDayStart) {
                                            lastRequestedTargetTime = nextDayStart
                                            onUpdateTargetTime(nextDayStart)
                                        }
                                        true
                                    } else {
                                        epgState.updatePositions(epgState.focusedCol, next); true
                                    }
                                }

                                Key.DirectionUp -> {
                                    val prev = epgState.currentFocusedProgram?.let {
                                        Duration.between(
                                            epgState.baseTime,
                                            EpgDataConverter.safeParseTime(
                                                it.start_time,
                                                epgState.baseTime
                                            )
                                        ).toMinutes().toInt() - 1
                                    } ?: (epgState.focusedMin - 30)

                                    if (prev < 0) {
                                        val todayStart =
                                            OffsetDateTime.now().withHour(4).withMinute(0)
                                                .withSecond(0).withNano(0).let {
                                                    if (OffsetDateTime.now().hour < 4) it.minusDays(
                                                        1
                                                    ) else it
                                                }
                                        if (!epgState.baseTime.isBefore(todayStart)) {
                                            isHeaderVisible = true
                                            pendingHeaderFocusIndex =
                                                visibleTabs.indexOfFirst { it.second == currentType }
                                                    .coerceAtLeast(0)
                                        } else {
                                            val prevDayEnd = epgState.baseTime.minusHours(1)
                                            if (lastRequestedTargetTime != prevDayEnd) {
                                                lastRequestedTargetTime = prevDayEnd
                                                onUpdateTargetTime(prevDayEnd)
                                            }
                                        }
                                        true
                                    } else {
                                        epgState.updatePositions(epgState.focusedCol, prev); true
                                    }
                                }

                                else -> false
                            }
                        } else if (event.type == KeyEventType.KeyUp) {
                            when (event.key) {
                                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                    epgState.currentFocusedProgram?.let {
                                        if (it.title != "（番組情報なし）") onProgramSelected(it)
                                    }; true
                                }

                                else -> false
                            }
                        } else false
                    }
                    .focusable()
            ) {
                if (epgState.hasData) {
                    Spacer(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithCache {
                                onDrawBehind {
                                    // ★ アニメーション値はここ（描画フェーズ）で初めて読む。
                                    //   これにより値の変化は再コンポーズではなく再描画のみを誘発する。
                                    drawer.draw(
                                        drawScope = this,
                                        state = epgState,
                                        animValues = EpgAnimValues(
                                            scrollXState.value,
                                            scrollYState.value,
                                            animXState.value,
                                            animYState.value,
                                            animHState.value
                                        ),
                                        logoPainters = filteredLogoPainters,
                                        isGridFocused = isContentFocused || epgState.hasData,
                                        reserveMap = reserveMap,
                                        clockPainter = clockPainter,
                                        timeFormat = timeFormat
                                    )
                                    // 初回フレーム到達フラグ。毎フレーム書き込むと
                                    // 描画フェーズからの state 書き込みが繰り返されるためガードする。
                                    if (!hasRenderedFirstFrame) hasRenderedFirstFrame = true
                                }
                            })
                }

                if (uiState is EpgUiState.Success && uiState.data.isEmpty()) {
                    Box(
                        Modifier.fillMaxSize().background(colors.background),
                        contentAlignment = Alignment.Center
                    ) { Text("番組表がありません", color = colors.textPrimary) }
                } else if (uiState is EpgUiState.Error) {
                    Box(Modifier.fillMaxSize().background(colors.background), contentAlignment = Alignment.Center) {
                        Text(
                            "番組表を取得できません",
                            color = colors.textPrimary
                        )
                    }
                } else if (uiState is EpgUiState.Loading || epgState.isCalculating ||
                    (uiState is EpgUiState.Success && !hasRenderedFirstFrame && !isJumping)) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            // backend切替時に旧Canvasの描画内容が透過して見えないようにする。
                            .background(if (uiState is EpgUiState.Loading) colors.background
                                else colors.background.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center
                    ) { CircularProgressIndicator(color = colors.textPrimary) }
                }
            }
        }
    }
}

@Composable
fun EpgHeaderSection(
    topTabFocusRequester: FocusRequester,
    headerFocusRequester: FocusRequester,
    jumpMenuFocusRequester: FocusRequester,
    searchButtonFocusRequester: FocusRequester,
    gridFocusRequester: FocusRequester,
    subTabFocusRequesters: List<FocusRequester>,
    availableBroadcastingTypes: List<Pair<String, String>>,
    onEpgJumpMenuStateChanged: (Boolean) -> Unit,
    onSearchClick: () -> Unit,
    onTypeChanged: (String) -> Unit,
    currentType: String
) {
    val colors = KomorebiTheme.colors
    val currentTypeIndex = remember(
        currentType,
        availableBroadcastingTypes
    ) { availableBroadcastingTypes.indexOfFirst { it.second == currentType }.coerceAtLeast(0) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(colors.surface.copy(alpha = 0.95f))
    ) {
        Row(
            modifier = Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.Center
        ) {
            availableBroadcastingTypes.forEachIndexed { index, (label, apiValue) ->
                var isTabFocused by remember { mutableStateOf(false) }
                val requester = subTabFocusRequesters[index]
                val isTarget = index == currentTypeIndex

                Box(
                    modifier = Modifier
                        .width(110.dp)
                        .fillMaxHeight()
                        .onFocusChanged { isTabFocused = it.isFocused }
                        .then(if (isTarget) Modifier.focusRequester(headerFocusRequester) else Modifier)
                        .focusRequester(requester)
                        .focusProperties {
                            left =
                                if (index == 0) jumpMenuFocusRequester else subTabFocusRequesters[index - 1]
                            right =
                                if (index == availableBroadcastingTypes.size - 1) searchButtonFocusRequester else subTabFocusRequesters[index + 1]
                            down = gridFocusRequester
                            up = topTabFocusRequester
                        }
                        .onKeyEvent { event ->
                            if (event.key == Key.Back || event.nativeKeyEvent.keyCode == NativeKeyEvent.KEYCODE_BACK) {
                                if (event.type == KeyEventType.KeyDown) return@onKeyEvent true
                                if (event.type == KeyEventType.KeyUp) {
                                    topTabFocusRequester.safeRequestFocus("EpgHeader_Back")
                                    return@onKeyEvent true
                                }
                            }
                            if (event.type == KeyEventType.KeyDown) {
                                when (event.key) {
                                    Key.DirectionUp -> {
                                        topTabFocusRequester.safeRequestFocus("EpgHeader_Up"); return@onKeyEvent true
                                    }

                                    Key.DirectionCenter, Key.Enter -> {
                                        onTypeChanged(apiValue); return@onKeyEvent true
                                    }
                                }
                            }
                            false
                        }
                        .focusable()
                        .background(
                            if (isTabFocused) colors.textPrimary else Color.Transparent,
                            RectangleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        color = if (isTabFocused) (if (colors.isDark) Color.Black else Color.White) else colors.textPrimary,
                        fontSize = 15.sp
                    )
                    if (currentType == apiValue && !isTabFocused) Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(0.6f)
                            .height(3.dp)
                            .background(colors.accent)
                    )
                }
            }
        }

        var isSearchBtnFocused by remember { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(60.dp)
                .fillMaxHeight()
                .onFocusChanged { isSearchBtnFocused = it.isFocused }
                .focusRequester(searchButtonFocusRequester)
                .focusProperties {
                    left =
                        if (subTabFocusRequesters.isNotEmpty()) subTabFocusRequesters.last() else jumpMenuFocusRequester
                    down = gridFocusRequester
                    up = topTabFocusRequester
                }
                .onKeyEvent { event ->
                    if (event.key == Key.Back || event.nativeKeyEvent.keyCode == NativeKeyEvent.KEYCODE_BACK) {
                        if (event.type == KeyEventType.KeyDown) return@onKeyEvent true
                        if (event.type == KeyEventType.KeyUp) {
                            topTabFocusRequester.safeRequestFocus("EpgSearch_Back"); return@onKeyEvent true
                        }
                    }
                    if (event.type == KeyEventType.KeyDown) {
                        when (event.key) {
                            Key.DirectionUp -> {
                                topTabFocusRequester.safeRequestFocus("EpgSearch_Up"); return@onKeyEvent true
                            }

                            Key.DirectionCenter, Key.Enter -> {
                                onSearchClick(); return@onKeyEvent true
                            }
                        }
                    }
                    false
                }
                .focusable()
                .background(if (isSearchBtnFocused) colors.textPrimary else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "番組検索",
                tint = if (isSearchBtnFocused) (if (colors.isDark) Color.Black else Color.White) else colors.textPrimary
            )
        }

        var isJumpBtnFocused by remember { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .width(110.dp)
                .fillMaxHeight()
                .onFocusChanged { isJumpBtnFocused = it.isFocused }
                .focusRequester(jumpMenuFocusRequester)
                .focusProperties {
                    right =
                        if (subTabFocusRequesters.isNotEmpty()) subTabFocusRequesters[0] else searchButtonFocusRequester
                    down = gridFocusRequester; up = topTabFocusRequester
                }
                .onKeyEvent { event ->
                    if (event.key == Key.Back || event.nativeKeyEvent.keyCode == NativeKeyEvent.KEYCODE_BACK) {
                        if (event.type == KeyEventType.KeyDown) return@onKeyEvent true
                        if (event.type == KeyEventType.KeyUp) {
                            topTabFocusRequester.safeRequestFocus("EpgJump_Back"); return@onKeyEvent true
                        }
                    }
                    if (event.type == KeyEventType.KeyDown) {
                        when (event.key) {
                            Key.DirectionUp -> {
                                topTabFocusRequester.safeRequestFocus("EpgJump_Up"); return@onKeyEvent true
                            }

                            Key.DirectionCenter, Key.Enter -> {
                                onEpgJumpMenuStateChanged(true); return@onKeyEvent true
                            }
                        }
                    }
                    false
                }
                .focusable()
                .background(if (isJumpBtnFocused) colors.textPrimary else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "日時指定",
                color = if (isJumpBtnFocused) (if (colors.isDark) Color.Black else Color.White) else colors.textPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp
            )
        }
    }
}