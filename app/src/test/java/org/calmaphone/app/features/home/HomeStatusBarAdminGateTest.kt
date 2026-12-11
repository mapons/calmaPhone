package org.calmaphone.app.features.home

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import org.calmaphone.app.features.home.components.HomeStatusBar
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * L-02: the admin gear needs a sustained press, not a tap.
 *
 * CLAUDE.md has always specified a 1.5 s gate on it, and the control shipped as a plain
 * `clickable`. It is a 46dp target on the senior's Home screen and it leads to the PIN prompt,
 * which is where a confused user starts guessing -- spending the lockout attempts and ending up
 * shut out of a phone that was working perfectly.
 *
 * The gate itself is covered by `LongPressGateTest`; this asserts the Home screen actually uses
 * it, which is the part that was missing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeStatusBarAdminGateTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setStatusBar(onNavigateToAdmin: () -> Unit) {
        composeRule.setContent {
            HomeStatusBar(
                batteryPercentage = 80,
                isCharging = false,
                isWifiConnected = true,
                hasCellularCoverage = true,
                cellularSignalLevel = 3,
                timeString = "10:30",
                dateString = "Monday 8",
                isSilenceActive = false,
                silenceRemainingMinutes = null,
                showSilenceButton = false,
                onNavigateToAdmin = onNavigateToAdmin,
                onSilenceClick = {}
            )
        }
    }

    // X-11 moved the label to resources; Robolectric renders the default (English) catalogue.
    private fun gear() = composeRule.onNodeWithContentDescription("Settings")

    @Test
    fun aTapOnTheGearDoesNotOpenAdmin() {
        var navigations = 0
        setStatusBar { navigations++ }

        composeRule.mainClock.autoAdvance = false
        gear().performTouchInput {
            down(center)
            up()
        }
        composeRule.mainClock.advanceTimeBy(5_000)
        composeRule.waitForIdle()

        assertThat(navigations).isEqualTo(0)
    }

    @Test
    fun holdingTheGearOpensAdmin() {
        var navigations = 0
        setStatusBar { navigations++ }

        composeRule.mainClock.autoAdvance = false
        gear().performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(1_700)
        composeRule.waitForIdle()
        gear().performTouchInput { up() }
        composeRule.waitForIdle()

        assertThat(navigations).isEqualTo(1)
    }
}
