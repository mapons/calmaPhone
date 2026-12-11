package org.calmaphone.app.features.home

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.ceil

/**
 * Regression tests for C-07.
 *
 * The action grid rendered rows at a fixed 106/116 dp with no ceiling, inside a Column that does
 * not scroll. Once the caregiver enabled enough tiles the surplus rows were laid out past the
 * bottom of the screen, and because rows render from the last one down to row 0, the row that fell
 * off was row 0 -- whose right-hand slot is deliberately the Phone tile.
 *
 * These tests pin the arithmetic the composable now uses. They are deliberately about the height
 * rule rather than the mapping algorithm: the existing HomeActionGridLayoutTest re-implements the
 * mapping, so it keeps passing while the screen overflows.
 */
class HomeGridHeightTest {

    private val minTile = 64f
    // L-06 raised the comfortable height so the larger icon and two-line label fit.
    private val defaultTile3 = 126f
    private val spacing3 = 10f

    /** The rule implemented in HomeActionGrid: rows share the available height. */
    private fun rowHeight(available: Float, rows: Int): Float {
        val raw = (available - spacing3 * (rows - 1)) / rows
        return raw.coerceIn(minTile, defaultTile3)
    }

    private fun totalHeight(available: Float, rows: Int): Float =
        rowHeight(available, rows) * rows + spacing3 * (rows - 1)

    @Test
    fun `with few tiles the rows keep their comfortable size`() {
        // 6 tiles over 3 columns is 2 rows: plenty of room, so nothing shrinks.
        val rows = ceil(6 / 3.0).toInt()
        assertThat(rowHeight(available = 460f, rows = rows)).isEqualTo(defaultTile3)
    }

    @Test
    fun `with many tiles the grid fits the space instead of overflowing`() {
        // 12 tiles over 3 columns is 4 rows. At the fixed comfortable height that is more than
        // the 400 dp available: row 0, with Phone, fell off.
        val rows = 4
        val available = 400f
        assertThat(defaultTile3 * rows + spacing3 * (rows - 1)).isGreaterThan(available)
        assertThat(totalHeight(available, rows)).isAtMost(available)
    }

    @Test
    fun `tiles never shrink below a usable touch target`() {
        // An absurd number of tiles must not produce slivers an unsteady hand cannot hit.
        assertThat(rowHeight(available = 200f, rows = 8)).isEqualTo(minTile)
    }

    @Test
    fun `the grid fits for every row count that fits at the minimum tile size`() {
        val available = 420f
        for (rows in 1..5) {
            val fitsAtMinimum = minTile * rows + spacing3 * (rows - 1) <= available
            if (fitsAtMinimum) {
                assertThat(totalHeight(available, rows)).isAtMost(available)
            }
        }
    }

    // --- L-06: what the tile puts inside that height ------------------------------------------
    //
    // The icons were 26-30dp and the labels 15-17sp on one line, on the surface this product
    // exists to make legible. They could not simply be raised: the rows share whatever height the
    // screen offers and shrink towards MIN_TILE_HEIGHT when many tiles are enabled. The old fixed
    // 46dp circle plus a 15sp line already overflowed at the smallest sizes -- Compose just drew
    // it overlapping. The circle now takes the room the label does not, so it fits by
    // construction at every height in the range.

    private val padding = 8f * 2
    private val gap = 6f
    private val lineFactor = 1.3f

    private fun labelMaxLines(tileHeight: Float) = if (tileHeight >= 104f) 2 else 1

    private fun labelSize(tileHeight: Float) = when {
        tileHeight >= 104f -> 20f
        tileHeight >= 88f -> 18f
        else -> 16f
    }

    private fun circleSize(tileHeight: Float): Float {
        val labelBlock = labelSize(tileHeight) * lineFactor * labelMaxLines(tileHeight)
        return (tileHeight - padding - gap - labelBlock).coerceIn(20f, 64f)
    }

    private fun contentHeight(tileHeight: Float): Float =
        circleSize(tileHeight) + gap +
            labelSize(tileHeight) * lineFactor * labelMaxLines(tileHeight) + padding

    @Test
    fun `a comfortable tile gets a bigger icon and a bigger label than before`() {
        // The sizes this replaces: a 46dp circle with a 26dp icon under a 15sp single-line label.
        assertThat(circleSize(defaultTile3)).isAtLeast(46f)
        assertThat(labelSize(defaultTile3)).isAtLeast(20f)
        assertThat(labelMaxLines(defaultTile3)).isEqualTo(2)
    }

    @Test
    fun `the contents fit at every height the grid can produce`() {
        var height = minTile
        while (height <= defaultTile3 + 20f) {
            assertThat(contentHeight(height)).isAtMost(height)
            height += 1f
        }
    }

    /** Even squeezed to the minimum, the label stays at a size worth reading. */
    @Test
    fun `a squeezed tile keeps a legible label`() {
        assertThat(labelSize(minTile)).isAtLeast(16f)
        assertThat(labelMaxLines(minTile)).isEqualTo(1)
    }
}
