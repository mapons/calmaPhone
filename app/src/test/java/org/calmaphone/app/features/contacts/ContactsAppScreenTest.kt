package org.calmaphone.app.features.contacts

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.R
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ContactsAppScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val app: CalmaLauncherApp
        get() = context.applicationContext as CalmaLauncherApp

    @Before
    fun setUp() {
        // S-14: an empty list only reads "no contacts" when the app may read contacts.
        org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).grantPermissions(android.Manifest.permission.READ_CONTACTS)
        runBlocking {
            app.container.pinSecurityManager.setAddContactEnabled(false)
            app.container.pinSecurityManager.setCalmaWaVideoCallsEnabled(true)
        }
    }

    @Test
    fun contactsEmpty_displaysTitleAndNoContactsMessage() {
        composeRule.setContent {
            ContactsAppScreen(onNavigateBack = {})
        }

        val title = context.getString(R.string.home_tile_contacts)
        composeRule.onNodeWithText(title).assertExists()

        val noContactsText = context.getString(R.string.no_contacts_found)
        composeRule.onNodeWithText(noContactsText).assertExists()
    }

    @Test
    fun addContactButton_hiddenWhenNotAllowed() {
        runBlocking {
            app.container.pinSecurityManager.setAddContactEnabled(false)
        }

        composeRule.setContent {
            ContactsAppScreen(onNavigateBack = {})
        }

        val addText = context.getString(R.string.contacts_add_action)
        composeRule.onNodeWithText(addText).assertDoesNotExist()
    }

    @Test
    fun addContactButton_visibleWhenAllowed() {
        runBlocking {
            app.container.pinSecurityManager.setAddContactEnabled(true)
        }

        composeRule.setContent {
            ContactsAppScreen(onNavigateBack = {})
        }

        val addText = context.getString(R.string.contacts_add_action)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(addText).assertExists()
    }

    @Test
    fun addContactButton_opensAddContactDialog() {
        runBlocking {
            app.container.pinSecurityManager.setAddContactEnabled(true)
        }

        composeRule.setContent {
            ContactsAppScreen(onNavigateBack = {})
        }

        val addText = context.getString(R.string.contacts_add_action)
        composeRule.onNodeWithText(addText).performClick()

        val dialogTitle = context.getString(R.string.add_contact_dialog_title)
        composeRule.onNodeWithText(dialogTitle).assertExists()
    }

    @Test
    fun withoutContactsPermission_asksForFamilyHelp() {
        org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
            .denyPermissions(android.Manifest.permission.READ_CONTACTS)
        composeRule.setContent {
            ContactsAppScreen(onNavigateBack = {})
        }
        composeRule.onNodeWithText(context.getString(R.string.permission_missing_ask_family)).assertExists()
    }
}
