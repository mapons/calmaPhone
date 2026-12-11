package org.calmaphone.app.core.designsystem

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Default dimensions for senior-friendly scroll indicator */
val ScrollIndicatorWidth: Dp = 6.dp
val ScrollIndicatorMargin: Dp = 4.dp
val ScrollIndicatorGutter: Dp = 14.dp

/**
 * Calculated dimensions and position for drawing a scrollbar.
 */
data class ScrollBarMetrics(
    val shouldDraw: Boolean,
    val viewportHeight: Float,
    val barHeight: Float,
    val travel: Float,
    val fraction: Float,
    val yOffset: Float
)

data class GridItemMetrics(
    val index: Int,
    val offsetY: Int,
    val height: Int
)

/**
 * Pure calculation for Column scrollbar metrics.
 */
fun calculateColumnMetrics(
    canvasHeight: Float,
    canvasWidth: Float,
    scrollValue: Int,
    maxValue: Int,
    viewportSize: Int,
    minHeightPx: Float
): ScrollBarMetrics {
    if (maxValue <= 0 || canvasWidth <= 0f || canvasHeight <= 0f) {
        return ScrollBarMetrics(false, 0f, 0f, 0f, 0f, 0f)
    }

    val isInsideVerticalScroll = viewportSize > 0 && canvasHeight > viewportSize
    val viewportHeight = if (isInsideVerticalScroll) viewportSize.toFloat() else canvasHeight
    val totalHeight = (viewportHeight + maxValue).coerceAtLeast(1f)
    val effectiveMinHeight = minHeightPx.coerceAtMost(viewportHeight)
    val barHeight = (viewportHeight * (viewportHeight / totalHeight)).coerceIn(effectiveMinHeight, viewportHeight)
    val travel = viewportHeight - barHeight

    val isAtStart = scrollValue <= 0
    val isAtEnd = scrollValue >= maxValue
    val fraction = if (isAtStart) 0f else if (isAtEnd) 1f else (scrollValue.toFloat() / maxValue).coerceIn(0f, 1f)
    val yOffset = if (isInsideVerticalScroll) scrollValue.toFloat() else 0f

    return ScrollBarMetrics(
        shouldDraw = true,
        viewportHeight = viewportHeight,
        barHeight = barHeight,
        travel = travel,
        fraction = fraction,
        yOffset = yOffset
    )
}

/**
 * Pure calculation for LazyList scrollbar metrics.
 */
fun calculateLazyListMetrics(
    viewportHeight: Float,
    canvasWidth: Float,
    totalItemsCount: Int,
    visibleItemSizes: List<Int>,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    firstItemSize: Int,
    lastItemIndex: Int,
    lastItemBottomOffset: Int,
    viewportEndOffset: Int,
    afterContentPadding: Int = 0,
    minHeightPx: Float
): ScrollBarMetrics {
    if (totalItemsCount == 0 || visibleItemSizes.isEmpty() || canvasWidth <= 0f || viewportHeight <= 0f) {
        return ScrollBarMetrics(false, 0f, 0f, 0f, 0f, 0f)
    }

    val avgItemSize = visibleItemSizes.sum().toFloat() / visibleItemSizes.size
    val estimatedTotalHeight = (totalItemsCount * avgItemSize + afterContentPadding).coerceAtLeast(1f)
    if (estimatedTotalHeight <= viewportHeight && visibleItemSizes.size >= totalItemsCount) {
        return ScrollBarMetrics(false, 0f, 0f, 0f, 0f, 0f)
    }

    val ratio = (viewportHeight / estimatedTotalHeight).coerceIn(0f, 1f)
    val effectiveMinHeight = minHeightPx.coerceAtMost(viewportHeight)
    val barHeight = (viewportHeight * ratio).coerceIn(effectiveMinHeight, viewportHeight)
    val travel = viewportHeight - barHeight

    val safeFirstItemSize = firstItemSize.coerceAtLeast(1)
    val firstVisibleScrollFraction = (firstVisibleItemScrollOffset.toFloat() / safeFirstItemSize).coerceIn(0f, 1f)
    val currentItemProgress = firstVisibleItemIndex + firstVisibleScrollFraction

    val maxItemProgress = ((estimatedTotalHeight - viewportHeight) / avgItemSize).coerceAtLeast(0.001f)
    val isAtEnd = lastItemIndex == totalItemsCount - 1 && lastItemBottomOffset <= (viewportEndOffset - afterContentPadding)
    val isAtStart = firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset <= 0

    val fraction = if (isAtStart) 0f else if (isAtEnd) 1f else (currentItemProgress / maxItemProgress).coerceIn(0f, 1f)

    return ScrollBarMetrics(
        shouldDraw = true,
        viewportHeight = viewportHeight,
        barHeight = barHeight,
        travel = travel,
        fraction = fraction,
        yOffset = 0f
    )
}

/**
 * Pure calculation for LazyGrid scrollbar metrics.
 */
