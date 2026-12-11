package org.calmaphone.app.core.notifications

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GlobalNotificationListenerServiceTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        GlobalNotificationListenerService.resetStateForTesting()
    }

    @After
    fun tearDown() {
        GlobalNotificationListenerService.resetStateForTesting()
    }

    @Test
    fun checkAndRequestRebind_whenNotEnabledInSettings_doesNotRebind() {
        GlobalNotificationListenerService.isEnabledInSettingsOverride = false
        var rebindCalled = false
        GlobalNotificationListenerService.rebindRequester = {
            rebindCalled = true
            true
        }

        val requested = GlobalNotificationListenerService.checkAndRequestRebind(context, nowElapsedMs = 100_000L)

        assertThat(requested).isFalse()
        assertThat(rebindCalled).isFalse()
    }

    @Test
    fun checkAndRequestRebind_whenConnected_doesNotRebind() {
        GlobalNotificationListenerService.isEnabledInSettingsOverride = true
        GlobalNotificationListenerService.onConnected()
        var rebindCalled = false
        GlobalNotificationListenerService.rebindRequester = {
            rebindCalled = true
            true
        }

        val requested = GlobalNotificationListenerService.checkAndRequestRebind(context, nowElapsedMs = 100_000L)

        assertThat(requested).isFalse()
        assertThat(rebindCalled).isFalse()
    }

    @Test
    fun checkAndRequestRebind_whenDisconnectedUnder30s_doesNotRebind() {
        GlobalNotificationListenerService.isEnabledInSettingsOverride = true
        val disconnectTime = 100_000L
        GlobalNotificationListenerService.onDisconnected(disconnectTime)

        var rebindCalled = false
        GlobalNotificationListenerService.rebindRequester = {
            rebindCalled = true
            true
        }

        // 20s later (< 30s threshold)
        val requested = GlobalNotificationListenerService.checkAndRequestRebind(context, nowElapsedMs = disconnectTime + 20_000L)

        assertThat(requested).isFalse()
        assertThat(rebindCalled).isFalse()
        assertThat(GlobalNotificationListenerService.isDisconnectedAlertActive(context, nowElapsedMs = disconnectTime + 20_000L)).isFalse()
    }

    @Test
    fun checkAndRequestRebind_whenDisconnectedOver30s_requestsRebindAndAlerts() {
        GlobalNotificationListenerService.isEnabledInSettingsOverride = true
        val disconnectTime = 100_000L
        GlobalNotificationListenerService.onDisconnected(disconnectTime)

        var rebindCalled = false
        GlobalNotificationListenerService.rebindRequester = {
            rebindCalled = true
            true
        }

        // 35s later (> 30s threshold)
        val requested = GlobalNotificationListenerService.checkAndRequestRebind(context, nowElapsedMs = disconnectTime + 35_000L)

        assertThat(requested).isTrue()
        assertThat(rebindCalled).isTrue()
        assertThat(GlobalNotificationListenerService.rebindAttempts).isEqualTo(1)
        assertThat(GlobalNotificationListenerService.isDisconnectedAlertActive(context, nowElapsedMs = disconnectTime + 35_000L)).isTrue()
    }

    @Test
    fun checkAndRequestRebind_capsRetriesAtMaxAttempts() {
        GlobalNotificationListenerService.isEnabledInSettingsOverride = true
        val disconnectTime = 100_000L
        GlobalNotificationListenerService.simulateStateForTesting(
            connected = false,
            disconnectedSince = disconnectTime,
            attempts = GlobalNotificationListenerService.MAX_REBIND_ATTEMPTS
        )

        var rebindCalled = false
        GlobalNotificationListenerService.rebindRequester = {
            rebindCalled = true
            true
        }

        // Over 30s, but attempts already at max
        val requested = GlobalNotificationListenerService.checkAndRequestRebind(context, nowElapsedMs = disconnectTime + 50_000L)

        assertThat(requested).isFalse()
        assertThat(rebindCalled).isFalse()
        // Alert remains active even when retries are capped
        assertThat(GlobalNotificationListenerService.isDisconnectedAlertActive(context, nowElapsedMs = disconnectTime + 50_000L)).isTrue()
    }

    @Test
    fun onConnected_clearsStateAndResetsAttempts() {
        GlobalNotificationListenerService.simulateStateForTesting(
            connected = false,
            disconnectedSince = 50_000L,
            attempts = 2
        )

        GlobalNotificationListenerService.onConnected()

        assertThat(GlobalNotificationListenerService.isConnected).isTrue()
        assertThat(GlobalNotificationListenerService.disconnectedSinceElapsedMs).isNull()
        assertThat(GlobalNotificationListenerService.rebindAttempts).isEqualTo(0)
    }
}
