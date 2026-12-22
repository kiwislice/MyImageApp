package com.example.myimageapp.ui.components

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.example.myimageapp.domain.BrowserItem
import com.example.myimageapp.domain.FastScrollCalculator
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/** 啟用快速捲軸的最小項目數量門檻（短目錄不顯示任何捲軸元件）。 */
private const val MIN_ITEMS_FOR_FAST_SCROLL = 12

/** 停止捲動且放開把手後自動淡出的延遲時間（毫秒）。 */
private const val AUTO_HIDE_DELAY_MS = 1500L

/** 計算即時拖曳速度的滾動時間窗口（毫秒）。 */
private const val DRAG_VELOCITY_WINDOW_MS = 120L

/** 若兩次取樣間隔超過此值則視為新的拖曳手勢（毫秒）。 */
private const val DRAG_GESTURE_GAP_MS = 160L

/** 至少累計多少毫秒位移後才計算拖曳速度，避免單幀雜訊造成誤判。 */
private const val MIN_DRAG_SAMPLE_SPAN_MS = 45L

private val THUMB_WIDTH = 32.dp
private val THUMB_HEIGHT = 48.dp
private val TRACK_VERTICAL_PADDING = 12.dp
private val BUBBLE_END_GAP = 10.dp
private val BUBBLE_MAX_WIDTH = 200.dp

private val THUMB_SHAPE = RoundedCornerShape(
    topStart = 24.dp,
    bottomStart = 24.dp,
    topEnd = 0.dp,
    bottomEnd = 0.dp
)
private val BUBBLE_SHAPE = RoundedCornerShape(12.dp)

private val THUMB_COLOR_IDLE = Color(0xD9202124)
private val THUMB_COLOR_DRAGGING = Color(0xF0202124)
private val BUBBLE_BG_COLOR = Color(0xE0202124)

private data class DragSample(
    val timeMillis: Long,
    val deltaPx: Float
)

/**
 * 懸浮快速捲軸顯示控制器，由高速滑動偵測（[NestedScrollConnection]）驅動把手的浮現與自動淡出。
 */
@Stable
class OverlayFastScrollerController {
    var isThumbVisible by mutableStateOf(false)
        private set

    var revealPulse by mutableIntStateOf(0)
        private set

    /** 喚出快速捲軸把手並重置自動隱藏計時。 */
    fun reveal() {
        isThumbVisible = true
        revealPulse++
    }

    /** 隱藏快速捲軸把手。 */
    fun hide() {
        isThumbVisible = false
    }
}

/**
 * 建立並記憶 [OverlayFastScrollerController]。
 */
@Composable
fun rememberOverlayFastScrollerController(): OverlayFastScrollerController {
    return remember { OverlayFastScrollerController() }
}

/**
 * 建立高速滑動偵測用的 [NestedScrollConnection]：
 * - 在 `onPreScroll` 以 `120ms` 時間窗統計手指實際拖曳位移（僅採計 [NestedScrollSource.UserInput]）。
 * - 在 `onPreFling` 計算離手垂直甩動速度（`dp/sec`）。
 * - 僅於甩動或連續拖曳速度達到目前門檻時呼叫 [OverlayFastScrollerController.reveal]。
 * - 固定回傳零位移／零速度，絕不干擾列表本身的捲動手感。
 */
