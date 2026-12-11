package org.calmaphone.app.features.map

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalmaMapScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun rendersTitleSubtitlesAndActionButtons() {
        composeRule.setContent {
            CalmaMapScreen(
                onNavigateBack = {},
                homeAddressOverride = ""
            )
        }

        val mapTitle = context.getString(R.string.home_tile_map)
        val mapSubtitle = context.getString(R.string.map_subtitle)
        val whereAmI = context.getString(R.string.map_where_am_i)
        val howToGetHome = context.getString(R.string.map_how_to_get_home)
        val howToGetHomeSub = context.getString(R.string.map_how_to_get_home_subtitle)

        composeRule.onNodeWithText(mapTitle).assertExists()
        composeRule.onNodeWithText(mapSubtitle).assertExists()
        composeRule.onNodeWithText(whereAmI).assertExists()
        composeRule.onNodeWithText(howToGetHome).assertExists()
        composeRule.onNodeWithText(howToGetHomeSub).assertExists()
    }

    @Test
    fun whereAmIClick_triggersOpenMap() {
        var openMapCalled = false

        composeRule.setContent {
            CalmaMapScreen(
                onNavigateBack = {},
                onOpenMap = { openMapCalled = true }
            )
        }

        val whereAmI = context.getString(R.string.map_where_am_i)
        composeRule.onNodeWithText(whereAmI).performClick()

        assertThat(openMapCalled).isTrue()
    }

    @Test
    fun howDoIGetHomeClick_whenAddressNotConfigured_showsAddressNotSetDialog() {
        var navigateHomeCalled = false

        composeRule.setContent {
            CalmaMapScreen(
                onNavigateBack = {},
                homeAddressOverride = "   ",
                onNavigateHome = { _, _ -> navigateHomeCalled = true }
            )
        }

        val howToGetHome = context.getString(R.string.map_how_to_get_home)
        composeRule.onNodeWithText(howToGetHome).performClick()

        assertThat(navigateHomeCalled).isFalse()

        val alertTitle = context.getString(R.string.map_address_not_set)
        val alertExplanation = context.getString(R.string.map_address_not_set_explanation)
        val understood = context.getString(R.string.common_understood)

        composeRule.onNodeWithText(alertTitle).assertExists()
        composeRule.onNodeWithText(alertExplanation).assertExists()

        // Clicking Got It / Understood dismisses the dialog
        composeRule.onNodeWithText(understood, ignoreCase = true).performClick()
        composeRule.onNodeWithText(alertTitle).assertDoesNotExist()
    }

    @Test
    fun howDoIGetHomeClick_whenAddressConfigured_triggersNavigationWithAddress() {
        var destinationAddress: String? = null
        val configuredAddress = "Calle Mayor 10, Madrid"

        composeRule.setContent {
            CalmaMapScreen(
                onNavigateBack = {},
                homeAddressOverride = configuredAddress,
                onNavigateHome = { _, addr -> destinationAddress = addr }
            )
        }

        composeRule.onNodeWithText(configuredAddress.take(24)).assertExists()

        val howToGetHome = context.getString(R.string.map_how_to_get_home)
        composeRule.onNodeWithText(howToGetHome).performClick()

        assertThat(destinationAddress).isEqualTo(configuredAddress)
    }

    @Test
    fun backPressed_triggersNavigateBack() {
        var navigatedBack = false

        composeRule.setContent {
            CalmaMapScreen(
                onNavigateBack = { navigatedBack = true }
            )
        }

        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        assertThat(navigatedBack).isTrue()
    }
}
