package org.calmaphone.app.core.policy

/**
 * Grid layout configuration for the Home screen: slot counts and occupancy.
 *
 * This pure arithmetic logic lives outside the UI because multiple screens depend on it:
 * - The Home screen renders the grid.
 * - The Admin Apps settings menu needs to know the favorite capacity limit so caregivers
 *   cannot select more favorites than will fit on screen.
 */
object HomeLayout {

    /** Fixed Home screen action buttons: Phone, Messages, and Camera. */
    const val FIXED_SLOTS = 3

    /** More than three rows makes touch targets too short for senior accessibility. */
    const val MAX_ROWS = 3

    val VALID_COLUMNS = 2..3
    const val DEFAULT_COLUMNS = 2

    fun validColumns(columns: Int): Int = columns.coerceIn(VALID_COLUMNS)

    /** Total grid slots available for the given column count. */
    fun totalSlots(columns: Int): Int = validColumns(columns) * MAX_ROWS

    /**
     * How many favorite app slots are available.
     * Subtracts fixed buttons and, if there are non-favorite visible apps, the App Drawer button slot.
     */
    fun maxFavorites(columns: Int, hasDrawer: Boolean, fixedSlots: Int = FIXED_SLOTS): Int {
        val free = totalSlots(columns) - fixedSlots - (if (hasDrawer) 1 else 0)
        return free.coerceAtLeast(0)
    }

    /**
     * Where each item lands on screen, as rows from top to bottom and columns left to right.
     *
     * The grid fills bottom-to-top and right-to-left, so item 0 occupies the bottom-right slot:
     * that is the Phone tile, put closest to the thumb on purpose. A null is an empty slot.
     *
     * C-36: this used to live only inside the composable, and its test re-implemented the same
     * arithmetic to check it against itself -- so the test could never fail on a regression. It is
     * the composable that calls this now.
     */
    fun visualGridIndices(itemCount: Int, columns: Int): List<List<Int?>> {
        val effectiveColumns = validColumns(columns)
        if (itemCount <= 0) return emptyList()

        val numRows = (itemCount + effectiveColumns - 1) / effectiveColumns
        return ((numRows - 1) downTo 0).map { rowFromBottom ->
            val startIndex = rowFromBottom * effectiveColumns
            (0 until effectiveColumns).map { col ->
                val rightOffset = (effectiveColumns - 1) - col
                val itemIndex = startIndex + rightOffset
                if (itemIndex < itemCount) itemIndex else null
            }
        }
    }

    /**
     * Distributes visible apps between the main grid and the secondary App Drawer.
     *
     * Favorites take priority and preserve their order; excess apps overflow to the drawer.
     */
    fun distribute(
        columns: Int,
        visible: List<String>,
        favorites: List<String>,
        fixedSlots: Int = FIXED_SLOTS
    ): AppDistribution {
        val visibleFavorites = favorites.filter { it in visible }.distinct()
        val remainder = visible.filterNot { it in visibleFavorites }

        val quotaWithDrawer = maxFavorites(columns, hasDrawer = true, fixedSlots = fixedSlots)
        val allFitWithoutDrawer = remainder.isEmpty() &&
            visibleFavorites.size <= maxFavorites(columns, hasDrawer = false, fixedSlots = fixedSlots)

        val quota = if (allFitWithoutDrawer) maxFavorites(columns, hasDrawer = false, fixedSlots = fixedSlots) else quotaWithDrawer
        val inGrid = visibleFavorites.take(quota)
        val inDrawer = visibleFavorites.drop(quota) + remainder

        return AppDistribution(inGrid = inGrid, inDrawer = inDrawer)
    }
}

data class AppDistribution(
    /** Favorites occupying dedicated slots on the Home screen, in order. */
    val inGrid: List<String>,
    /** Remaining visible apps accessible via the "All Apps" drawer button. */
    val inDrawer: List<String>
) {
    val hasDrawer: Boolean get() = inDrawer.isNotEmpty()
}
