package org.calmaphone.app.core.telephony

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.R
import org.calmaphone.app.core.policy.CallGuardPolicy
import org.calmaphone.app.core.policy.SmsSecurityFilter
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.core.telephony.model.ActiveCallState
import org.calmaphone.app.features.call.ActiveCallScreen
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallSafetyAndAutoAnswerTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var app: CalmaLauncherApp

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        app = context as CalmaLauncherApp
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.READ_CONTACTS)
        runBlocking { app.dataStore.edit { it.clear() } }
    }

    @After
    fun tearDown() {
        runBlocking { app.dataStore.edit { it.clear() } }
    }

    @Test
    fun callFilterGate_allowsUnknownCallerDuringActiveDoctorWindow_andBlocksAfterExpiry() {
        val now = 1_700_000_000_000L
        // Warm the contacts cache so CallFilterEvaluator evaluates CONTACTS_ONLY strictly (U-05).
        app.container.contactsRepository.getContacts()
        runBlocking {
            app.container.pinSecurityManager.setCallFilterMode(CallFilterMode.CONTACTS_ONLY)
            app.container.pinSecurityManager.setCallFilterBypassUntil(now + 3L * 60L * 60L * 1000L)
        }

        // During active 3-hour window, an unknown doctor/delivery number (even hidden/private) is allowed through
        assertThat(
            CallFilterGate.allows(context, "", clock = { now + 60_000L })
        ).isTrue()
        assertThat(
            CallFilterGate.allows(context, "+34910000111", clock = { now + 60_000L })
        ).isTrue()

        // Once the window expires, the call filter blocks unknown callers again
        assertThat(
            CallFilterGate.allows(context, "", clock = { now + 4L * 60L * 60L * 1000L })
        ).isFalse()
    }

    @Test
    fun autoAnswerPolicy_matchesOnlyEnabledTrustedNumbers() {
        val trusted = setOf("+34 600 111 222", "611222333")

        assertThat(AutoAnswerPolicy.shouldAutoAnswer(false, trusted, "600111222")).isFalse()
        assertThat(AutoAnswerPolicy.shouldAutoAnswer(true, emptySet(), "600111222")).isFalse()
        assertThat(AutoAnswerPolicy.shouldAutoAnswer(true, trusted, "600111222")).isTrue()
        assertThat(AutoAnswerPolicy.shouldAutoAnswer(true, trusted, "+34611222333")).isTrue()
        assertThat(AutoAnswerPolicy.shouldAutoAnswer(true, trusted, "+34699999999")).isFalse()
    }

    @Test
    fun callGuardPolicy_blocksBankingAndCaregiverSelectedAppsOnlyDuringActiveCall() {
        // Inactive call -> never blocks
        assertThat(
            CallGuardPolicy.isAppBlockedDuringCall(
                packageName = "com.bbva.bbvacontigo",
                isCallActive = false,
                antiScamEnabled = true,
                guardedPackages = setOf("com.example.wallet")
            )
        ).isFalse()

        // Active call + antiScam enabled -> blocks known banking app automatically
        assertThat(
            CallGuardPolicy.isAppBlockedDuringCall(
                packageName = "com.bbva.bbvacontigo",
                isCallActive = true,
                antiScamEnabled = true,
                guardedPackages = emptySet()
            )
        ).isTrue()

        // Active call + explicit caregiver-selected package -> blocked
        assertThat(
            CallGuardPolicy.isAppBlockedDuringCall(
                packageName = "com.example.wallet",
                isCallActive = true,
                antiScamEnabled = false,
                guardedPackages = setOf("com.example.wallet")
            )
        ).isTrue()

        // Ordinary non-financial app -> allowed during call
        assertThat(
            CallGuardPolicy.isAppBlockedDuringCall(
                packageName = "com.whatsapp",
                isCallActive = true,
                antiScamEnabled = true,
                guardedPackages = emptySet()
            )
        ).isFalse()
    }

    @Test
    fun smsSecurityFilter_flagsUnknownLinksAndPreservesNormalOrContactMessages() {
        assertThat(
            SmsSecurityFilter.shouldSuppressAlert(
                enabled = true,
                isKnownContact = false,
                body = "Su paquete retenido, pulse https://correos-pago.xyz/track"
            )
        ).isTrue()

        assertThat(
            SmsSecurityFilter.shouldSuppressAlert(
                enabled = true,
                isKnownContact = false,
                body = "Confirme su cuenta en bit.ly/3xFakeBank"
            )
        ).isTrue()

        // Known contact sending a URL must never be suppressed
        assertThat(
            SmsSecurityFilter.shouldSuppressAlert(
                enabled = true,
                isKnownContact = true,
                body = "Mira esta foto https://example.com/foto"
            )
        ).isFalse()

        // Benign unknown message (e.g. doctor appointment time) has no URL -> never suppressed
        assertThat(
            SmsSecurityFilter.shouldSuppressAlert(
                enabled = true,
                isKnownContact = false,
                body = "Cita con el Dr. Lopez a las 10.30 en planta 2"
            )
        ).isFalse()
    }

    @Test
    fun activeCallScreen_displaysUnknownCallerWarningSecretWordAndAutoAnswerNotice() {
        composeRule.setContent {
            ActiveCallScreen(
                callState = ActiveCallState.Ringing(
                    callerName = "+34910123456",
                    callerNumber = "+34910123456",
                    isUnknownCaller = true,
                    autoAnswerSecondsRemaining = 3
                ),
                antiScamWarningEnabled = true,
                secretFamilyWord = "Girasoles",
                onAnswerCall = {},
                onHangupCall = {}
            )
        }

        composeRule.onNodeWithText(context.getString(R.string.call_unknown_warning_title))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.call_unknown_secret_word, "Girasoles"))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.call_auto_answer_countdown, 3))
            .performScrollTo()
            .assertIsDisplayed()
    }
}
