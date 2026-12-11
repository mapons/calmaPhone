package org.calmaphone.app.features.settings.emergency

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.data.EmergencyContact
import org.calmaphone.app.core.di.TestDispatcherProvider
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.features.settings.viewmodel.AdminEmergencyViewModel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T-311: what the caregiver sees and does on the "Emergencia" screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminEmergencySubmenuTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var store: SettingsStore

    private val maria = EmergencyContact("Maria", "Daughter", "600111222")

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        runBlocking { application.dataStore.edit { it.clear() } }
        store = SettingsStore(application)
    }

    private fun string(id: Int, vararg args: Any) = application.getString(id, *args)

    private fun show() {
        val viewModel = AdminEmergencyViewModel(
            application = application,
            settingsStoreOverride = store,
            dispatchersOverride = TestDispatcherProvider()
        )
        composeRule.setContent { AdminEmergencySubmenu(viewModel = viewModel) }
        composeRule.waitForIdle()
    }

    private fun storedContacts() =
        EmergencyContact.listFromJson(runBlocking { store.read(SettingsCatalog.USER_IDENTITY_CONTACTS) })

    @Test
    fun withAContact_theSosLineSaysWhoItCalls() {
        runBlocking { store.set(SettingsCatalog.USER_IDENTITY_CONTACTS, EmergencyContact.listToJson(listOf(maria))) }
        show()

        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText(string(R.string.emergency_sos_calls, "Maria"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText(string(R.string.emergency_sos_needs_contact)).assertCountEquals(0)
        composeRule.onNodeWithText(string(R.string.emergency_contact_sos_badge)).assertExists()
    }

    @Test
    fun withoutContacts_theSosLineAsksForOne_andTheListIsEmpty() {
        show()

        composeRule.onNodeWithText(string(R.string.emergency_sos_needs_contact)).assertExists()
        composeRule.onNodeWithText(string(R.string.contacts_emergency_empty)).assertExists()
        composeRule.onNodeWithText(string(R.string.contacts_emergency_header, 0)).assertExists()
    }

    @Test
    fun withTheSwitchOff_noSosLineIsShown() {
        runBlocking {
            store.set(SettingsCatalog.SOS_BUTTON_ENABLED, false)
            store.set(SettingsCatalog.USER_IDENTITY_CONTACTS, EmergencyContact.listToJson(listOf(maria)))
        }
        show()

        composeRule.onAllNodesWithText(string(R.string.emergency_sos_calls, "Maria")).assertCountEquals(0)
        composeRule.onAllNodesWithText(string(R.string.emergency_sos_needs_contact)).assertCountEquals(0)
        composeRule.onAllNodesWithText(string(R.string.emergency_contact_sos_badge)).assertCountEquals(0)
    }

    @Test
    fun theSosToggle_writesTheSetting() {
        show()
        assertThat(runBlocking { store.read(SettingsCatalog.SOS_BUTTON_ENABLED) }).isTrue()

        // The SOS row is the first switch of the screen.
        composeRule.onAllNodes(isToggleable()).onFirst().performClick()
        composeRule.waitUntil(5000) { !runBlocking { store.read(SettingsCatalog.SOS_BUTTON_ENABLED) } }

        assertThat(runBlocking { store.read(SettingsCatalog.SOS_BUTTON_ENABLED) }).isFalse()
    }

    @Test
    fun manualEntry_withoutNameAndPhone_showsTheErrorAndStoresNothing() {
        show()

        composeRule.onNodeWithText(string(R.string.emergency_add_manually)).performScrollTo().performClick()
        composeRule.onNodeWithText(string(R.string.common_add)).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(string(R.string.identity_error_fill_name_and_phone)).assertExists()
        assertThat(storedContacts()).isEmpty()
    }

    @Test
    fun manualEntry_withNameAndPhone_addsTheContact_withTheDefaultRelationship() {
        show()

        composeRule.onNodeWithText(string(R.string.emergency_add_manually)).performScrollTo().performClick()
        composeRule.onNode(hasSetTextAction() and hasText(string(R.string.identity_config_contact_name_hint)))
            .performTextInput("Carmen")
        composeRule.onNode(hasSetTextAction() and hasText(string(R.string.field_phone)))
            .performTextInput("600555666")
        composeRule.onNodeWithText(string(R.string.common_add)).performClick()
        composeRule.waitUntil(5000) { storedContacts().isNotEmpty() }

        assertThat(storedContacts()).containsExactly(
            EmergencyContact("Carmen", string(R.string.identity_default_relationship), "600555666")
        )
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText(string(R.string.emergency_sos_calls, "Carmen"))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun theIdentityFields_areSavedWithTheButton_notPerKeystroke() {
        show()

        composeRule.onNode(hasSetTextAction() and hasText(string(R.string.identity_config_full_name)))
            .performScrollTo()
            .performTextInput("Ana Lopez")
        composeRule.waitForIdle()
        assertThat(runBlocking { store.read(SettingsCatalog.USER_IDENTITY_NAME) }).isEmpty()

        composeRule.onNodeWithText(string(R.string.common_save)).performScrollTo().performClick()
        composeRule.waitUntil(5000) { runBlocking { store.read(SettingsCatalog.USER_IDENTITY_NAME) } == "Ana Lopez" }

        assertThat(runBlocking { store.read(SettingsCatalog.USER_IDENTITY_NAME) }).isEqualTo("Ana Lopez")
    }

    @Test
    fun calmaMapLine_showsTheHomeAddress_orSaysThereIsNone() {
        show()
        composeRule.onNodeWithText(string(R.string.map_config_no_home_address)).performScrollTo().assertExists()
    }

    @Test
    fun calmaMapLine_showsTheStoredAddress() {
        runBlocking { store.set(SettingsCatalog.USER_IDENTITY_ADDRESS, "Calle Mayor 1") }
        show()

        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText("Calle Mayor 1").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText(string(R.string.map_config_no_home_address)).assertCountEquals(0)
    }
}
