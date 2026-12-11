package org.calmaphone.app.features.home

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
 * T-304: the silence button is icon-only on a fixed 64 dp target. The remaining minutes are
 * shown under the date whenever silence is active, whether or not the button is visible.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeStatusBarSilenceButtonTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun idleState_isIconOnly_withExact64dpTarget_andClickInvokesCallback() {
        var clicked = false

        composeRule.setContent {
            HomeStatusBar(
                batteryPercentage = 85,
                isCharging = false,
                isWifiConnected = true,
                hasCellularCoverage = true,
                cellularSignalLevel = 4,
                timeString = "12:00",
                dateString = "Wednesday 1",
                isSilenceActive = false,
                silenceRemainingMinutes = null,
                showSilenceButton = true,
                onNavigateToAdmin = {},
                onSilenceClick = { clicked = true }
            )
        }

        val buttonNode = composeRule.onNodeWithContentDescription(context.getString(R.string.cd_silence_sound))
        buttonNode.assertExists()
        buttonNode.assertWidthIsEqualTo(TouchTarget.comfortable)
        buttonNode.assertHeightIsEqualTo(TouchTarget.comfortable)

        // No countdown while silence is off
        composeRule.onNodeWithText(context.getString(R.string.home_silence_remaining, 25)).assertDoesNotExist()

        buttonNode.performClick()
        assertThat(clicked).isTrue()
    }

    @Test
    fun activeStateWithCountdown_isIconOnly_showsCountdownUnderDate_andClickInvokesCallback() {
        var clicked = false

        composeRule.setContent {
            HomeStatusBar(
                batteryPercentage = 85,
                isCharging = false,
                isWifiConnected = true,
                hasCellularCoverage = true,
                cellularSignalLevel = 4,
                timeString = "12:00",
                dateString = "Wednesday 1",
                isSilenceActive = true,
                silenceRemainingMinutes = 25,
                showSilenceButton = true,
                onNavigateToAdmin = {},
                onSilenceClick = { clicked = true }
            )
        }

        val buttonNode = composeRule.onNodeWithContentDescription(context.getString(R.string.cd_sound_silenced))
        buttonNode.assertExists()
        buttonNode.assertWidthIsEqualTo(TouchTarget.comfortable)
        buttonNode.assertHeightIsEqualTo(TouchTarget.comfortable)

        composeRule.onNodeWithText(context.getString(R.string.home_silence_remaining, 25)).assertExists()

        buttonNode.performClick()
        assertThat(clicked).isTrue()
    }

    @Test
    fun activeStateWithoutMinutes_hasNoCountdown() {
        composeRule.setContent {
            HomeStatusBar(
                batteryPercentage = 85,
                isCharging = false,
                isWifiConnected = true,
                hasCellularCoverage = true,
                cellularSignalLevel = 4,
                timeString = "12:00",
                dateString = "Wednesday 1",
                isSilenceActive = true,
                silenceRemainingMinutes = null,
                showSilenceButton = true,
                onNavigateToAdmin = {},
                onSilenceClick = {}
            )
        }

        composeRule.onNodeWithContentDescription(context.getString(R.string.cd_sound_silenced)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.home_silence_remaining, 25)).assertDoesNotExist()
    }

    @Test
    fun liveCountdownUpdate_updatesCountdownTextDynamically() {
        var minutes by mutableStateOf<Int?>(25)

        composeRule.setContent {
            HomeStatusBar(
                batteryPercentage = 85,
                isCharging = false,
                isWifiConnected = true,
                hasCellularCoverage = true,
                cellularSignalLevel = 4,
                timeString = "12:00",
                dateString = "Wednesday 1",
                isSilenceActive = true,
                silenceRemainingMinutes = minutes,
                showSilenceButton = true,
                onNavigateToAdmin = {},
                onSilenceClick = {}
            )
        }

        val label25 = context.getString(R.string.home_silence_remaining, 25)
        composeRule.onNodeWithText(label25).assertExists()

        minutes = 10
        val label10 = context.getString(R.string.home_silence_remaining, 10)
        composeRule.onNodeWithText(label10).assertExists()
        composeRule.onNodeWithText(label25).assertDoesNotExist()
    }

    @Test
    fun hiddenWhenCaregiverDisablesSilenceButton_buttonGoneAndCountdownStillShown() {
        composeRule.setContent {
            HomeStatusBar(
                batteryPercentage = 85,
                isCharging = false,
                isWifiConnected = true,
                hasCellularCoverage = true,
                cellularSignalLevel = 4,
                timeString = "12:00",
                dateString = "Wednesday 1",
                isSilenceActive = true,
                silenceRemainingMinutes = 25,
                showSilenceButton = false,
                onNavigateToAdmin = {},
                onSilenceClick = {}
            )
        }

        composeRule.onNodeWithContentDescription(context.getString(R.string.cd_sound_silenced)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.cd_silence_sound)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.home_silence_remaining, 25)).assertExists()
    }
}