fun calculateGridMetrics(
    viewportHeight: Float,
    canvasWidth: Float,
    totalItemsCount: Int,
    visibleItems: List<GridItemMetrics>,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    viewportEndOffset: Int,
    afterContentPadding: Int = 0,
    minHeightPx: Float
): ScrollBarMetrics {
    if (totalItemsCount == 0 || visibleItems.isEmpty() || canvasWidth <= 0f || viewportHeight <= 0f) {
        return ScrollBarMetrics(false, 0f, 0f, 0f, 0f, 0f)
    }

    val distinctY = visibleItems.map { it.offsetY }.distinct()
    val visibleRowsCount = distinctY.size.coerceAtLeast(1)
    val itemsPerRow = (visibleItems.size.toFloat() / visibleRowsCount).coerceAtLeast(1f)
    val totalRows = kotlin.math.ceil(totalItemsCount / itemsPerRow).toInt().coerceAtLeast(1)

    val avgRowHeight = visibleItems.map { it.height }.average().toFloat().coerceAtLeast(1f)
    val estimatedTotalHeight = (totalRows * avgRowHeight + afterContentPadding).coerceAtLeast(1f)

    if (estimatedTotalHeight <= viewportHeight && visibleItems.size >= totalItemsCount) {
        return ScrollBarMetrics(false, 0f, 0f, 0f, 0f, 0f)
    }

    val ratio = (viewportHeight / estimatedTotalHeight).coerceIn(0f, 1f)
    val effectiveMinHeight = minHeightPx.coerceAtMost(viewportHeight)
    val barHeight = (viewportHeight * ratio).coerceIn(effectiveMinHeight, viewportHeight)
    val travel = viewportHeight - barHeight

    val firstItem = visibleItems.first()
    val firstItemHeight = firstItem.height.coerceAtLeast(1)
    val firstRowIndex = (firstVisibleItemIndex / itemsPerRow).toInt()
    val rowScrollFraction = (firstVisibleItemScrollOffset.toFloat() / firstItemHeight).coerceIn(0f, 1f)
    val currentRowProgress = firstRowIndex + rowScrollFraction

    val maxRowProgress = ((estimatedTotalHeight - viewportHeight) / avgRowHeight).coerceAtLeast(0.001f)
    val lastItem = visibleItems.last()
    val isAtEnd = lastItem.index == totalItemsCount - 1 &&
        (lastItem.offsetY + lastItem.height) <= (viewportEndOffset - afterContentPadding)
    val isAtStart = firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset <= 0

    val fraction = if (isAtStart) 0f else if (isAtEnd) 1f else (currentRowProgress / maxRowProgress).coerceIn(0f, 1f)

    return ScrollBarMetrics(
        shouldDraw = true,
        viewportHeight = viewportHeight,
        barHeight = barHeight,
        travel = travel,
        fraction = fraction,
        yOffset = 0f
    )
}

/**
 * Permanently visible scroll indicator for overflowing lists (LazyColumn / LazyRow).
 *
 * Designed for seniors so they can immediately recognize when more content exists below.
 * Reserves a dedicated gutter on the end side so list delegates never overlap with the indicator.
 */
fun Modifier.scrollIndicator(
    state: LazyListState,
    color: Color = Color(0x66FFFFFF),
    trackColor: Color = Color(0x22FFFFFF),
    indicatorWidth: Dp = ScrollIndicatorWidth,
    indicatorMargin: Dp = ScrollIndicatorMargin,
    contentPaddingEnd: Dp = ScrollIndicatorGutter
): Modifier = this
    .drawWithContent {
        drawContent()

        val info = state.layoutInfo
        val visibleItems = info.visibleItemsInfo
        val firstItem = visibleItems.firstOrNull()
        val lastItem = visibleItems.lastOrNull()

        val metrics = calculateLazyListMetrics(
            viewportHeight = size.height,
            canvasWidth = size.width,
            totalItemsCount = info.totalItemsCount,
            visibleItemSizes = visibleItems.map { it.size },
            firstVisibleItemIndex = state.firstVisibleItemIndex,
            firstVisibleItemScrollOffset = state.firstVisibleItemScrollOffset,
            firstItemSize = firstItem?.size ?: 0,
            lastItemIndex = lastItem?.index ?: -1,
            lastItemBottomOffset = if (lastItem != null) lastItem.offset + lastItem.size else 0,
            viewportEndOffset = info.viewportEndOffset,
            afterContentPadding = info.afterContentPadding,
            minHeightPx = 44.dp.toPx()
        )

        if (!metrics.shouldDraw) return@drawWithContent

        val barWidth = indicatorWidth.toPx().coerceAtMost(size.width)
        val margin = indicatorMargin.toPx().coerceAtMost((size.width - barWidth) / 2)
        val isLtr = layoutDirection == LayoutDirection.Ltr
        val xPos = if (isLtr) (size.width - barWidth - margin).coerceAtLeast(0f) else margin

        // Background track
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(xPos, 0f),
            size = Size(barWidth, metrics.viewportHeight),
            cornerRadius = CornerRadius(barWidth / 2, barWidth / 2)
        )

        // Active thumb
        drawRoundRect(
            color = color,
            topLeft = Offset(xPos, metrics.travel * metrics.fraction),
            size = Size(barWidth, metrics.barHeight),
            cornerRadius = CornerRadius(barWidth / 2, barWidth / 2)
        )
    }
    .padding(end = contentPaddingEnd)

