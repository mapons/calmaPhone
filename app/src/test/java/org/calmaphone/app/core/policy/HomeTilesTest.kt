package org.calmaphone.app.core.policy

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Tests for the Home grid overflow policy (C-07).
 *
 * The grid used to render every enabled tile at a fixed height with no capacity limit, so the
 * surplus was laid out past the bottom of the screen -- and because rows render bottom-up, the row
 * that disappeared was the one holding the Phone tile.
 */
class HomeTilesTest {

    private fun allFlags(
        phone: Boolean = true,
        calmaWa: Boolean = true,
        sms: Boolean = true,
        camera: Boolean = true,
        gallery: Boolean = true,
        contacts: Boolean = true,
        identity: Boolean = true,
        map: Boolean = true,
        sos: Boolean = true
    ) = HomeTiles.Flags(phone, calmaWa, sms, camera, gallery, contacts, identity, map, sos)

    @Test
    fun `everything stays on the grid when it fits`() {
        val ordered = HomeTiles.orderedKeys(
            allFlags(gallery = false, contacts = false, identity = false, map = false, sos = false),
            favouritePackages = emptyList()
        )
        val split = HomeTiles.split(ordered, columns = 3, drawerEnabled = false)

        assertThat(split.onGrid).isEqualTo(ordered)
        assertThat(split.inDrawer).isEmpty()
        assertThat(split.hasOverflow).isFalse()
    }

    @Test
    fun `the grid never exceeds its capacity`() {
        val ordered = HomeTiles.orderedKeys(
            allFlags(),
            favouritePackages = listOf("com.a", "com.b", "com.c", "com.d")
        )
        for (columns in 2..3) {
            val split = HomeTiles.split(ordered, columns, drawerEnabled = true)
            assertThat(split.onGrid.size).isAtMost(HomeLayout.totalSlots(columns))
        }
    }

    @Test
    fun `Phone survives however many tiles are enabled`() {
        val ordered = HomeTiles.orderedKeys(
            allFlags(),
            favouritePackages = (1..12).map { "com.app$it" }
        )
        for (columns in 2..3) {
            val split = HomeTiles.split(ordered, columns, drawerEnabled = true)
            assertThat(split.onGrid).contains(HomeTiles.PHONE)
        }
    }

    @Test
    fun `SOS is never silently dropped`() {
        // The naive "cap the list" fix would have deleted it: it is appended last.
        val ordered = HomeTiles.orderedKeys(
            allFlags(),
            favouritePackages = (1..12).map { "com.app$it" }
        )
        val split = HomeTiles.split(ordered, columns = 2, drawerEnabled = true)
        assertThat(split.onGrid).contains(HomeTiles.SOS)
    }

    @Test
    fun `the drawer tile appears whenever something overflowed, even if the caregiver disabled it`() {
        val ordered = HomeTiles.orderedKeys(allFlags(), favouritePackages = listOf("com.a", "com.b"))
        val split = HomeTiles.split(ordered, columns = 2, drawerEnabled = false)

        assertThat(split.hasOverflow).isTrue()
        // Otherwise the overflow would be unreachable.
        assertThat(split.onGrid).contains(HomeTiles.APPS_DRAWER)
    }

    @Test
    fun `nothing is lost - every tile is either on the grid or in the drawer`() {
        val ordered = HomeTiles.orderedKeys(
            allFlags(),
            favouritePackages = listOf("com.a", "com.b", "com.c")
        )
        val split = HomeTiles.split(ordered, columns = 2, drawerEnabled = true)

        val accounted = (split.onGrid - HomeTiles.APPS_DRAWER).toSet() + split.inDrawer.toSet()
        assertThat(accounted).isEqualTo(ordered.toSet())
    }

    @Test
    fun `the external dialer standing in for Phone is pinned too`() {
        // With the built-in phone disabled, that tile IS the phone: dropping it would leave the
        // senior unable to call anyone, which is the exact failure this policy exists to prevent.
        val ordered = listOf("dialer_com.oem.phone") +
            HomeTiles.orderedKeys(allFlags(phone = false), favouritePackages = listOf("com.a", "com.b"))
        val split = HomeTiles.split(ordered, columns = 2, drawerEnabled = true)

        assertThat(split.onGrid).contains("dialer_com.oem.phone")
    }

    @Test
    fun `the least important tiles are the ones that move`() {
        val ordered = HomeTiles.orderedKeys(allFlags(), favouritePackages = listOf("com.a"))
        val split = HomeTiles.split(ordered, columns = 2, drawerEnabled = true)

        // Favourites and the last built-ins yield before Messages or Camera do.
        assertThat(split.inDrawer).contains(HomeTiles.appKey("com.a"))
        assertThat(split.onGrid).contains(HomeTiles.SMS)
    }

    @Test
    fun `grid order is preserved for the tiles that stay`() {
        val ordered = HomeTiles.orderedKeys(allFlags(), favouritePackages = listOf("com.a", "com.b"))
        val split = HomeTiles.split(ordered, columns = 3, drawerEnabled = true)

        val kept = split.onGrid - HomeTiles.APPS_DRAWER
        val positions = kept.map { ordered.indexOf(it) }
        assertThat(positions).isInOrder()
    }

    // --- favouriteCapacity: the number the caregiver's app screen advertises ----------------

    @Test
    fun `the advertised favourite capacity is exactly what the grid keeps`() {
        // The configuration the device shipped with: three columns, five built-ins, drawer on.
        val flags = allFlags(calmaWa = false, identity = false, map = false, sos = false)
        val capacity = HomeTiles.favouriteCapacity(flags, columns = 3, drawerEnabled = true)

        val favourites = List(capacity) { "com.app$it" }
        val split = HomeTiles.split(
            HomeTiles.orderedKeys(flags, favourites),
            columns = 3,
            drawerEnabled = true
        )

        assertThat(split.inDrawer).isEmpty()
        assertThat(split.onGrid).containsAtLeastElementsIn(favourites.map { HomeTiles.appKey(it) })
    }

    @Test
    fun `one favourite past the advertised capacity is the one that overflows`() {
        val flags = allFlags(calmaWa = false, identity = false, map = false, sos = false)
        val capacity = HomeTiles.favouriteCapacity(flags, columns = 3, drawerEnabled = true)

        val favourites = List(capacity + 1) { "com.app$it" }
        val split = HomeTiles.split(
            HomeTiles.orderedKeys(flags, favourites),
            columns = 3,
            drawerEnabled = true
        )

        assertThat(split.inDrawer).hasSize(1)
    }

    @Test
    fun `a grid full of built-ins advertises no favourite slots at all`() {
        // Two columns is six slots; eight built-ins plus SOS cannot leave room for an app.
        assertThat(HomeTiles.favouriteCapacity(allFlags(), columns = 2, drawerEnabled = true))
            .isEqualTo(0)
    }

    @Test
    fun `the drawer tile costs a favourite slot`() {
        val flags = allFlags(gallery = false, contacts = false, identity = false, map = false, sos = false)
        val withDrawer = HomeTiles.favouriteCapacity(flags, columns = 3, drawerEnabled = true)
        val withoutDrawer = HomeTiles.favouriteCapacity(flags, columns = 3, drawerEnabled = false)

        assertThat(withoutDrawer - withDrawer).isEqualTo(1)
    }
}
