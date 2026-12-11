package org.calmaphone.app.features.settings

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.theme.CalmaLauncherTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T-303: the Display submenu scrolls, so its last card (the 24-hour clock) is reachable on a short
 * screen at the largest font scale, and its switch rows are [AdminSwitchRow]s.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminDisplaySubmenuTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val toggled24h = mutableListOf<Boolean>()

    @Composable
    private fun Submenu(is24HourFormat: Boolean) {
        val system = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(system.density, FONT_SCALE)) {
            CalmaLauncherTheme {
                // Shorter than the submenu's content: the last card starts below the viewport.
                Box(modifier = Modifier.height(VIEWPORT_DP.dp)) {
                    AdminDisplaySubmenu(
                        is24HourFormat = is24HourFormat,
                        onToggle24Hour = { toggled24h += it },
                        isDarkTheme = true,
                        onToggleDarkTheme = {},
                        isAutoBrightness = false,
                        onToggleAutoBrightness = {},
                        brightnessLevel = 0.5f,
                        onBrightnessChange = {},
                        homeColumns = 2,
                        onHomeColumnsChange = {},
                        onRequestActivationFlow = {}
                    )
                }
            }
        }
    }

    @Test
    fun twentyFourHourRow_canBeScrolledIntoView() {
        composeRule.setContent { Submenu(is24HourFormat = false) }

        composeRule.onNodeWithText(context.getString(R.string.display_24h_title))
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun twentyFourHourRow_isOneSwitchThatTogglesTheSetting() {
        composeRule.setContent { Submenu(is24HourFormat = false) }

        composeRule.onNodeWithText(context.getString(R.string.display_24h_title))
            .performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off))
            .performClick()

        assertThat(toggled24h).containsExactly(true)
    }

    private companion object {
        const val FONT_SCALE = 1.30f
        const val VIEWPORT_DP = 360
    }
}
