package org.calmaphone.app.features.call

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.telephony.model.ActiveCallState
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ActiveCallScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun ringingState_displaysCallerInfoAndAnswerButtonWorks() {
        var answered = false
        var hungup = false

        val callState = ActiveCallState.Ringing(
            callerName = "Maria Garcia",
            callerNumber = "+34600123456"
        )

        composeRule.setContent {
            ActiveCallScreen(
                callState = callState,
                onAnswerCall = { answered = true },
                onHangupCall = { hungup = true }
            )
        }

        composeRule.onNodeWithText("Maria Garcia").assertExists()
        composeRule.onNodeWithText("+34600123456").assertExists()

        val answerText = context.getString(R.string.call_answer)
        composeRule.onNodeWithText(answerText).performClick()
        assertThat(answered).isTrue()
    }

    @Test
    fun ongoingState_displaysContactInfoAndHangupButtonWorks() {
        var hungup = false

        val callState = ActiveCallState.Ongoing(
            contactName = "Juan Perez",
            contactNumber = "+34611222333"
        )

        composeRule.setContent {
            ActiveCallScreen(
                callState = callState,
                onAnswerCall = {},
                onHangupCall = { hungup = true }
            )
        }

        composeRule.onNodeWithText("Juan Perez").assertExists()
        composeRule.onNodeWithText("+34611222333").assertExists()

        val hangupText = context.getString(R.string.call_hangup)
        composeRule.onNodeWithText(hangupText).performClick()
        assertThat(hungup).isTrue()
    }

    @Test
    fun errorState_displaysErrorMessage() {
        val errorMsg = context.getString(R.string.call_error_busy)
        val callState = ActiveCallState.Error(
            contactName = "Doctor",
            contactNumber = "+34911223344",
            errorMessage = errorMsg
        )

        composeRule.setContent {
            ActiveCallScreen(
                callState = callState,
                onAnswerCall = {},
                onHangupCall = {}
            )
        }

        composeRule.onNodeWithText("Doctor").assertExists()
        composeRule.onNodeWithText(errorMsg).assertExists()
    }

    /**
     * S-02: Back never ends a live call. It goes through the dispatcher -- the only path the system
     * still consults once predictive back is on (targetSdk 36) -- and the screen claims it, so the
     * kiosk floor installed underneath (as MainActivity does) never sees it either.
     */
    @Test
    fun back_doesNotDeclineARingingCall() {
        assertBack(ActiveCallState.Ringing(callerName = "Maria Garcia", callerNumber = "+34600123456"), expectedHangups = 0)
    }

    @Test
    fun back_doesNotHangUpAnOngoingCall() {
        assertBack(ActiveCallState.Ongoing(contactName = "Juan Perez", contactNumber = "+34611222333"), expectedHangups = 0)
    }

    @Test
    fun back_closesTheErrorScreen() {
        assertBack(
            ActiveCallState.Error(contactName = "Doctor", contactNumber = "+34600000000", errorMessage = "Busy"),
            expectedHangups = 1
        )
    }

    private fun assertBack(callState: ActiveCallState, expectedHangups: Int) {
        var hungup = 0
        var systemBackToHome = 0
        lateinit var floor: org.calmaphone.app.core.system.KioskBackContainment

        composeRule.activityRule.scenario.onActivity { activity ->
            floor = org.calmaphone.app.core.system.KioskBackContainment.install(activity)
            // Would only run if nothing above it claimed the press: the outcome the floor forbids.
            activity.onBackPressedDispatcher.addCallback(
                object : androidx.activity.OnBackPressedCallback(false) {
                    override fun handleOnBackPressed() { systemBackToHome++ }
                }
            )
        }
        composeRule.setContent {
            ActiveCallScreen(
                callState = callState,
                onAnswerCall = {},
                onHangupCall = { hungup++ }
            )
        }
        composeRule.waitForIdle()

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        assertThat(hungup).isEqualTo(expectedHangups)
        assertThat(floor.swallowedCount).isEqualTo(0)
        assertThat(systemBackToHome).isEqualTo(0)
    }
}
