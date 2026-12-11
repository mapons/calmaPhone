package org.calmaphone.app.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScrollIndicatorTest {

    @get:Rule
    val composeRule = createComposeRule()

    // ---------------------------------------------------------------------------------------------
    // Unit tests: Metric calculations (Viewport ratio & thumb proportion)
    // ---------------------------------------------------------------------------------------------

    @Test
    fun columnMetrics_doesNotDrawWhenContentFitsWithinViewport() {
        val metrics = calculateColumnMetrics(
            canvasHeight = 800f,
            canvasWidth = 400f,
            scrollValue = 0,
            maxValue = 0,
            viewportSize = 800,
            minHeightPx = 44f
        )
        assertThat(metrics.shouldDraw).isFalse()
    }

    @Test
    fun columnMetrics_accuratelyReflectsViewportRatio_preventingFullHeightThumbBug() {
        // SetupPresetSelectionScreen scenario:
        // Viewport is 1000px, content is 1250px (so maxValue = 250px).
        // Viewport / total = 1000 / 1250 = 0.8 (80%).
        // Expected thumb height = 1000 * 0.8 = 800px.
        // In the buggy version, canvasHeight was 1250px, computing barHeight = 1041px (> 1000px viewport),
        // which made the thumb span 100% of the screen.
        val metrics = calculateColumnMetrics(
            canvasHeight = 1000f,
            canvasWidth = 400f,
            scrollValue = 0,
            maxValue = 250,
            viewportSize = 1000,
            minHeightPx = 44f
        )

        assertThat(metrics.shouldDraw).isTrue()
        assertThat(metrics.viewportHeight).isEqualTo(1000f)
        assertThat(metrics.barHeight).isEqualTo(800f)
        assertThat(metrics.travel).isEqualTo(200f)
        assertThat(metrics.fraction).isEqualTo(0f)
        assertThat(metrics.yOffset).isEqualTo(0f)
    }

    @Test
    fun columnMetrics_defensivelyHandlesPlacementInsideVerticalScroll() {
        // When placed inside verticalScroll, canvasHeight is the full content height (1250px),
        // but state.viewportSize records the true visible viewport (1000px).
        val metrics = calculateColumnMetrics(
            canvasHeight = 1250f,
            canvasWidth = 400f,
            scrollValue = 125,
            maxValue = 250,
            viewportSize = 1000,
            minHeightPx = 44f
        )

        assertThat(metrics.shouldDraw).isTrue()
        assertThat(metrics.viewportHeight).isEqualTo(1000f)
        assertThat(metrics.barHeight).isEqualTo(800f)
        assertThat(metrics.travel).isEqualTo(200f)
        assertThat(metrics.fraction).isEqualTo(0.5f)
        assertThat(metrics.yOffset).isEqualTo(125f) // Matches canvas scroll translation
    }

    @Test
    fun columnMetrics_travelsFromZeroToOneAcrossScrollRange() {
        val startMetrics = calculateColumnMetrics(
            canvasHeight = 800f,
            canvasWidth = 400f,
            scrollValue = 0,
            maxValue = 400,
            viewportSize = 800,
            minHeightPx = 44f
        )
        assertThat(startMetrics.fraction).isEqualTo(0f)

        val midMetrics = calculateColumnMetrics(
            canvasHeight = 800f,
            canvasWidth = 400f,
            scrollValue = 200,
            maxValue = 400,
            viewportSize = 800,
            minHeightPx = 44f
        )
        assertThat(midMetrics.fraction).isEqualTo(0.5f)

        val endMetrics = calculateColumnMetrics(
            canvasHeight = 800f,
            canvasWidth = 400f,
            scrollValue = 400,
            maxValue = 400,
            viewportSize = 800,
            minHeightPx = 44f
        )
        assertThat(endMetrics.fraction).isEqualTo(1f)
    }

    @Test
    fun lazyListMetrics_calculatesRatioAndSmoothScrollFraction() {
        // 10 items, 100px each = 1000px total. Viewport = 400px.
        // Ratio = 400 / 1000 = 0.4. barHeight = 400 * 0.4 = 160px.
        val itemSizes = List(4) { 100 } // 4 items visible
        val metricsStart = calculateLazyListMetrics(
            viewportHeight = 400f,
            canvasWidth = 300f,
            totalItemsCount = 10,
            visibleItemSizes = itemSizes,
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffset = 0,
            firstItemSize = 100,
            lastItemIndex = 3,
            lastItemBottomOffset = 400,
            viewportEndOffset = 400,
            minHeightPx = 44f
        )

        assertThat(metricsStart.shouldDraw).isTrue()
        assertThat(metricsStart.barHeight).isEqualTo(160f)
        assertThat(metricsStart.fraction).isEqualTo(0f)

        // Sub-item scroll (scrolled 50px into item 0)
        val metricsMid = calculateLazyListMetrics(
            viewportHeight = 400f,
            canvasWidth = 300f,
            totalItemsCount = 10,
            visibleItemSizes = itemSizes,
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffset = 50,
            firstItemSize = 100,
            lastItemIndex = 3,
            lastItemBottomOffset = 350,
            viewportEndOffset = 400,
            minHeightPx = 44f
        )
        assertThat(metricsMid.fraction).isGreaterThan(0f)

        // At end: last item index 9 reaches bottom
        val metricsEnd = calculateLazyListMetrics(
            viewportHeight = 400f,
            canvasWidth = 300f,
            totalItemsCount = 10,
            visibleItemSizes = itemSizes,
            firstVisibleItemIndex = 6,
            firstVisibleItemScrollOffset = 0,
            firstItemSize = 100,
            lastItemIndex = 9,
            lastItemBottomOffset = 400,
            viewportEndOffset = 400,
            minHeightPx = 44f
        )
        assertThat(metricsEnd.fraction).isEqualTo(1f)
    }

    @Test
    fun lazyListMetrics_doesNotDrawWhenAllItemsFit() {
        val metrics = calculateLazyListMetrics(
            viewportHeight = 600f,
            canvasWidth = 300f,
            totalItemsCount = 3,
            visibleItemSizes = listOf(100, 100, 100),
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffset = 0,
            firstItemSize = 100,
            lastItemIndex = 2,
            lastItemBottomOffset = 300,
            viewportEndOffset = 600,
            minHeightPx = 44f
        )
        assertThat(metrics.shouldDraw).isFalse()
    }

    @Test
    fun gridMetrics_calculatesRowsAndScrollProgress() {
        // 6 items in 2 columns (3 rows), row height = 100px. Viewport = 200px (2 rows).
        val visibleItems = listOf(
            GridItemMetrics(0, 0, 100),
            GridItemMetrics(1, 0, 100),
            GridItemMetrics(2, 100, 100),
            GridItemMetrics(3, 100, 100)
        )

        val metricsStart = calculateGridMetrics(
            viewportHeight = 200f,
            canvasWidth = 300f,
            totalItemsCount = 6,
            visibleItems = visibleItems,
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffset = 0,
            viewportEndOffset = 200,
            minHeightPx = 44f
        )
        assertThat(metricsStart.shouldDraw).isTrue()
        // Total rows = 3 * 100 = 300px. Viewport = 200px. Ratio = 200/300 = 0.6667.
        assertThat(metricsStart.barHeight).isWithin(1f).of(133.33f)
        assertThat(metricsStart.fraction).isEqualTo(0f)

        // At end: last item index 5 reaches bottom
        val endVisibleItems = listOf(
            GridItemMetrics(2, 0, 100),
            GridItemMetrics(3, 0, 100),
            GridItemMetrics(4, 100, 100),
            GridItemMetrics(5, 100, 100)
        )
        val metricsEnd = calculateGridMetrics(
            viewportHeight = 200f,
            canvasWidth = 300f,
            totalItemsCount = 6,
            visibleItems = endVisibleItems,
            firstVisibleItemIndex = 2,
            firstVisibleItemScrollOffset = 0,
            viewportEndOffset = 200,
            minHeightPx = 44f
        )
        assertThat(metricsEnd.fraction).isEqualTo(1f)
    }

    @Test
    fun lazyListMetrics_smoothFractionWhenScrollRangeIsLessThanOneItem() {
        // 5 items, 100px each = 500px total. Viewport = 450px.
        // Scroll range = 50px (0.5 item).
        // With previous bug (coercing maxItemProgress to 1f), at 25px scrolled the fraction was only 0.25
        // and jumped to 1.0 at 50px. With the fix, fraction increases smoothly from 0.0 to 1.0.
        val itemSizes = List(5) { 100 }

        // Mid-scroll: scrolled 25px out of 50px
        val metricsMid = calculateLazyListMetrics(
            viewportHeight = 450f,
            canvasWidth = 300f,
            totalItemsCount = 5,
            visibleItemSizes = itemSizes,
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffset = 25,
            firstItemSize = 100,
            lastItemIndex = 4,
            lastItemBottomOffset = 475,
            viewportEndOffset = 450,
            afterContentPadding = 0,
            minHeightPx = 44f
        )
        assertThat(metricsMid.shouldDraw).isTrue()
        assertThat(metricsMid.fraction).isWithin(0.05f).of(0.5f)

        // Near end: scrolled 49px out of 50px (before isAtEnd triggers)
        val metricsNearEnd = calculateLazyListMetrics(
            viewportHeight = 450f,
            canvasWidth = 300f,
            totalItemsCount = 5,
            visibleItemSizes = itemSizes,
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffset = 49,
            firstItemSize = 100,
            lastItemIndex = 4,
            lastItemBottomOffset = 451,
            viewportEndOffset = 450,
            afterContentPadding = 0,
            minHeightPx = 44f
        )
        assertThat(metricsNearEnd.fraction).isWithin(0.05f).of(0.98f)
    }

    @Test
    fun lazyListMetrics_respectsAfterContentPadding_doesNotPrematurelyReachEnd() {
        val itemSizes = List(4) { 100 }
        val afterPadding = 40

        // Last item bottom touches viewportEndOffset (400), but there is still 40px of bottom padding to scroll
        val metricsNotYetAtEnd = calculateLazyListMetrics(
            viewportHeight = 400f,
            canvasWidth = 300f,
            totalItemsCount = 10,
            visibleItemSizes = itemSizes,
            firstVisibleItemIndex = 6,
            firstVisibleItemScrollOffset = 0,
            firstItemSize = 100,
            lastItemIndex = 9,
            lastItemBottomOffset = 400,
            viewportEndOffset = 400,
            afterContentPadding = afterPadding,
            minHeightPx = 44f
        )
        // Must NOT report 1.0f prematurely
        assertThat(metricsNotYetAtEnd.fraction).isLessThan(1.0f)

        // Scrolled all the way through bottom padding: lastItemBottomOffset <= 400 - 40 = 360
        val metricsAtEnd = calculateLazyListMetrics(
            viewportHeight = 400f,
            canvasWidth = 300f,
            totalItemsCount = 10,
            visibleItemSizes = itemSizes,
            firstVisibleItemIndex = 6,
            firstVisibleItemScrollOffset = 40,
            firstItemSize = 100,
            lastItemIndex = 9,
            lastItemBottomOffset = 360,
            viewportEndOffset = 400,
            afterContentPadding = afterPadding,
            minHeightPx = 44f
        )
        assertThat(metricsAtEnd.fraction).isEqualTo(1.0f)
    }

    @Test
    fun gridMetrics_smoothFractionWhenScrollRangeIsLessThanOneRow() {
        // 6 items in 2 columns (3 rows), row height = 100px. Total = 300px. Viewport = 250px.
        // Scroll range = 50px (0.5 row).
        val visibleItems = listOf(
            GridItemMetrics(0, 0, 100),
            GridItemMetrics(1, 0, 100),
            GridItemMetrics(2, 100, 100),
            GridItemMetrics(3, 100, 100),
            GridItemMetrics(4, 200, 100),
            GridItemMetrics(5, 200, 100)
        )

        // Mid-scroll: scrolled 25px out of 50px
        val metricsMid = calculateGridMetrics(
            viewportHeight = 250f,
            canvasWidth = 300f,
            totalItemsCount = 6,
            visibleItems = visibleItems,
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffset = 25,
            viewportEndOffset = 250,
            afterContentPadding = 0,
            minHeightPx = 44f
        )
        assertThat(metricsMid.shouldDraw).isTrue()
        assertThat(metricsMid.fraction).isWithin(0.05f).of(0.5f)
    }

    @Test
    fun gridMetrics_respectsAfterContentPadding() {
        val visibleItems = listOf(
            GridItemMetrics(2, 0, 100),
            GridItemMetrics(3, 0, 100),
            GridItemMetrics(4, 100, 100),
            GridItemMetrics(5, 100, 100)
        )
        val afterPadding = 30

        // Last item bottom touches 200, but there's 30px after padding
        val metricsNotYetAtEnd = calculateGridMetrics(
            viewportHeight = 200f,
            canvasWidth = 300f,
            totalItemsCount = 6,
            visibleItems = visibleItems,
            firstVisibleItemIndex = 2,
            firstVisibleItemScrollOffset = 0,
            viewportEndOffset = 200,
            afterContentPadding = afterPadding,
            minHeightPx = 44f
        )
        assertThat(metricsNotYetAtEnd.fraction).isLessThan(1.0f)

        // Scrolled through after padding: offsetY + height <= 200 - 30 = 170
        val endItems = listOf(
            GridItemMetrics(2, -30, 100),
            GridItemMetrics(3, -30, 100),
            GridItemMetrics(4, 70, 100),
            GridItemMetrics(5, 70, 100)
        )
        val metricsAtEnd = calculateGridMetrics(
            viewportHeight = 200f,
            canvasWidth = 300f,
            totalItemsCount = 6,
            visibleItems = endItems,
            firstVisibleItemIndex = 2,
            firstVisibleItemScrollOffset = 30,
            viewportEndOffset = 200,
            afterContentPadding = afterPadding,
            minHeightPx = 44f
        )
        assertThat(metricsAtEnd.fraction).isEqualTo(1.0f)
    }

    @Test
    fun columnMetrics_negativeScrollOffset_preservesZeroFraction() {
        val metrics = calculateColumnMetrics(
            canvasHeight = 800f,
            canvasWidth = 400f,
            scrollValue = -50,
            maxValue = 400,
            viewportSize = 800,
            minHeightPx = 44f
        )
        assertThat(metrics.shouldDraw).isTrue()
        assertThat(metrics.fraction).isEqualTo(0f)
    }

    // ---------------------------------------------------------------------------------------------
    // Compose UI tests: Layout separation & gutter (No overlap with delegates)
    // ---------------------------------------------------------------------------------------------

    @Test
    fun scrollIndicatorColumn_reservesGutterSoContentDoesNotOverlapIndicator() {
        val containerWidth = 300.dp
        val gutter = ScrollIndicatorGutter // 14.dp
        val expectedCardWidth = containerWidth - gutter // 286.dp

        composeRule.setContent {
            Box(modifier = Modifier.size(containerWidth, 400.dp)) {
                val scrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollIndicatorColumn(scrollState)
                        .verticalScroll(scrollState)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp)
                            .background(Color.Red)
                            .testTag("delegate_card")
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp)
                            .background(Color.Blue)
                    )
                }
            }
        }

        // Delegate card must be sized to containerWidth - gutter, leaving the scrollbar lane untouched
        composeRule.onNodeWithTag("delegate_card").assertWidthIsEqualTo(expectedCardWidth)
    }

    @Test
    fun scrollIndicatorLazyColumn_reservesGutterSoListItemsDoNotOverlapIndicator() {
        val containerWidth = 320.dp
        val gutter = ScrollIndicatorGutter // 14.dp
        val expectedItemWidth = containerWidth - gutter // 306.dp

        composeRule.setContent {
            Box(modifier = Modifier.size(containerWidth, 300.dp)) {
                val listState = rememberLazyListState()
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollIndicator(listState)
                ) {
                    items(10) { index ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(80.dp)
                                .testTag("list_item_$index")
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("list_item_0").assertWidthIsEqualTo(expectedItemWidth)
    }

    @Test
    fun scrollIndicatorGrid_reservesGutterSoGridItemsDoNotOverlapIndicator() {
        val containerWidth = 300.dp
        val gutter = ScrollIndicatorGutter // 14.dp

        composeRule.setContent {
            Box(modifier = Modifier.size(containerWidth, 300.dp)) {
                val gridState = rememberLazyGridState()
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollIndicatorGrid(gridState)
                        .testTag("grid_container")
                ) {
                    items(10) { index ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(80.dp)
                                .testTag("grid_item_$index")
                        )
                    }
                }
            }
        }

        // The grid items share (containerWidth - gutter) = 286.dp across 2 columns => 143.dp each
        composeRule.onNodeWithTag("grid_item_0").assertWidthIsEqualTo((containerWidth - gutter) / 2)
    }
}
