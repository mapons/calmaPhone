package org.calmaphone.app.core.policy

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Unit tests for [HomeLayout].
 */
class HomeLayoutTest {

    @Test
    fun `columns out of range are clamped`() {
        assertThat(HomeLayout.validColumns(1)).isEqualTo(2)
        assertThat(HomeLayout.validColumns(9)).isEqualTo(3)
        assertThat(HomeLayout.validColumns(3)).isEqualTo(3)
    }

    @Test
    fun `favorites quota discounts fixed buttons and drawer`() {
        // 2 cols x 3 rows = 6 slots - 3 fixed - 1 drawer = 2
        assertThat(HomeLayout.maxFavorites(columns = 2, hasDrawer = true)).isEqualTo(2)
        assertThat(HomeLayout.maxFavorites(columns = 2, hasDrawer = false)).isEqualTo(3)
        // 3 cols x 3 rows = 9 slots - 3 fixed - 1 drawer = 5
        assertThat(HomeLayout.maxFavorites(columns = 3, hasDrawer = true)).isEqualTo(5)
    }

    @Test
    fun `without visible apps nothing to distribute`() {
        val distribution = HomeLayout.distribute(columns = 2, visible = emptyList(), favorites = emptyList())

        assertThat(distribution.inGrid).isEmpty()
        assertThat(distribution.hasDrawer).isFalse()
    }

    @Test
    fun `if all fit on grid no drawer slot is reserved`() {
        val visible = listOf("a", "b", "c")

        val distribution = HomeLayout.distribute(columns = 2, visible = visible, favorites = visible)

        assertThat(distribution.inGrid).containsExactly("a", "b", "c").inOrder()
        assertThat(distribution.hasDrawer).isFalse()
    }

    @Test
    fun `favorites exceeding capacity overflow to drawer`() {
        val visible = listOf("a", "b", "c", "d", "e")

        val distribution = HomeLayout.distribute(columns = 2, visible = visible, favorites = visible)

        assertThat(distribution.inGrid).containsExactly("a", "b").inOrder()
        assertThat(distribution.inDrawer).containsExactly("c", "d", "e")
    }

    @Test
    fun `favorite that is no longer visible does not occupy slot`() {
        val distribution = HomeLayout.distribute(
            columns = 3,
            visible = listOf("a"),
            favorites = listOf("uninstalled", "a")
        )

        assertThat(distribution.inGrid).containsExactly("a")
        assertThat(distribution.inDrawer).isEmpty()
    }

    @Test
    fun `visible non favorites go to drawer`() {
        val distribution = HomeLayout.distribute(
            columns = 3,
            visible = listOf("a", "b", "c"),
            favorites = listOf("a")
        )

        assertThat(distribution.inGrid).containsExactly("a")
        assertThat(distribution.inDrawer).containsExactly("b", "c")
    }
}
