package org.calmaphone.app.features.calmawa.call

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.calmaphone.app.features.calmawa.service.CalmaWaNotificationService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallAutoHangupManagerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun attemptHangUp_triggersNotificationServiceWhenPresent() {
        val mockService = mockk<CalmaWaNotificationService>()
        every { mockService.attemptHangUpFromActiveNotifications() } returns true

        val manager = CallAutoHangupManager(context, mockService)
        val result = manager.attemptHangUp()

        assertThat(result).isTrue()
        verify { mockService.attemptHangUpFromActiveNotifications() }
    }

    @Test
    fun attemptHangUp_returnsFalseWhenNoCallNotificationOrService() {
        val manager = CallAutoHangupManager(context, null)
        val result = manager.attemptHangUp()

        // Without Telecom call or notification PendingIntent, returns false safely
        assertThat(result).isFalse()
    }

    @Test
    fun markCallStarted_setsTrackingFlag() {
        val manager = CallAutoHangupManager(context, null)
        assertThat(manager.callWasStartedByUs).isFalse()

        manager.markCallStarted()
        assertThat(manager.callWasStartedByUs).isTrue()
        assertThat(manager.callStartTime).isGreaterThan(0L)
    }

    @Test
    fun onHomeResumed_ignoresIfCallWasNotStartedByUs() {
        val mockService = mockk<CalmaWaNotificationService>()
        val manager = CallAutoHangupManager(context, mockService)

        manager.onHomeResumed(context)
        verify(exactly = 0) { mockService.attemptHangUpFromActiveNotifications() }
    }

    @Test
    fun onAutoHangupScreenVisibilityChanged_updatesEligibilityState() {
        val manager = CallAutoHangupManager(context, null)
        assertThat(manager.isEligibleScreenVisible).isFalse()
        assertThat(manager.isHomeVisible).isFalse()
        assertThat(manager.isAppInForeground).isFalse()

        manager.onAutoHangupScreenVisibilityChanged(true)
        assertThat(manager.isEligibleScreenVisible).isTrue()
        assertThat(manager.isHomeVisible).isTrue()
        assertThat(manager.isAppInForeground).isTrue()

        manager.onAutoHangupScreenVisibilityChanged(false)
        assertThat(manager.isEligibleScreenVisible).isFalse()
        assertThat(manager.isHomeVisible).isFalse()
        assertThat(manager.isAppInForeground).isFalse()
    }

    @Test
    fun onAppResumed_and_onAppPaused_toggleForegroundState() {
        val manager = CallAutoHangupManager(context, null)
        assertThat(manager.isAppInForeground).isFalse()

        manager.onAppResumed(context)
        assertThat(manager.isAppInForeground).isTrue()

        manager.onAppPaused()
        assertThat(manager.isAppInForeground).isFalse()
    }
}
