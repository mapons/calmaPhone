package org.calmaphone.app.features.calmawa.ui

import android.Manifest
import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.R
import org.calmaphone.app.core.telephony.model.ActiveCallState
import org.calmaphone.app.features.calmawa.model.WhatsAppContact
import org.calmaphone.app.testing.createViewModelViaFactory
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalmaWaContactDetailScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val application: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun contactNotFound_rendersNotFoundMessage() {
        val viewModel: CalmaWaViewModel =
            createViewModelViaFactory(application, CalmaWaViewModel.Factory)

        composeRule.setContent {
            CalmaWaContactDetailScreen(
                contactId = "non_existent_id",
                viewModel = viewModel,
                contactOverride = null
            )
        }

        val notFoundText = application.getString(R.string.calma_wa_contact_not_found)
        composeRule.onNodeWithText(notFoundText).assertExists()
    }

    @Test
    fun contactFound_rendersNamePhoneAndButtons() {
        val viewModel: CalmaWaViewModel =
            createViewModelViaFactory(application, CalmaWaViewModel.Factory)
        val contact = WhatsAppContact(
            contactId = "101",
            name = "Maria Perez",
            phoneNumber = "+34611223344",
            phoneE164 = "34611223344",
            isStarred = true
        )

        composeRule.setContent {
            CalmaWaContactDetailScreen(
                contactId = "101",
                viewModel = viewModel,
                contactOverride = contact,
                isVideoCallsOverride = true,
                isAudioCallsOverride = false
            )
        }

        val chatBtn = application.getString(R.string.calma_wa_btn_chat).uppercase()
        val recordBtn = application.getString(R.string.calma_wa_btn_record_audio).uppercase()
        val videoBtn = application.getString(R.string.calma_wa_btn_videocall).uppercase()
        val voiceBtn = application.getString(R.string.calma_wa_btn_voicecall).uppercase()

        composeRule.onNodeWithText("Maria Perez").assertExists()
        composeRule.onNodeWithText("+34611223344").assertExists()
        composeRule.onNodeWithText(chatBtn).assertExists()
        composeRule.onNodeWithText(recordBtn).assertExists()
        composeRule.onNodeWithText(videoBtn).assertExists()
        composeRule.onNodeWithText(voiceBtn).assertDoesNotExist()
    }

    @Test
    fun audioCallsEnabled_rendersVoiceCallButton() {
        val viewModel: CalmaWaViewModel =
            createViewModelViaFactory(application, CalmaWaViewModel.Factory)
        val contact = WhatsAppContact(
            contactId = "102",
            name = "Carlos Gomez",
            phoneNumber = "+34655443322",
            phoneE164 = "34655443322",
            isStarred = false
        )

        composeRule.setContent {
            CalmaWaContactDetailScreen(
                contactId = "102",
                viewModel = viewModel,
                contactOverride = contact,
                isVideoCallsOverride = false,
                isAudioCallsOverride = true
            )
        }

        val videoBtn = application.getString(R.string.calma_wa_btn_videocall).uppercase()
        val voiceBtn = application.getString(R.string.calma_wa_btn_voicecall).uppercase()

        composeRule.onNodeWithText(voiceBtn).assertExists()
        composeRule.onNodeWithText(videoBtn).assertDoesNotExist()
    }

    @Test
    fun backPressed_triggersNavigateBack() {
        var backCalled = false
        val viewModel: CalmaWaViewModel =
            createViewModelViaFactory(application, CalmaWaViewModel.Factory)
        val contact = WhatsAppContact(
            contactId = "103",
            name = "Rosa",
            phoneNumber = "600000000",
            phoneE164 = "34600000000"
        )

        composeRule.setContent {
            CalmaWaContactDetailScreen(
                contactId = "103",
                viewModel = viewModel,
                contactOverride = contact,
                onNavigateBack = { backCalled = true }
            )
        }

        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        assertThat(backCalled).isTrue()
    }

    /**
     * T-220 (owner's rule): leaving the app while a voice note is being recorded -- recents, a
     * share sheet, the screen turning off -- aborts it. Nothing is kept and nothing is sent.
     */
    @Test
    fun leavingTheApp_abortsAnOngoingRecording() {
        shadowOf(application).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val viewModel: CalmaWaViewModel =
            createViewModelViaFactory(application, CalmaWaViewModel.Factory)
        val contact = WhatsAppContact(
            contactId = "105",
            name = "Rosa",
            phoneNumber = "600000000",
            phoneE164 = "34600000000"
        )
        composeRule.setContent {
            CalmaWaContactDetailScreen(contactId = "105", viewModel = viewModel, contactOverride = contact)
        }
        composeRule.onNodeWithText(application.getString(R.string.calma_wa_btn_record_audio).uppercase())
            .performClick()
        composeRule.runOnIdle { viewModel.startRecording() }
        composeRule.waitUntil(5_000) { viewModel.isRecording.value }

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)

        composeRule.waitUntil(5_000) { !viewModel.isRecording.value }
        assertThat(viewModel.recordedAudioFile.value).isNull()
    }

    /**
     * T-220: a phone call does not pause this screen -- Calma's call screen is drawn over it in the
     * same activity -- so a voice note being recorded went on under the call. It is aborted, as on
     * leaving the app.
     */
    @Test
    fun incomingPhoneCall_abortsAnOngoingRecording() {
        shadowOf(application).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val telephony = (application as CalmaLauncherApp).container.telephonyCallManager
        val viewModel: CalmaWaViewModel =
            createViewModelViaFactory(application, CalmaWaViewModel.Factory)
        val contact = WhatsAppContact(
            contactId = "104",
            name = "Rosa",
            phoneNumber = "600000000",
            phoneE164 = "34600000000"
        )
        composeRule.setContent {
            CalmaWaContactDetailScreen(contactId = "104", viewModel = viewModel, contactOverride = contact)
        }
        try {
            composeRule.onNodeWithText(application.getString(R.string.calma_wa_btn_record_audio).uppercase())
                .performClick()
            composeRule.runOnIdle { viewModel.startRecording() }
            composeRule.waitUntil(5_000) { viewModel.isRecording.value }

            composeRule.runOnIdle {
                telephony.updateCallState(ActiveCallState.Ringing(callerName = "AA Miquel", callerNumber = "600111222"))
            }

            composeRule.waitUntil(5_000) { !viewModel.isRecording.value }
            assertThat(viewModel.recordedAudioFile.value).isNull()
            composeRule.onAllNodesWithText(application.getString(R.string.calma_wa_recording).uppercase())
                .assertCountEquals(0)
        } finally {
            telephony.updateCallState(null)
        }
    }
}
