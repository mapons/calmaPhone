package org.calmaphone.app.features.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.calmaphone.app.core.policy.HomeLayout
import org.junit.Test

class HomeActionGridLayoutTest {

    /**
     * Calls the REAL placement used by HomeActionGrid, instead of a copy of it.
     *
     * C-36: this helper used to re-implement the same arithmetic, so the test compared the
     * algorithm against itself and could not fail on a regression. Now the production mapping is
     * in HomeLayout and both call it.
     */
    private fun <T> computeVisualGrid(items: List<T>, columns: Int): List<List<T?>> =
        HomeLayout.visualGridIndices(items.size, columns)
            .map { row -> row.map { index -> index?.let { items[it] } } }

    @Test
    fun `test 4 items with 2 columns fills right-to-left and bottom-to-top`() {
        val items = listOf("Phone", "WhatsApp", "Messages", "Camera")
        val grid = computeVisualGrid(items, columns = 2)

        // 2 rows: Row 0 (top of screen), Row 1 (bottom of screen)
        assertEquals(2, grid.size)

        // Top row
        assertEquals("Camera", grid[0][0])
        assertEquals("Messages", grid[0][1])

        // Bottom row
        assertEquals("WhatsApp", grid[1][0])
        assertEquals("Phone", grid[1][1]) // Phone is at bottom-right!
    }

    @Test
    fun `test 4 items with 3 columns fills right-to-left and bottom-to-top`() {
        val items = listOf("Phone", "WhatsApp", "Messages", "Camera")
        val grid = computeVisualGrid(items, columns = 3)

        assertEquals(2, grid.size)

        // Top row: empty slots on the left, Camera on the right
        assertNull(grid[0][0])
        assertNull(grid[0][1])
        assertEquals("Camera", grid[0][2])

        // Bottom row: Messages (left), WhatsApp (center), Phone (right)
        assertEquals("Messages", grid[1][0])
        assertEquals("WhatsApp", grid[1][1])
        assertEquals("Phone", grid[1][2]) // Phone is at bottom-right!
    }

    @Test
    fun `test 3 items with 2 columns places empty slot on top-left`() {
        val items = listOf("Phone", "WhatsApp", "Messages")
        val grid = computeVisualGrid(items, columns = 2)

        assertEquals(2, grid.size)

        // Top row
        assertNull(grid[0][0])
        assertEquals("Messages", grid[0][1])

        // Bottom row
        assertEquals("WhatsApp", grid[1][0])
        assertEquals("Phone", grid[1][1])
    }

    @Test
    fun `test 5 items with 3 columns places empty slot on top-left`() {
        val items = listOf("Phone", "WhatsApp", "Messages", "Camera", "Apps")
        val grid = computeVisualGrid(items, columns = 3)

        assertEquals(2, grid.size)

        // Top row: [Spacer, Apps, Camera]
        assertNull(grid[0][0])
        assertEquals("Apps", grid[0][1])
        assertEquals("Camera", grid[0][2])

        // Bottom row: [Messages, WhatsApp, Phone]
        assertEquals("Messages", grid[1][0])
        assertEquals("WhatsApp", grid[1][1])
        assertEquals("Phone", grid[1][2])
    }
}
