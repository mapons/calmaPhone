package org.calmaphone.app.features.settings

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.data.AppDrawerItem
import org.calmaphone.app.core.di.TestDispatcherProvider
import org.calmaphone.app.core.notifications.GlobalNotificationListenerService
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.core.system.SystemSettingsNavigator
import org.calmaphone.app.features.settings.viewmodel.AdminNotificationFilterViewModel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * T-305: the notification filter screen asks for notification access when the filter is switched
 * on without it, says so while it is missing, and hides the WhatsApp rows while Calma WA is on.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminNotificationsSubmenuTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var store: SettingsStore

    private val apps = listOf(
        AppDrawerItem("Shop Offers", "com.example.shop", "Main"),
        AppDrawerItem("WhatsApp", "com.whatsapp", "Main")
    )

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        runBlocking { application.dataStore.edit { it.clear() } }
        store = SettingsStore(application)
        GlobalNotificationListenerService.resetStateForTesting()
    }

    @After
    fun tearDown() {
        GlobalNotificationListenerService.resetStateForTesting()
    }

    private fun show() {
        val viewModel = AdminNotificationFilterViewModel(
            application = application,
            settingsStoreOverride = store,
            dispatchersOverride = TestDispatcherProvider(),
            installedAppsLoader = { apps }
        )
        composeRule.setContent { AdminNotificationsSubmenu(viewModel = viewModel) }
        composeRule.waitForIdle()
    }

    private fun string(id: Int) = application.getString(id)

    @Test
    fun switchingTheFilterOnWithoutAccess_persists_showsTheCard_andOpensNotificationAccess() {
        GlobalNotificationListenerService.isEnabledInSettingsOverride = false
        show()
        composeRule.onAllNodesWithText(string(R.string.admin_notification_filter_no_access_title)).assertCountEquals(0)

        composeRule.onAllNodes(isToggleable()).onFirst().performClick()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText(string(R.string.admin_notification_filter_no_access_title))
                .fetchSemanticsNodes().isNotEmpty()
        }

        assertThat(runBlocking { store.read(SettingsCatalog.NOTIFICATION_FILTER_ENABLED) }).isTrue()
        composeRule.onNodeWithText(string(R.string.admin_notification_filter_no_access_button)).assertExists()
        assertOpensCalmasNotificationAccess()
    }

    @Test
    fun theGrantButton_opensNotificationAccess() {
        GlobalNotificationListenerService.isEnabledInSettingsOverride = false
        runBlocking { store.set(SettingsCatalog.NOTIFICATION_FILTER_ENABLED, true) }
        show()

        composeRule.onNodeWithText(string(R.string.admin_notification_filter_no_access_button)).performClick()
        composeRule.waitForIdle()

        assertOpensCalmasNotificationAccess()
    }

    /** T-214 (P-12): straight to Calma's own switch, not the list of every listener. */
    private fun assertOpensCalmasNotificationAccess() {
        val started = shadowOf(application).nextStartedActivity
        assertThat(started).isNotNull()
        assertThat(started.action).isEqualTo(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        assertThat(started.getStringExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME))
            .isEqualTo(SystemSettingsNavigator.ownNotificationListener(application)!!.flattenToString())
    }

    @Test
    fun withAccessGranted_noCardIsShown() {
        GlobalNotificationListenerService.isEnabledInSettingsOverride = true
        runBlocking { store.set(SettingsCatalog.NOTIFICATION_FILTER_ENABLED, true) }
        show()

        composeRule.onAllNodesWithText(string(R.string.admin_notification_filter_no_access_title)).assertCountEquals(0)
    }

    @Test
    fun whileCalmaWaIsOn_theWhatsAppRowIsHidden_andTheNoteIsShown() {
        GlobalNotificationListenerService.isEnabledInSettingsOverride = true
        runBlocking {
            store.set(SettingsCatalog.NOTIFICATION_FILTER_ENABLED, true)
            store.set(SettingsCatalog.CALMA_WA_ENABLED, true)
        }
        show()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("Shop Offers").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onAllNodesWithText("WhatsApp").assertCountEquals(0)
        composeRule.onNodeWithText(string(R.string.admin_notification_filter_whatsapp_note)).assertExists()
    }

    @Test
    fun whileCalmaWaIsOff_theWhatsAppRowIsListed_andThereIsNoNote() {
        GlobalNotificationListenerService.isEnabledInSettingsOverride = true
        runBlocking {
            store.set(SettingsCatalog.NOTIFICATION_FILTER_ENABLED, true)
            store.set(SettingsCatalog.CALMA_WA_ENABLED, false)
        }
        show()
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("WhatsApp").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onAllNodesWithText(string(R.string.admin_notification_filter_whatsapp_note)).assertCountEquals(0)
    }
}
