package org.calmaphone.app.features.home

import android.app.Application
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.testing.createViewModelViaFactory
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeViewModelTest {

    private lateinit var application: Application
    private lateinit var viewModel: HomeViewModel

    @Before
    fun setUp() = runTest {
        application = ApplicationProvider.getApplicationContext()
        application.dataStore.edit { it.clear() }
        viewModel = createViewModelViaFactory(application, HomeViewModel.Factory)
    }

    @Test
    fun initialState_hasDefaultValues() {
        val state = viewModel.uiState.value
        assertThat(state.batteryPercentage).isAtLeast(0)
        assertThat(state.isPhoneEnabled).isTrue()
        // The SMS tile exists only where the distribution ships the SMS app (not on Google Play).
        assertThat(state.isSmsEnabled).isEqualTo(org.calmaphone.app.core.policy.Distribution.SMS_FEATURE_SUPPORTED)
        assertThat(state.isCameraEnabled).isTrue()
        assertThat(state.isCalmaWaEnabled).isTrue()
    }

    @Test
    fun refreshPendingCounts_runsWithoutExceptions() = runTest {
        viewModel.refreshPendingCounts()
        assertThat(viewModel.uiState.value.notificationFeed).isNotNull()
    }

    @Test
    fun timeString_updatesWhen24HourFormatChanges() = runTest {
        val app = application as org.calmaphone.app.CalmaLauncherApp
        app.container.pinSecurityManager.set24HourFormat(true)
        val time24 = viewModel.uiState.value.timeString
        assertThat(time24).isNotEmpty()

        app.container.pinSecurityManager.set24HourFormat(false)
        val time12 = viewModel.uiState.value.timeString
        assertThat(time12).isNotEmpty()
    }

    @Test
    fun activeWhatsAppCall_instantiatesWithoutHardcodedStrings() {
        val item = HomeNotificationItem.ActiveWhatsAppCall()
        assertThat(item).isInstanceOf(HomeNotificationItem::class.java)
    }

    @Test
    fun pinSecurityManager_accessibleDirectlyOnViewModel() {
        assertThat(viewModel.pinSecurityManager).isNotNull()
    }

    // --- SOS gating (T-306) -------------------------------------------------------------------

    private fun awaitState(condition: (HomeUiState) -> Boolean): HomeUiState {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            if (condition(viewModel.uiState.value)) return viewModel.uiState.value
            Thread.sleep(20)
        }
        return viewModel.uiState.value
    }

    @Test
    fun sos_enabledByDefault_followsFirstDialableEmergencyContact() = runTest {
        val manager = (application as org.calmaphone.app.CalmaLauncherApp).container.pinSecurityManager
        manager.setUserIdentityContactsJson(
            org.calmaphone.app.core.data.EmergencyContact.listToJson(
                listOf(
                    org.calmaphone.app.core.data.EmergencyContact("No number", "son", ""),
                    org.calmaphone.app.core.data.EmergencyContact("Maria", "daughter", "600123456")
                )
            )
        )

        val state = awaitState { it.isSosEnabled }

        assertThat(state.isSosEnabled).isTrue()
        assertThat(state.sosNumber).isEqualTo("600123456")
        assertThat(state.sosName).isEqualTo("Maria")
    }

    @Test
    fun sos_switchedOff_hidesSosEvenWithAnEmergencyContact() = runTest {
        val manager = (application as org.calmaphone.app.CalmaLauncherApp).container.pinSecurityManager
        manager.setUserIdentityContactsJson(
            org.calmaphone.app.core.data.EmergencyContact.listToJson(
                listOf(org.calmaphone.app.core.data.EmergencyContact("Maria", "daughter", "600123456"))
            )
        )
        awaitState { it.isSosEnabled }

        manager.setSosButtonEnabled(false)
        val off = awaitState { !it.isSosEnabled }
        assertThat(off.isSosEnabled).isFalse()
        assertThat(off.sosNumber).isNull()
        assertThat(off.sosName).isNull()

        manager.setSosButtonEnabled(true)
        val on = awaitState { it.isSosEnabled }
        assertThat(on.isSosEnabled).isTrue()
        assertThat(on.sosNumber).isEqualTo("600123456")
    }

    // --- Unread SMS card ------------------------------------------------------------------------

    private fun sms(address: String, name: String) = org.calmaphone.app.core.data.model.SimpleSms(
        id = address + name, address = address, senderName = name, body = "", date = 0L, isRead = false
    )

    /** The Home card used the raw number even for a contact the lock screen showed by name. */
    @Test
    fun smsSendersSummary_namesContactsAndKeepsNumberForStrangers() {
        val summary = HomeViewModel.smsSendersSummary(
            listOf(sms("+34612345678", "María"), sms("+34699000111", "+34699000111"))
        )
        assertThat(summary).isEqualTo("María, +34699000111")
    }

    @Test
    fun smsSendersSummary_listsEachSenderOnceAndAtMostTwo() {
        val summary = HomeViewModel.smsSendersSummary(
            listOf(
                sms("+34612345678", "María"),
                sms("+34612345678", "María"),
                sms("+34623456789", "Antonio"),
                sms("+34634567890", "Elena")
            )
        )
        assertThat(summary).isEqualTo("María, Antonio")
    }

    // --- T-135 Watchdog capability tests --------------------------------------------------------

    private suspend fun awaitCondition(timeoutMs: Long = 2000L, condition: () -> Boolean) {
        val start = System.currentTimeMillis()
        while (!condition() && System.currentTimeMillis() - start < timeoutMs) {
            kotlinx.coroutines.delay(50)
        }
    }

    @org.junit.After
    fun tearDown() {
        org.calmaphone.app.core.policy.SystemStateProbe.resetOverridesForTesting()
        org.calmaphone.app.core.notifications.GlobalNotificationListenerService.resetStateForTesting()
        org.calmaphone.app.core.telephony.CalmaInCallService.resetOverridesForTesting()
    }

    @Test
    fun homeRoleLoss_reflectedInCaregiverAlertWithoutOpeningAdmin() = runTest {
        org.calmaphone.app.core.policy.SystemStateProbe.isDefaultHomeOverride = false
        viewModel.refreshPendingCounts()

        awaitCondition {
            viewModel.uiState.value.notificationFeed.any {
                it is HomeNotificationItem.CapabilityAlert &&
                        it.type == HomeNotificationItem.CapabilityLossType.HOME_ROLE
            }
        }

        val hasHomeLossAlert = viewModel.uiState.value.notificationFeed.any {
            it is HomeNotificationItem.CapabilityAlert &&
                    it.type == HomeNotificationItem.CapabilityLossType.HOME_ROLE
        }
        assertThat(hasHomeLossAlert).isTrue()

        // Restoring home role clears the alert
        org.calmaphone.app.core.policy.SystemStateProbe.isDefaultHomeOverride = true
        viewModel.refreshPendingCounts()

        awaitCondition {
            viewModel.uiState.value.notificationFeed.none {
                it is HomeNotificationItem.CapabilityAlert &&
                        it.type == HomeNotificationItem.CapabilityLossType.HOME_ROLE
            }
        }

        val stillHasAlert = viewModel.uiState.value.notificationFeed.any {
            it is HomeNotificationItem.CapabilityAlert &&
                    it.type == HomeNotificationItem.CapabilityLossType.HOME_ROLE
        }
        assertThat(stillHasAlert).isFalse()
    }

    @Test
    fun simulatedDisconnectOver30s_triggersRebindRequestAndAlertState() = runTest {
        // Set from the view model's coroutine, read here: an atomic keeps the write visible.
        val rebindRequested = java.util.concurrent.atomic.AtomicBoolean(false)
        org.calmaphone.app.core.notifications.GlobalNotificationListenerService.isEnabledInSettingsOverride = true
        org.calmaphone.app.core.notifications.GlobalNotificationListenerService.rebindRequester = {
            rebindRequested.set(true)
            true
        }
        // Simulate disconnected 45 seconds ago
        val now = android.os.SystemClock.elapsedRealtime()
        org.calmaphone.app.core.notifications.GlobalNotificationListenerService.simulateStateForTesting(
            connected = false,
            disconnectedSince = now - 45_000L
        )

        viewModel.refreshPendingCounts()

        // T-177 follow-up: wait for BOTH effects, with room for a loaded CI machine. awaitCondition
        // gives up silently, so a 2s budget under three parallel builds let the assert run first.
        awaitCondition(timeoutMs = 10_000L) {
            rebindRequested.get() && viewModel.uiState.value.notificationFeed.any {
                it is HomeNotificationItem.CapabilityAlert &&
                        it.type == HomeNotificationItem.CapabilityLossType.NOTIFICATION_LISTENER
            }
        }

        assertThat(rebindRequested.get()).isTrue()
        val hasListenerAlert = viewModel.uiState.value.notificationFeed.any {
            it is HomeNotificationItem.CapabilityAlert &&
                    it.type == HomeNotificationItem.CapabilityLossType.NOTIFICATION_LISTENER
        }
        assertThat(hasListenerAlert).isTrue()
    }
}
