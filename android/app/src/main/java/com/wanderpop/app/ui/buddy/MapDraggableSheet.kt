package com.wanderpop.app.ui.buddy

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * 120fps 零闪烁「全屏地图 + 三档可拖拽底部抽屉」通用容器：
 * 1. 背景地图始终保持 fillMaxSize()，绝不随拖拽改变 TextureMapView 尺寸（根治 OpenGL 闪屏与重载）；
 *    仅在档位落定后回调 settledBottomPaddingPx，通过 TencentMap.setPadding 平滑联动视野中心。
 * 2. 抽屉高度固定、仅在 Layout 阶段通过 Modifier.offset 位移，拖拽全过程 0 次 Compose 重组。
 * 3. 手势采用 localToWindow 屏幕绝对 Y 坐标计算位移与速度，彻底根治 Compose 局部坐标反馈抖动。
 */
@Composable
fun MapDraggableSheetScaffold(
    sheetLevel: Int,
    onSheetLevelChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    peekRatio: Float = 0.14f,
    halfRatio: Float = 0.56f,
    expandedRatio: Float = 0.89f,
    sheetColor: Color = Color.White,
    sheetCornerRadius: Dp = 28.dp,
    sheetShadowElevation: Dp = 12.dp,
    liveSheetLevel: State<Int>? = null,
    mapContent: @Composable (settledBottomPaddingPx: Int) -> Unit,
    topOverlay: @Composable BoxScope.() -> Unit = {},
    floatingAboveSheet: @Composable BoxScope.() -> Unit = {},
    bottomOverlay: @Composable BoxScope.() -> Unit = {},
    sheetHeader: @Composable ColumnScope.(dragModifier: Modifier) -> Unit,
    sheetBody: @Composable BoxScope.(extraBottomPadding: Dp) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val effectiveLevel = liveSheetLevel?.value ?: sheetLevel
        val totalHeight = maxHeight
        val totalHeightPx = with(density) { totalHeight.toPx() }.coerceAtLeast(1f)
        val peekTopPx = totalHeightPx * (1f - peekRatio)
        val halfTopPx = totalHeightPx * (1f - halfRatio)
        val expandedTopPx = totalHeightPx * (1f - expandedRatio)

        fun topForLevel(level: Int): Float =
            when (level.coerceIn(0, 2)) {
                0 -> peekTopPx
                1 -> halfTopPx
                else -> expandedTopPx
            }

        val sheetTopPx = remember { Animatable(topForLevel(effectiveLevel)) }
        var isDragging by remember { mutableStateOf(false) }
        var hasInitializedHeight by remember { mutableStateOf(false) }
        var floatingHeightPx by remember { mutableIntStateOf(0) }
        val floatingGapPx = with(density) { 10.dp.toPx() }

        // Keep Animatable synced on container resize (e.g., IME/orientation) without glitching
        LaunchedEffect(totalHeightPx) {
            if (!isDragging) {
                sheetTopPx.snapTo(topForLevel(effectiveLevel))
                hasInitializedHeight = true
            }
        }

        // Smooth spring transition whenever effectiveLevel changes via button / tab click
        LaunchedEffect(effectiveLevel) {
            val target = topForLevel(effectiveLevel)
            if (hasInitializedHeight && !isDragging && abs(sheetTopPx.targetValue - target) > 0.5f) {
                sheetTopPx.animateTo(
                    targetValue = target,
                    animationSpec =
                        spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                )
            }
        }

        // Settled map bottom padding: only updates on discrete level changes (never per drag frame!)
        // When expanded (level 2), keep halfRatio padding so the map doesn't squish into a 10% sliver.
        val settledBottomPaddingPx =
            remember(effectiveLevel, totalHeightPx, peekRatio, halfRatio) {
                val activeRatio = if (effectiveLevel == 0) peekRatio else halfRatio
                (totalHeightPx * activeRatio).roundToInt()
            }

        // 1. Full-Bleed Fixed-Size Map Layer (NEVER resizes during drag!)
        Box(Modifier.fillMaxSize()) {
            mapContent(settledBottomPaddingPx)
        }

        // 2. Stationary Top Overlay (Back / Search / Menu buttons)
        Box(Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
            topOverlay()
        }

        // 3. Floating Map Controls gliding smoothly above the sheet edge (0 recompositions!)
        if (effectiveLevel < 2 || isDragging) {
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .offset {
                            val y = (sheetTopPx.value - floatingHeightPx - floatingGapPx).roundToInt()
                            IntOffset(0, y)
                        }
                        .onSizeChanged { floatingHeightPx = it.height }
                        .graphicsLayer {
                            val fadeRange = (halfTopPx - expandedTopPx).coerceAtLeast(1f)
                            val progress = ((sheetTopPx.value - expandedTopPx) / fadeRange).coerceIn(0f, 1f)
                            alpha = (progress * 1.45f).coerceIn(0f, 1f)
                        },
            ) {
                floatingAboveSheet()
            }
        }

        // 4. Foreground 3-Snap Draggable Bottom Sheet (Fixed height + layout-phase offset!)
        val latestLevel by rememberUpdatedState(effectiveLevel)
        val latestOnLevelChange by rememberUpdatedState(onSheetLevelChange)
        var headerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

        val dragModifier =
            Modifier.onGloballyPositioned { headerCoords = it }
                .pointerInput(peekTopPx, halfTopPx, expandedTopPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var lastScreenY =
                            headerCoords?.takeIf { it.isAttached }?.localToWindow(down.position)?.y
                                ?: down.position.y
                        var liveTopPx = sheetTopPx.value
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, Offset(0f, lastScreenY))
                        var startedDrag = false
                        var totalMovedY = 0f

                        val slopChange =
                            awaitVerticalTouchSlopOrCancellation(down.id) { change, _ ->
                                change.consume()
                                startedDrag = true
                                isDragging = true
                                val curY =
                                    headerCoords?.takeIf { it.isAttached }?.localToWindow(change.position)?.y
                                        ?: change.position.y
                                val dy = curY - lastScreenY
                                lastScreenY = curY
                                totalMovedY += dy
                                liveTopPx = (liveTopPx + dy).coerceIn(expandedTopPx, peekTopPx)
                                val snapTarget = liveTopPx
                                velocityTracker.addPosition(change.uptimeMillis, Offset(0f, curY))
                                scope.launch { sheetTopPx.snapTo(snapTarget) }
                            }

                        if (slopChange != null) {
                            verticalDrag(slopChange.id) { change ->
                                change.consume()
                                val curY =
                                    headerCoords?.takeIf { it.isAttached }?.localToWindow(change.position)?.y
                                        ?: change.position.y
                                val dy = curY - lastScreenY
                                lastScreenY = curY
                                totalMovedY += dy
                                liveTopPx = (liveTopPx + dy).coerceIn(expandedTopPx, peekTopPx)
                                val snapTarget = liveTopPx
                                velocityTracker.addPosition(change.uptimeMillis, Offset(0f, curY))
                                scope.launch { sheetTopPx.snapTo(snapTarget) }
                            }
                        }

                        if (startedDrag) {
                            val vy = velocityTracker.calculateVelocity().y
                            val stops = listOf(peekTopPx, halfTopPx, expandedTopPx)
                            val nearest =
                                stops.indices.minByOrNull { abs(stops[it] - liveTopPx) } ?: latestLevel
                            val nextLevel =
                                when {
                                    vy < -1700f -> 2
                                    vy > 1700f -> 0
                                    vy < -420f -> (latestLevel + 1).coerceAtMost(2)
                                    vy > 420f -> (latestLevel - 1).coerceAtLeast(0)
                                    totalMovedY < -42f && nearest == latestLevel ->
                                        (latestLevel + 1).coerceAtMost(2)
                                    totalMovedY > 42f && nearest == latestLevel ->
                                        (latestLevel - 1).coerceAtLeast(0)
                                    else -> nearest
                                }
                            isDragging = false
                            latestOnLevelChange(nextLevel)
                            val targetTop = topForLevel(nextLevel)
                            val flingVelocity = vy.coerceIn(-3600f, 3600f)
                            scope.launch {
                                sheetTopPx.animateTo(
                                    targetValue = targetTop,
                                    initialVelocity = flingVelocity,
                                    animationSpec =
                                        spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        ),
                                )
                            }
                        }
                    }
                }

        val sheetHeight = totalHeight * expandedRatio + 24.dp
        val extraBottomPadding =
            when (effectiveLevel) {
                1 -> totalHeight * (expandedRatio - halfRatio) + 24.dp
                0 -> totalHeight * (expandedRatio - peekRatio) + 24.dp
                else -> 24.dp
            }

        Surface(
            modifier =
                Modifier.align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(sheetHeight)
                    .offset { IntOffset(0, sheetTopPx.value.roundToInt()) },
            shape = RoundedCornerShape(topStart = sheetCornerRadius, topEnd = sheetCornerRadius),
            color = sheetColor,
            shadowElevation = sheetShadowElevation,
        ) {
            Column(Modifier.fillMaxSize()) {
                sheetHeader(dragModifier)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    sheetBody(extraBottomPadding)
                }
            }
        }

        // 5. Stationary Bottom Action Overlay (pinned cleanly above screen bottom when sheet >= half)
        if (effectiveLevel >= 1) {
            Box(Modifier.fillMaxWidth().align(Alignment.BottomCenter)) {
                bottomOverlay()
            }
        }
    }
}
