package org.calmaphone.app.features.settings.phone

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.admin.PinSecurityManager
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.features.settings.viewmodel.AdminPhoneViewModel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T-310: the "Phone and contacts" screen shows its settings and writes them through its ViewModel. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminPhoneSubmenuTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var pinManager: PinSecurityManager

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        runBlocking { application.dataStore.edit { it.clear() } }
        pinManager = PinSecurityManager(application)
    }

    @After
    fun tearDown() {
        runBlocking { application.dataStore.edit { it.clear() } }
    }

    private fun show() {
        val viewModel = AdminPhoneViewModel(application, pinManagerOverride = pinManager)
        composeRule.setContent { AdminPhoneSubmenu(viewModel = viewModel) }
    }

    /** The ViewModel writes on the IO dispatcher, so the stored value shows up a moment after the click. */
    private fun awaitTrue(read: suspend () -> Boolean) {
        composeRule.waitUntil(timeoutMillis = 5_000) { runBlocking { read() } }
        assertThat(runBlocking { read() }).isTrue()
    }

    @Test
    fun rendersEveryCardOfTheScreen() {
        show()

        listOf(
            R.string.integrated_phone_title,
            R.string.integrated_incall_title,
            R.string.integrated_contacts_title,
            R.string.phone_config_favourites_only,
            R.string.phone_config_keypad,
            R.string.contacts_allow_add_title,
            R.string.contacts_manage_action,
            R.string.sound_auto_handsfree_title,
            R.string.sound_user_handsfree_title,
            R.string.call_filter_title
        ).forEach { id ->
            composeRule.onNodeWithText(application.getString(id)).performScrollTo().assertExists()
        }
    }

    @Test
    fun togglingOnlyFavourites_writesTheSetting() {
        show()

        composeRule.onNodeWithText(application.getString(R.string.phone_config_favourites_only))
            .performScrollTo()
            .performClick()

        awaitTrue { pinManager.isOnlyFavoritesEnabled.first() }
    }

    @Test
    fun togglingKeypadAndAddContact_writeTheirSettings() {
        show()

        composeRule.onNodeWithText(application.getString(R.string.phone_config_keypad))
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText(application.getString(R.string.contacts_allow_add_title))
            .performScrollTo()
            .performClick()

        awaitTrue { pinManager.isKeypadDialEnabled.first() }
        awaitTrue { pinManager.isAddContactEnabled.first() }
    }
}
