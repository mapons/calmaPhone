package org.calmaphone.app.features.settings.messaging

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.policy.Distribution
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.features.settings.viewmodel.AdminMessagingViewModel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T-312: what the caregiver sees and does on the "Mensajes y WhatsApp" screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminMessagingSubmenuTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var store: SettingsStore

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        runBlocking { application.dataStore.edit { it.clear() } }
        store = SettingsStore(application)
    }

    private fun string(id: Int) = application.getString(id)

    /** [smsSupported] null shows the screen with the flavor's own flag, as production does. */
    private fun show(smsSupported: Boolean? = null) {
        val viewModel = AdminMessagingViewModel(application = application, settingsStoreOverride = store)
        composeRule.setContent {
            if (smsSupported == null) {
                AdminMessagingSubmenu(viewModel = viewModel)
            } else {
                AdminMessagingSubmenu(smsSupported = smsSupported, viewModel = viewModel)
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun theSmsCard_followsTheFlavorFlag() {
        show()

        val sms = composeRule.onAllNodesWithText(string(R.string.integrated_sms_title))
        if (Distribution.SMS_FEATURE_SUPPORTED) {
            sms.assertCountEquals(1)
        } else {
            // The Play flavor does not ship the SMS app, so it must not offer it.
            sms.assertCountEquals(0)
        }
    }

    @Test
    fun withSmsSupported_theSmsCardIsShown() {
        show(smsSupported = true)

        composeRule.onNodeWithText(string(R.string.integrated_sms_title)).assertExists()
    }

    @Test
    fun withoutSmsSupport_theSmsCardIsHidden() {
        show(smsSupported = false)

        composeRule.onAllNodesWithText(string(R.string.integrated_sms_title)).assertCountEquals(0)
    }

    @Test
    fun calmaWaCard_callSwitches_andTheAutoHangUpNoteAreShown() {
        show(smsSupported = false)

        composeRule.onNodeWithText(string(R.string.integrated_calmawa_title)).assertExists()
        composeRule.onNodeWithText(string(R.string.calmawa_config_videocalls_title)).assertExists()
        composeRule.onNodeWithText(string(R.string.calmawa_config_audiocalls_title)).assertExists()
        composeRule.onNodeWithText(string(R.string.calmawa_config_autohangup_header))
            .performScrollTo().assertExists()
        composeRule.onNodeWithText(string(R.string.calmawa_config_autohangup_explanation))
            .performScrollTo().assertExists()
    }

    @Test
    fun theVideoCallSwitch_writesTheSetting() {
        show(smsSupported = false)
        assertThat(runBlocking { store.read(SettingsCatalog.CALMA_WA_VIDEO_CALLS_ENABLED) }).isTrue()

        composeRule.onNodeWithText(string(R.string.calmawa_config_videocalls_title)).performScrollTo().performClick()
        composeRule.waitUntil(5000) { !runBlocking { store.read(SettingsCatalog.CALMA_WA_VIDEO_CALLS_ENABLED) } }

        assertThat(runBlocking { store.read(SettingsCatalog.CALMA_WA_VIDEO_CALLS_ENABLED) }).isFalse()
        assertThat(runBlocking { store.read(SettingsCatalog.CALMA_WA_AUDIO_CALLS_ENABLED) }).isFalse()
    }

    @Test
    fun theAudioCallSwitch_writesTheSetting() {
        show(smsSupported = false)
        assertThat(runBlocking { store.read(SettingsCatalog.CALMA_WA_AUDIO_CALLS_ENABLED) }).isFalse()

        composeRule.onNodeWithText(string(R.string.calmawa_config_audiocalls_title)).performScrollTo().performClick()
        composeRule.waitUntil(5000) { runBlocking { store.read(SettingsCatalog.CALMA_WA_AUDIO_CALLS_ENABLED) } }

        assertThat(runBlocking { store.read(SettingsCatalog.CALMA_WA_AUDIO_CALLS_ENABLED) }).isTrue()
        assertThat(runBlocking { store.read(SettingsCatalog.CALMA_WA_VIDEO_CALLS_ENABLED) }).isTrue()
    }

    @Test
    fun theTitle_isAStringResource() {
        assertThat(application.getString(R.string.messaging_submenu_title)).isNotEmpty()
    }
}
