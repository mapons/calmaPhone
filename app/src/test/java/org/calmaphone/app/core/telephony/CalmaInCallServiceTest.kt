package org.calmaphone.app.core.telephony

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.os.Bundle
import android.os.Looper
import android.telecom.Call
import android.telecom.PhoneAccountHandle
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import java.time.Duration
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalmaInCallServiceTest {

    @Test
    fun `isExternalVoipCall returns true when call is self-managed`() {
        val result = CalmaInCallService.isExternalVoipCall(
            isSelfManaged = true,
            packageName = "com.android.phone",
            scheme = "tel"
        )
        assertThat(result).isTrue()
    }

    @Test
    fun `isExternalVoipCall returns true for WhatsApp package`() {
        val resultConsumer = CalmaInCallService.isExternalVoipCall(
            isSelfManaged = false,
            packageName = "com.whatsapp",
            scheme = "tel"
        )
        assertThat(resultConsumer).isTrue()

        val resultBusiness = CalmaInCallService.isExternalVoipCall(
            isSelfManaged = false,
            packageName = "com.whatsapp.w4b",
            scheme = "tel"
        )
        assertThat(resultBusiness).isTrue()
    }

    @Test
    fun `isExternalVoipCall returns true for WhatsApp scheme`() {
        val result = CalmaInCallService.isExternalVoipCall(
            isSelfManaged = false,
            packageName = null,
            scheme = "whatsapp"
        )
        assertThat(result).isTrue()
    }

    @Test
    fun `isExternalVoipCall returns true for other VoIP apps`() {
        assertThat(
            CalmaInCallService.isExternalVoipCall(
                isSelfManaged = false,
                packageName = "org.telegram.messenger",
                scheme = "tel"
            )
        ).isTrue()

        assertThat(
            CalmaInCallService.isExternalVoipCall(
                isSelfManaged = false,
                packageName = "com.skype.raider",
                scheme = "tel"
            )
        ).isTrue()

        assertThat(
            CalmaInCallService.isExternalVoipCall(
                isSelfManaged = false,
                packageName = "com.google.android.apps.tachyon",
                scheme = "tel"
            )
        ).isTrue()
    }

    @Test
    fun `isExternalVoipCall returns false for standard cellular SIM call`() {
        val resultTelecom = CalmaInCallService.isExternalVoipCall(
            isSelfManaged = false,
            packageName = "com.android.phone",
            scheme = "tel"
        )
        assertThat(resultTelecom).isFalse()

        val resultNullPkg = CalmaInCallService.isExternalVoipCall(
            isSelfManaged = false,
            packageName = null,
            scheme = "tel"
        )
        assertThat(resultNullPkg).isFalse()

        val resultEmpty = CalmaInCallService.isExternalVoipCall(
            isSelfManaged = false,
            packageName = null,
            scheme = null
        )
        assertThat(resultEmpty).isFalse()
    }

    @Test
    fun `isExternalVoipCall handles Turkish locale without dropping VoIP detection`() {
        val defaultLocale = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale("tr", "TR"))
            assertThat(
                CalmaInCallService.isExternalVoipCall(
                    isSelfManaged = false,
                    packageName = "COM.VIBER.VOIP",
                    scheme = "tel"
                )
            ).isTrue()

            assertThat(
                CalmaInCallService.isExternalVoipCall(
                    isSelfManaged = false,
                    packageName = "COM.SKYPE.RAIDER",
                    scheme = "tel"
                )
            ).isTrue()

            assertThat(
                CalmaInCallService.isExternalVoipCall(
                    isSelfManaged = false,
                    packageName = "COM.GOOGLE.ANDROID.APPS.TACHYON",
                    scheme = "tel"
                )
            ).isTrue()
        } finally {
            java.util.Locale.setDefault(defaultLocale)
        }
    }

    @Test
    fun `AUDIT-VER-01 - resetAudioRouting restores MODE_NORMAL and clears speaker`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        // Simulate speakerphone enabled in call
        CalmaInCallService.setSpeakerphone(context, true)
        assertThat(audioManager.mode).isEqualTo(AudioManager.MODE_IN_CALL)

        // Reset audio routing (as on call disconnect / remove / service destroy)
        CalmaInCallService.resetAudioRouting(context)

        assertThat(audioManager.mode).isEqualTo(AudioManager.MODE_NORMAL)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            assertThat(audioManager.communicationDevice).isNull()
        }
    }

    @Test
    fun `AUDIT-VER-01 - setSpeakerphone false does not leave device locked to speaker`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        CalmaInCallService.setSpeakerphone(context, true)
        assertThat(audioManager.mode).isEqualTo(AudioManager.MODE_IN_CALL)

        CalmaInCallService.setSpeakerphone(context, false)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            assertThat(audioManager.communicationDevice).isNull()
        }
    }

    @Test
    fun `isDefaultDialer and default dialer intent behave safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val isDefault = CalmaInCallService.isDefaultDialer(context)
        // In Robolectric test context without default dialer role, should evaluate false
        assertThat(isDefault).isFalse()

        // Calling answerCall/hangupCall without active call or permissions must not crash
        CalmaInCallService.answerCall(context)
        CalmaInCallService.hangupCall(context)
    }

    /**
     * B-16 (5cb4efde): dual-SIM phones set to "ask every time" park an outgoing call in
     * STATE_SELECT_PHONE_ACCOUNT until the in-call UI calls `phoneAccountSelected`. Nothing did,
     * so the call sat there until the 45s Telecom timeout. `selectPhoneAccount` now picks the
     * first call-capable phone account automatically, as a single-SIM phone would.
     */
    @Test
    fun `selectPhoneAccount chooses the first available phone account and selects it`() {
        val service = CalmaInCallService()

        val handle1 = PhoneAccountHandle(ComponentName("com.example.sim", "Sim1"), "sim1")
        val handle2 = PhoneAccountHandle(ComponentName("com.example.sim", "Sim2"), "sim2")
        val extras = Bundle().apply {
            putParcelableArrayList(
                Call.AVAILABLE_PHONE_ACCOUNTS,
                arrayListOf(handle1, handle2)
            )
        }
        val details = mockk<Call.Details>()
        every { details.intentExtras } returns extras

        val call = mockk<Call>(relaxed = true)
        every { call.details } returns details

        val method = CalmaInCallService::class.java.getDeclaredMethod(
            "selectPhoneAccount",
            Call::class.java
        )
        method.isAccessible = true
        method.invoke(service, call)

        // The FIRST available account is chosen automatically -- no SIM picker, no 45s hang.
        verify(exactly = 1) { call.phoneAccountSelected(handle1, false) }
    }

    /**
     * T-215: the keypad takes a repeated digit sooner than a tone lasts. The second press must
     * end the first tone before starting its own, or "11" reaches an automated menu as one tone.
     */
    @Test
    fun `a repeated in-call digit goes out as two separate tones`() {
        val call = mockk<Call>(relaxed = true)
        setActiveCall(call)
        try {
            CalmaInCallService.playDtmf('1')
            CalmaInCallService.playDtmf('1')

            verifyOrder {
                call.playDtmfTone('1')
                call.stopDtmfTone()
                call.playDtmfTone('1')
            }

            // Only the second tone's stop is still pending, and it still fires.
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            verify(exactly = 2) { call.stopDtmfTone() }
        } finally {
            setActiveCall(null)
        }
    }

    @Test
    fun `onSilenceRinger is intentionally ignored so side volume keys never mute incoming calls`() {
        val service = CalmaInCallService()
        // Calling onSilenceRinger must not throw or crash even without Telecom binding.
        service.onSilenceRinger()
    }

    /** `activeCall` is set only by Telecom's callbacks; its backing field lives on the class. */
    private fun setActiveCall(call: Call?) {
        CalmaInCallService::class.java.getDeclaredField("activeCall").apply { isAccessible = true }.set(null, call)
    }
}