@Composable
fun rememberFastScrollNestedScrollConnection(
    controller: OverlayFastScrollerController,
    flingThresholdDpPerSec: Float,
    onPeakVelocityRecorded: (Int) -> Unit
): NestedScrollConnection {
    val density = LocalDensity.current.density.coerceAtLeast(0.5f)
    val latestController by rememberUpdatedState(controller)
    val latestThreshold by rememberUpdatedState(flingThresholdDpPerSec)
    val latestOnPeakVelocity by rememberUpdatedState(onPeakVelocityRecorded)
    val latestDensity by rememberUpdatedState(density)

    return remember {
        object : NestedScrollConnection {
            private val dragSamples = ArrayDeque<DragSample>()
            private var gesturePeakVelocityDpPerSec = 0f

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // 僅採計使用者手指拖曳，避免 fling 慣性減速的 SideEffect 誤判為連續拖曳
                if (source != NestedScrollSource.UserInput || available.y == 0f) {
                    return Offset.Zero
                }

                val now = SystemClock.uptimeMillis()
                val lastSample = dragSamples.lastOrNull()
                if (lastSample != null && now - lastSample.timeMillis > DRAG_GESTURE_GAP_MS) {
                    dragSamples.clear()
                    gesturePeakVelocityDpPerSec = 0f
                }

                dragSamples.addLast(DragSample(timeMillis = now, deltaPx = available.y))
                while (dragSamples.isNotEmpty() && now - dragSamples.first().timeMillis > DRAG_VELOCITY_WINDOW_MS) {
                    dragSamples.removeFirst()
                }

                val firstSample = dragSamples.firstOrNull()
                if (firstSample != null) {
                    val spanMs = now - firstSample.timeMillis
                    if (spanMs >= MIN_DRAG_SAMPLE_SPAN_MS) {
                        var sumDeltaPx = 0.0
                        for (sample in dragSamples) {
                            sumDeltaPx += sample.deltaPx
                        }
                        val netDeltaPx = abs(sumDeltaPx.toFloat())
                        val dragVelocityDpPerSec = (netDeltaPx / latestDensity) / (spanMs / 1000f)
                        if (dragVelocityDpPerSec > gesturePeakVelocityDpPerSec) {
                            gesturePeakVelocityDpPerSec = dragVelocityDpPerSec
                        }
                        if (
                            FastScrollCalculator.shouldShowForDrag(
                                dragVelocityDpPerSec = dragVelocityDpPerSec,
                                flingThresholdDpPerSec = latestThreshold
                            )
                        ) {
                            latestController.reveal()
                            latestOnPeakVelocity(gesturePeakVelocityDpPerSec.roundToInt())
                        }
                    }
                }

                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val flingVelocityDpPerSec = abs(available.y) / latestDensity
                val peakVelocity = maxOf(gesturePeakVelocityDpPerSec, flingVelocityDpPerSec)
                if (peakVelocity > 0f) {
                    latestOnPeakVelocity(peakVelocity.roundToInt())
                }
                if (
                    FastScrollCalculator.shouldShowForFling(
                        velocityDpPerSec = flingVelocityDpPerSec,
                        flingThresholdDpPerSec = latestThreshold
                    )
                ) {
                    latestController.reveal()
                }
                dragSamples.clear()
                gesturePeakVelocityDpPerSec = 0f
                return Velocity.Zero
            }
        }
    }
}

/**
 * 適用於格狀模式（[LazyGridState]）的 Google 相簿風格懸浮快速捲軸。
 */
@Composable
fun OverlayFastScroller(
    gridState: LazyGridState,
    controller: OverlayFastScrollerController,
    items: List<BrowserItem>,
    modifier: Modifier = Modifier
) {
    OverlayFastScrollerCore(
        controller = controller,
        items = items,
        firstVisibleItemIndexProvider = { gridState.firstVisibleItemIndex },
        canScrollForwardProvider = { gridState.canScrollForward },
        canScrollBackwardProvider = { gridState.canScrollBackward },
        isScrollInProgressProvider = { gridState.isScrollInProgress },
        onScrollToIndex = { targetIndex -> gridState.scrollToItem(targetIndex) },
        modifier = modifier
    )
}

/**
 * 適用於單欄模式（[LazyListState]）的 Google 相簿風格懸浮快速捲軸。
 */
@Composable
fun OverlayFastScroller(
    listState: LazyListState,
    controller: OverlayFastScrollerController,
    items: List<BrowserItem>,
    modifier: Modifier = Modifier
) {
    OverlayFastScrollerCore(
        controller = controller,
        items = items,
        firstVisibleItemIndexProvider = { listState.firstVisibleItemIndex },
        canScrollForwardProvider = { listState.canScrollForward },
        canScrollBackwardProvider = { listState.canScrollBackward },
        isScrollInProgressProvider = { listState.isScrollInProgress },
        onScrollToIndex = { targetIndex -> listState.scrollToItem(targetIndex) },
        modifier = modifier
    )
}

