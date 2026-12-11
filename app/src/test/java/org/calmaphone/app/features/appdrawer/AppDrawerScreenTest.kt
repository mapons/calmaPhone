package org.calmaphone.app.features.appdrawer

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.data.AppDrawerItem
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppDrawerScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun appDrawer_emptyState_showsTitleAndEmptyMessage() {
        composeRule.setContent {
            AppDrawerScreen(
                onNavigateBack = {},
                appsOverride = emptyList()
            )
        }

        val title = context.getString(R.string.all_apps)
        val emptyMessage = context.getString(R.string.app_drawer_empty)

        composeRule.onNodeWithText(title).assertExists()
        composeRule.onNodeWithText(emptyMessage).assertExists()
    }

    @Test
    fun appDrawer_withApps_rendersAppLabels() {
        val testApps = listOf(
            AppDrawerItem(label = "Calculator", packageName = "com.android.calculator2", activityName = "CalcActivity"),
            AppDrawerItem(label = "Clock", packageName = "com.android.deskclock", activityName = "DeskClock")
        )

        composeRule.setContent {
            AppDrawerScreen(
                onNavigateBack = {},
                appsOverride = testApps
            )
        }

        composeRule.onNodeWithText("Calculator").assertExists()
        composeRule.onNodeWithText("Clock").assertExists()
    }

    @Test
    fun appDrawer_backPress_invokesOnNavigateBack() {
        var backPressed = false
        composeRule.setContent {
            AppDrawerScreen(
                onNavigateBack = { backPressed = true },
                appsOverride = emptyList()
            )
        }

        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        assertThat(backPressed).isTrue()
    }
}