/**
 * Scroll indicator for grids (e.g. app drawer).
 *
 * Reserves a dedicated gutter on the end side so grid delegates never overlap with the indicator.
 */
fun Modifier.scrollIndicatorGrid(
    state: LazyGridState,
    color: Color = Color(0x66FFFFFF),
    trackColor: Color = Color(0x22FFFFFF),
    indicatorWidth: Dp = ScrollIndicatorWidth,
    indicatorMargin: Dp = ScrollIndicatorMargin,
    contentPaddingEnd: Dp = ScrollIndicatorGutter
): Modifier = this
    .drawWithContent {
        drawContent()

        val info = state.layoutInfo
        val visibleItems = info.visibleItemsInfo

        val metrics = calculateGridMetrics(
            viewportHeight = size.height,
            canvasWidth = size.width,
            totalItemsCount = info.totalItemsCount,
            visibleItems = visibleItems.map { GridItemMetrics(it.index, it.offset.y, it.size.height) },
            firstVisibleItemIndex = state.firstVisibleItemIndex,
            firstVisibleItemScrollOffset = state.firstVisibleItemScrollOffset,
            viewportEndOffset = info.viewportEndOffset,
            afterContentPadding = info.afterContentPadding,
            minHeightPx = 44.dp.toPx()
        )

        if (!metrics.shouldDraw) return@drawWithContent

        val barWidth = indicatorWidth.toPx().coerceAtMost(size.width)
        val margin = indicatorMargin.toPx().coerceAtMost((size.width - barWidth) / 2)
        val isLtr = layoutDirection == LayoutDirection.Ltr
        val xPos = if (isLtr) (size.width - barWidth - margin).coerceAtLeast(0f) else margin

        // Background track
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(xPos, 0f),
            size = Size(barWidth, metrics.viewportHeight),
            cornerRadius = CornerRadius(barWidth / 2, barWidth / 2)
        )

        // Active thumb
        drawRoundRect(
            color = color,
            topLeft = Offset(xPos, metrics.travel * metrics.fraction),
            size = Size(barWidth, metrics.barHeight),
            cornerRadius = CornerRadius(barWidth / 2, barWidth / 2)
        )
    }
    .padding(end = contentPaddingEnd)

/**
 * Scroll indicator for Column with `verticalScroll(rememberScrollState())`.
 *
 * Preferred usage: place BEFORE `verticalScroll` (e.g. `Modifier.scrollIndicatorColumn(state).verticalScroll(state)`).
 * Also defensively handles placement AFTER `verticalScroll` by deriving viewport dimensions from `ScrollState`.
 * Reserves a dedicated gutter on the end side so Column delegates never overlap with the indicator.
 */
fun Modifier.scrollIndicatorColumn(
    state: ScrollState,
    color: Color = Color(0x66FFFFFF),
    trackColor: Color = Color(0x22FFFFFF),
    indicatorWidth: Dp = ScrollIndicatorWidth,
    indicatorMargin: Dp = ScrollIndicatorMargin,
    contentPaddingEnd: Dp = ScrollIndicatorGutter
): Modifier = this
    .drawWithContent {
        drawContent()

        val metrics = calculateColumnMetrics(
            canvasHeight = size.height,
            canvasWidth = size.width,
            scrollValue = state.value,
            maxValue = state.maxValue,
            viewportSize = state.viewportSize,
            minHeightPx = 44.dp.toPx()
        )

        if (!metrics.shouldDraw) return@drawWithContent

        val barWidth = indicatorWidth.toPx().coerceAtMost(size.width)
        val margin = indicatorMargin.toPx().coerceAtMost((size.width - barWidth) / 2)
        val isLtr = layoutDirection == LayoutDirection.Ltr
        val xPos = if (isLtr) (size.width - barWidth - margin).coerceAtLeast(0f) else margin

        // Background track
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(xPos, metrics.yOffset),
            size = Size(barWidth, metrics.viewportHeight),
            cornerRadius = CornerRadius(barWidth / 2, barWidth / 2)
        )

        // Active thumb
        drawRoundRect(
            color = color,
            topLeft = Offset(xPos, metrics.yOffset + metrics.travel * metrics.fraction),
            size = Size(barWidth, metrics.barHeight),
            cornerRadius = CornerRadius(barWidth / 2, barWidth / 2)
        )
    }
    .padding(end = contentPaddingEnd)
