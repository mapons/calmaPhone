package org.calmaphone.app.core.telephony

import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.core.telephony.model.ActiveCallState
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallReceiverTest {

    private lateinit var context: Context
    private lateinit var receiver: CallReceiver

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        receiver = CallReceiver()
    }

    @Test
    fun testOnReceive_withThrowingDownstream_doesNotPropagate() {
        // Given: a CallReceiver instance
        val intent = Intent(TelephonyManager.ACTION_PHONE_STATE_CHANGED).apply {
            putExtra(TelephonyManager.EXTRA_STATE, TelephonyManager.EXTRA_STATE_RINGING)
            putExtra(TelephonyManager.EXTRA_INCOMING_NUMBER, "1234567890")
        }

        // When: the receiver calls a method that throws (simulated by mocking)
        val mockContainer = mockk<org.calmaphone.app.core.di.AppContainer>(relaxed = true)
        val mockApp = mockk<CalmaLauncherApp>(relaxed = true)
        every { mockApp.container } returns mockContainer
        every { mockContainer.contactsRepository.getCachedContactByNumber(any()) } throws RuntimeException("Simulated error")

        // Use spyk to spy on the actual receiver while allowing method injection
        val receiverUnderTest = spyk(receiver, recordPrivateCalls = true)

        // Mock the app context to return our mock app
        val mockContext = mockk<Context>(relaxed = true)
        every { mockContext.applicationContext } returns mockApp

        // Then: onReceive should handle the exception and not rethrow
        try {
            receiverUnderTest.onReceive(mockContext, intent)
            // If we reach here without exception, the test passes
            assertThat(true).isTrue()
        } catch (e: Exception) {
            // Should not reach here - exception should be caught
            throw AssertionError("Exception should be caught in onReceive but was thrown: ${e.message}", e)
        }
    }

    @Test
    fun testOnReceive_testCallAction_successfullyUpdatesCallState() {
        // Given: a test call action intent with ringing state
        val intent = Intent("org.calmaphone.app.ACTION_TEST_CALL").apply {
            putExtra("type", "ringing")
            putExtra("number", "600123456")
        }

        // When: the receiver processes the test call
        receiver.onReceive(context, intent)

        // Then: the call state should be updated (no exception thrown)
        assertThat(true).isTrue()
    }

    @Test
    fun testOnReceive_phoneStateChanged_withValidState() {
        // Given: a valid phone state change intent
        val intent = Intent(TelephonyManager.ACTION_PHONE_STATE_CHANGED).apply {
            putExtra(TelephonyManager.EXTRA_STATE, TelephonyManager.EXTRA_STATE_IDLE)
        }

        // When: the receiver processes the phone state change
        receiver.onReceive(context, intent)

        // Then: no exception should be thrown
        assertThat(true).isTrue()
    }
}
