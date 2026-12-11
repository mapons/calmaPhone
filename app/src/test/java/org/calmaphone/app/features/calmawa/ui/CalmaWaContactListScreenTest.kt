package org.calmaphone.app.features.calmawa.ui

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.testing.createViewModelViaFactory
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalmaWaContactListScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val application: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun rendersHeaderAndOpenWhatsAppButtonAndSearch() {
        val viewModel: CalmaWaViewModel =
            createViewModelViaFactory(application, CalmaWaViewModel.Factory)

        composeRule.setContent {
            CalmaWaContactListScreen(
                viewModel = viewModel,
                onContactSelected = {},
                onNavigateBack = {}
            )
        }

        val title = application.getString(R.string.home_tile_whatsapp)
        val subtitle = application.getString(R.string.calma_wa_subtitle)
        val openWaBtn = application.getString(R.string.calma_wa_btn_open_whatsapp).uppercase()
        val searchHint = application.getString(R.string.search_contacts_hint)

        composeRule.onNodeWithText(title).assertExists()
        composeRule.onNodeWithText(subtitle).assertExists()
        composeRule.onNodeWithText(openWaBtn).assertExists()
        composeRule.onNodeWithText(searchHint).assertExists()
    }

    @Test
    fun backPressed_triggersNavigateBack() {
        var backCalled = false
        val viewModel: CalmaWaViewModel =
            createViewModelViaFactory(application, CalmaWaViewModel.Factory)

        composeRule.setContent {
            CalmaWaContactListScreen(
                viewModel = viewModel,
                onContactSelected = {},
                onNavigateBack = { backCalled = true }
            )
        }

        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        assertThat(backCalled).isTrue()
    }
}
