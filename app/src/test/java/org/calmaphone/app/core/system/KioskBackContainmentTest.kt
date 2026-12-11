package org.calmaphone.app.core.system

import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * T-01: Back under predictive back (targetSdk 36).
 *
 * The dispatcher's fallback is what the framework runs when no callback is enabled: with
 * predictive back that is the system's own back-to-home, which for a kiosk is the one outcome
 * that must never happen. Every case below therefore asserts on the fallback as much as on who
 * handled the press.
 */
class KioskBackContainmentTest {

    private var systemBackToHome = 0
    private val dispatcher = OnBackPressedDispatcher { systemBackToHome++ }

    private class ScreenCallback(enabled: Boolean) : OnBackPressedCallback(enabled) {
        var handled = 0
        override fun handleOnBackPressed() {
            handled++
        }
    }

    @Test
    fun `with the floor installed the dispatcher is always armed`() {
        assertThat(dispatcher.hasEnabledCallbacks()).isFalse()

        KioskBackContainment.install(dispatcher)

        assertThat(dispatcher.hasEnabledCallbacks()).isTrue()
    }

    @Test
    fun `back with no screen opinion is swallowed, never handed to the system`() {
        val floor = KioskBackContainment.install(dispatcher)

        repeat(3) { dispatcher.onBackPressed() }

        assertThat(floor.swallowedCount).isEqualTo(3)
        assertThat(systemBackToHome).isEqualTo(0)
    }

    @Test
    fun `a screen registered later outranks the floor`() {
        val floor = KioskBackContainment.install(dispatcher)
        val screen = ScreenCallback(enabled = true)
        dispatcher.addCallback(screen)

        dispatcher.onBackPressed()

        assertThat(screen.handled).isEqualTo(1)
        assertThat(floor.swallowedCount).isEqualTo(0)
        assertThat(systemBackToHome).isEqualTo(0)
    }

    @Test
    fun `a screen that disables itself hands back to the floor, not to the system`() {
        val floor = KioskBackContainment.install(dispatcher)
        val screen = ScreenCallback(enabled = true)
        dispatcher.addCallback(screen)

        screen.isEnabled = false
        dispatcher.onBackPressed()

        assertThat(screen.handled).isEqualTo(0)
        assertThat(floor.swallowedCount).isEqualTo(1)
        assertThat(systemBackToHome).isEqualTo(0)
    }

    @Test
    fun `a screen that leaves the composition hands back to the floor`() {
        val floor = KioskBackContainment.install(dispatcher)
        val screen = ScreenCallback(enabled = true)
        dispatcher.addCallback(screen)
        dispatcher.onBackPressed()

        screen.remove()
        dispatcher.onBackPressed()

        assertThat(screen.handled).isEqualTo(1)
        assertThat(floor.swallowedCount).isEqualTo(1)
        assertThat(dispatcher.hasEnabledCallbacks()).isTrue()
        assertThat(systemBackToHome).isEqualTo(0)
    }

    @Test
    fun `nested screens unwind one at a time and the floor is always last`() {
        val floor = KioskBackContainment.install(dispatcher)
        val submenu = ScreenCallback(enabled = true)
        val dialog = ScreenCallback(enabled = true)
        dispatcher.addCallback(submenu)
        dispatcher.addCallback(dialog)

        dispatcher.onBackPressed()
        dialog.isEnabled = false
        dispatcher.onBackPressed()
        submenu.isEnabled = false
        dispatcher.onBackPressed()

        assertThat(dialog.handled).isEqualTo(1)
        assertThat(submenu.handled).isEqualTo(1)
        assertThat(floor.swallowedCount).isEqualTo(1)
        assertThat(systemBackToHome).isEqualTo(0)
    }

    @Test
    fun `without the floor an unhandled back would reach the system`() {
        // The control case: this is the undefined state the floor exists to prevent.
        val screen = ScreenCallback(enabled = false)
        dispatcher.addCallback(screen)

        dispatcher.onBackPressed()

        assertThat(systemBackToHome).isEqualTo(1)
    }
}
