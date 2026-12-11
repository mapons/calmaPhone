package org.calmaphone.app.features.lockscreen

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.data.CallHistoryEntry
import org.calmaphone.app.core.data.model.SimpleSms
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.datastore.preferences.core.edit
import org.calmaphone.app.core.data.EmergencyContact
import org.calmaphone.app.core.settings.dataStore
import kotlinx.coroutines.runBlocking
import org.calmaphone.app.core.designsystem.SeniorBannerBus
import org.junit.Before

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeniorLockScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        runBlocking {
            context.dataStore.edit { it.clear() }
        }
    }

    @Test
    fun lockScreen_rendersBatteryAndInstructions() {
        composeRule.setContent {
            SeniorLockScreen(
                hasSecureLock = false,
                onUnlock = {},
                batteryPercentageOverride = 85,
                isChargingOverride = false
            )
        }

        val holdHint = context.getString(R.string.lock_screen_hold_hint).uppercase()
        val batteryText = context.getString(R.string.battery_percentage, 85)

        composeRule.onNodeWithText(holdHint).assertExists()
        composeRule.onNodeWithText(batteryText).assertExists()
    }

    @Test
    fun lockScreen_withMissedCallsAndSms_rendersBadges() {
        val missedCalls = listOf(
            CallHistoryEntry(
                id = "1",
                number = "123456",
                contactName = "Maria Gomez",
                photoUri = null,
                timestamp = System.currentTimeMillis(),
                type = org.calmaphone.app.core.data.CallType.MISSED
            )
        )
        val unreadSms = listOf(
            SimpleSms(
                id = "1",
                address = "654321",
                senderName = "Carlos Perez",
                body = "Hola",
                date = System.currentTimeMillis(),
                isRead = false
            )
        )

        composeRule.setContent {
            SeniorLockScreen(
                hasSecureLock = false,
                onUnlock = {},
                batteryPercentageOverride = 90,
                isChargingOverride = false,
                recentMissedCallsOverride = missedCalls,
                unreadSmsOverride = unreadSms
            )
        }

        val expectedCallSender = context.getString(R.string.from_sender, "Maria Gomez")
        val expectedSmsSender = context.getString(R.string.from_sender, "Carlos Perez")

        composeRule.onNodeWithText(expectedCallSender).assertExists()
        composeRule.onNodeWithText(expectedSmsSender).assertExists()
    }

    @Test
    fun lockScreen_accessibilityPadlock_unlocksViaSemanticsClick() {
        var unlocked = false

        composeRule.setContent {
            SeniorLockScreen(
                hasSecureLock = false,
                onUnlock = { unlocked = true },
                batteryPercentageOverride = 100,
                isChargingOverride = false,
                unlockDelayMs = 0L
            )
        }

        val padlockLabel = context.getString(R.string.lock_screen_padlock_label)
        composeRule.onNodeWithContentDescription(padlockLabel)
            .performSemanticsAction(SemanticsActions.OnClick)

        composeRule.waitForIdle()
        assertThat(unlocked).isTrue()
    }

    @Test
    fun lockScreen_secureLockTap_unlocksDirectly() {
        var unlocked = false

        composeRule.setContent {
            SeniorLockScreen(
                hasSecureLock = true,
                onUnlock = { unlocked = true },
                batteryPercentageOverride = 100,
                isChargingOverride = false,
                unlockDelayMs = 0L
            )
        }

        val padlockLabel = context.getString(R.string.lock_screen_padlock_label)
        composeRule.onNodeWithContentDescription(padlockLabel).performClick()

        composeRule.waitForIdle()
        assertThat(unlocked).isTrue()
    }

    @Test
    fun lockScreen_backButton_doesNotTriggerUnlock() {
        var unlocked = false

        composeRule.setContent {
            SeniorLockScreen(
                hasSecureLock = false,
                onUnlock = { unlocked = true },
                batteryPercentageOverride = 100,
                isChargingOverride = false
            )
        }

        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        assertThat(unlocked).isFalse()
    }

    @Test
    fun lockScreen_whenSosConfigured_sosButtonIsDisplayed() {
        val contact = EmergencyContact(name = "Maria", relationship = "daughter", phoneNumber = "600123456")

        composeRule.setContent {
            SeniorLockScreen(
                hasSecureLock = false,
                onUnlock = {},
                batteryPercentageOverride = 100,
                isChargingOverride = false,
                sosContactOverride = contact
            )
        }

        val expectedLabel = context.getString(R.string.sos_call_contact, "Maria")
        composeRule.onNodeWithText(expectedLabel).assertExists()
    }

    /** T-306: the caregiver switched SOS off, so the padlock must not offer it either. */
    @Test
    fun lockScreen_whenSosDisabledByCaregiver_sosButtonIsAbsent() {
        val contact = EmergencyContact(name = "Maria", relationship = "daughter", phoneNumber = "600123456")

        composeRule.setContent {
            SeniorLockScreen(
                hasSecureLock = false,
                onUnlock = {},
                batteryPercentageOverride = 100,
                isChargingOverride = false,
                sosContactOverride = contact,
                sosButtonEnabledOverride = false
            )
        }

        composeRule.onNodeWithText(context.getString(R.string.sos_call_contact, "Maria")).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.sos_call_general)).assertDoesNotExist()
    }

    @Test
    fun lockScreen_whenNoSosConfigured_sosButtonIsAbsent() {
        composeRule.setContent {
            SeniorLockScreen(
                hasSecureLock = false,
                onUnlock = {},
                batteryPercentageOverride = 100,
                isChargingOverride = false,
                sosContactOverride = null
            )
        }

        val generalLabel = context.getString(R.string.sos_call_general)
        composeRule.onNodeWithText(generalLabel).assertDoesNotExist()
    }

    @Test
    fun lockScreen_sosHoldToCompletion_invokesPlaceCall() {
        val contact = EmergencyContact(name = "Maria", relationship = "daughter", phoneNumber = "600123456")
        var dialedNumber: String? = null

        composeRule.setContent {
            SeniorLockScreen(
                hasSecureLock = false,
                onUnlock = {},
                batteryPercentageOverride = 100,
                isChargingOverride = false,
                sosContactOverride = contact,
                placeCall = { _, number ->
                    dialedNumber = number
                    true
                }
            )
        }

        val expectedLabel = context.getString(R.string.sos_call_contact, "Maria")
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText(expectedLabel).performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(2_500)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(expectedLabel).performTouchInput { up() }
        composeRule.waitForIdle()

        assertThat(dialedNumber).isEqualTo("600123456")
    }

    @Test
    fun lockScreen_sosEarlyRelease_doesNotInvokePlaceCallAndShowsHint() {
        val contact = EmergencyContact(name = "Maria", relationship = "daughter", phoneNumber = "600123456")
        var dialedNumber: String? = null

        composeRule.setContent {
            SeniorLockScreen(
                hasSecureLock = false,
                onUnlock = {},
                batteryPercentageOverride = 100,
                isChargingOverride = false,
                sosContactOverride = contact,
                placeCall = { _, number ->
                    dialedNumber = number
                    true
                }
            )
        }

        val expectedLabel = context.getString(R.string.sos_call_contact, "Maria")
        val expectedHint = context.getString(R.string.sos_hold_hint_contact, "Maria")

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText(expectedLabel).performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(expectedLabel).performTouchInput { up() }
        composeRule.waitForIdle()

        assertThat(dialedNumber).isNull()
        assertThat(SeniorBannerBus.lastPostedMessage?.message).isEqualTo(expectedHint)
    }
}

