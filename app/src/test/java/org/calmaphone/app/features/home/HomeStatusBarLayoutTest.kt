package org.calmaphone.app.features.home

import android.content.Context
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.theme.TouchTarget
import org.calmaphone.app.features.home.components.HomeStatusBar
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T-219: on the owner's phone the settings gear (48dp) and the silence button (64dp) sat in the
 * two top corners at different sizes and heights.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w393dp-h873dp-xxhdpi")
class HomeStatusBarLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `the settings and silence buttons are the same square at the same height`() {
        composeRule.setContent {
            HomeStatusBar(
                batteryPercentage = 68,
                isCharging = true,
                isWifiConnected = true,
                hasCellularCoverage = true,
                cellularSignalLevel = 3,
                timeString = "20:56",
                dateString = "Domingo, 25 de octubre",
                isSilenceActive = false,
                silenceRemainingMinutes = null,
                showSilenceButton = true,
                onNavigateToAdmin = {},
                onSilenceClick = {}
            )
        }

        val gear = composeRule.onNodeWithContentDescription(context.getString(R.string.cd_settings))
            .getUnclippedBoundsInRoot()
        val silence = composeRule.onNodeWithContentDescription(context.getString(R.string.cd_silence_sound))
            .getUnclippedBoundsInRoot()

        assertThat(gear.right - gear.left).isEqualTo(silence.right - silence.left)
        assertThat(gear.bottom - gear.top).isEqualTo(silence.bottom - silence.top)
        assertThat(gear.bottom - gear.top).isAtLeast(TouchTarget.comfortable)
        assertThat(gear.top).isEqualTo(silence.top)
    }
}