/**
 * 懸浮快速捲軸核心元件：
 * - 疊加於列表外層，不壓縮內容寬度。
 * - 僅於高速甩動或高速連續拖曳喚出 [controller] 時顯示，慢速滑動全程保持隱藏。
 * - 僅針對 48.dp 高的右側貼邊把手套用 [Modifier.systemGestureExclusion]，防止 Android 14 返回手勢誤觸。
 * - 拖曳時以本機 `dragFraction` 即時驅動位置，並僅於目標索引變動時呼叫 `scrollToItem` 瞬移。
 */
@Composable
private fun OverlayFastScrollerCore(
    controller: OverlayFastScrollerController,
    items: List<BrowserItem>,
    firstVisibleItemIndexProvider: () -> Int,
    canScrollForwardProvider: () -> Boolean,
    canScrollBackwardProvider: () -> Boolean,
    isScrollInProgressProvider: () -> Boolean,
    onScrollToIndex: suspend (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val itemCount = items.size
    val isEnabled by remember(itemCount) {
        derivedStateOf {
            itemCount >= MIN_ITEMS_FOR_FAST_SCROLL &&
                (canScrollForwardProvider() || canScrollBackwardProvider())
        }
    }

    if (!isEnabled) {
        LaunchedEffect(controller) {
            if (controller.isThumbVisible) {
                controller.hide()
            }
        }
        return
    }

    val density = LocalDensity.current
    val thumbHeightPx = with(density) { THUMB_HEIGHT.roundToPx() }
    val trackPaddingPx = with(density) { TRACK_VERTICAL_PADDING.roundToPx() }

    var containerHeightPx by remember { mutableIntStateOf(0) }
    var bubbleHeightPx by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var dragActiveIndex by remember { mutableIntStateOf(0) }
    var lastScrolledIndex by remember { mutableIntStateOf(-1) }
    var thumbCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val isScrolling by remember {
        derivedStateOf { isScrollInProgressProvider() }
    }
    val listFraction by remember(itemCount) {
        derivedStateOf {
            FastScrollCalculator.calculateThumbFraction(
                firstVisibleIndex = firstVisibleItemIndexProvider(),
                totalItems = itemCount,
                canScrollForward = canScrollForwardProvider(),
                canScrollBackward = canScrollBackwardProvider()
            )
        }
    }

    // 僅由 controller 控制浮現；喚出後於停止捲動且未拖曳把手狀態下延遲 1500ms 自動淡出
    LaunchedEffect(controller.isThumbVisible, controller.revealPulse, isScrolling, isDragging) {
        if (!controller.isThumbVisible) return@LaunchedEffect
        if (isScrolling || isDragging) return@LaunchedEffect
        delay(AUTO_HIDE_DELAY_MS)
        controller.hide()
    }

    // 拖曳過程中僅在目標索引與上次不同時才瞬移捲動，避免重複觸發與卡頓
    LaunchedEffect(isDragging, dragActiveIndex) {
        if (isDragging && dragActiveIndex != lastScrolledIndex && dragActiveIndex in items.indices) {
            lastScrolledIndex = dragActiveIndex
            onScrollToIndex(dragActiveIndex)
        }
    }

    val maxThumbOffsetPx = (containerHeightPx - thumbHeightPx - trackPaddingPx * 2).coerceAtLeast(1)
    val latestItems by rememberUpdatedState(items)
    val latestListFraction by rememberUpdatedState(listFraction)
    val latestMaxThumbOffsetPx by rememberUpdatedState(maxThumbOffsetPx)
    val latestTrackPaddingPx by rememberUpdatedState(trackPaddingPx)

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { containerHeightPx = it.height }
    ) {
        AnimatedVisibility(
            visible = controller.isThumbVisible && containerHeightPx > 0,
            enter = fadeIn(animationSpec = tween(durationMillis = 120)),
            exit = fadeOut(animationSpec = tween(durationMillis = 260)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // 拖曳期間顯示精簡浮動氣泡（位於把手左側並隨把手同步移動，夾限不超出上下邊界）
                val activeItem = items.getOrNull(dragActiveIndex)
                AnimatedVisibility(
                    visible = isDragging && activeItem != null,
                    enter = fadeIn(animationSpec = tween(durationMillis = 100)),
                    exit = fadeOut(animationSpec = tween(durationMillis = 150)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = THUMB_WIDTH + BUBBLE_END_GAP)
                        .offset {
                            val activeFraction = if (isDragging) dragFraction else listFraction
                            val thumbOffsetYPx = trackPaddingPx + (activeFraction * maxThumbOffsetPx).roundToInt()
                            val centeredY = thumbOffsetYPx + (thumbHeightPx - bubbleHeightPx) / 2
                            val maxBubbleY = (containerHeightPx - bubbleHeightPx - trackPaddingPx)
                                .coerceAtLeast(trackPaddingPx)
                            IntOffset(
                                x = 0,
                                y = centeredY.coerceIn(trackPaddingPx, maxBubbleY)
                            )
                        }
                ) {
                    if (activeItem != null) {
                        Surface(
                            color = BUBBLE_BG_COLOR,
                            shape = BUBBLE_SHAPE,
                            shadowElevation = 4.dp,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                            modifier = Modifier
                                .widthIn(max = BUBBLE_MAX_WIDTH)
                                .onSizeChanged { bubbleHeightPx = it.height }
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.End
                            ) {
                                Text(
                                    text = activeItem.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = FastScrollCalculator.formatPositionText(
                                        currentIndex = dragActiveIndex,
                                        totalItems = items.size
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.78f),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // 右側貼邊半圓膠囊把手（僅針對此 48.dp 區域排除系統邊緣返回手勢）
                Surface(
                    color = if (isDragging) THUMB_COLOR_DRAGGING else THUMB_COLOR_IDLE,
                    shape = THUMB_SHAPE,
                    shadowElevation = 4.dp,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset {
                            val activeFraction = if (isDragging) dragFraction else listFraction
                            IntOffset(
                                x = 0,
                                y = trackPaddingPx + (activeFraction * maxThumbOffsetPx).roundToInt()
                            )
                        }
                        .size(width = THUMB_WIDTH, height = THUMB_HEIGHT)
                        .systemGestureExclusion()
                        .onGloballyPositioned { thumbCoordinates = it }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                down.consume()

                                val touchOffsetInThumb = down.position.y
                                val initialFraction = latestListFraction
                                val initialIndex = FastScrollCalculator.calculateTargetIndex(
                                    dragFraction = initialFraction,
                                    totalItems = latestItems.size
                                )
                                dragFraction = initialFraction
                                dragActiveIndex = initialIndex
                                lastScrolledIndex = initialIndex
                                isDragging = true

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                        if (change == null || !change.pressed) break
                                        change.consume()

                                        val currentTopInParent = thumbCoordinates
                                            ?.positionInParent()?.y
                                            ?: (latestTrackPaddingPx + dragFraction * latestMaxThumbOffsetPx)
                                        val fingerYInTrack = currentTopInParent + change.position.y
                                        val desiredThumbTop = fingerYInTrack - touchOffsetInThumb
                                        val newFraction = (
                                            (desiredThumbTop - latestTrackPaddingPx) /
                                                latestMaxThumbOffsetPx.toFloat()
                                            ).coerceIn(0f, 1f)

                                        dragFraction = newFraction
                                        dragActiveIndex = FastScrollCalculator.calculateTargetIndex(
                                            dragFraction = newFraction,
                                            totalItems = latestItems.size
                                        )
                                    }
                                } finally {
                                    isDragging = false
                                }
                            }
                        }
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.UnfoldMore,
                            contentDescription = "快速捲動把手",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
