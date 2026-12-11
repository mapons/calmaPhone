package org.calmaphone.app.features.calmawa

import android.app.Application
import android.app.Notification
import android.service.notification.StatusBarNotification
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.core.policy.HomeTiles
import org.calmaphone.app.core.policy.features.FeatureStateManager
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.testing.createViewModelViaFactory
import org.calmaphone.app.features.calmawa.call.CallAutoHangupManager
import org.calmaphone.app.core.policy.features.health.CalmaWaDegradeReason
import org.calmaphone.app.core.policy.features.health.CalmaWaHealthState
import org.calmaphone.app.features.calmawa.health.CalmaWaHealthProbe
import org.calmaphone.app.features.calmawa.service.CalmaWaNotificationService
import org.calmaphone.app.features.home.HomeNotificationItem
import org.calmaphone.app.features.home.HomeViewModel
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalmaWaGatingTest {

    private lateinit var application: Application
    private lateinit var settingsStore: SettingsStore
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = runTest {
        application = ApplicationProvider.getApplicationContext()
        application.dataStore.edit { it.clear() }
        settingsStore = SettingsStore(application)
        CalmaWaHealthProbe.resetOverridesForTesting()
        CalmaWaNotificationService.resetKeywordFallbackCountForTesting()
        CalmaWaNotificationService.clearActiveCallState("setUp")
        CalmaWaNotificationService.clearAllCounts()
        CallAutoHangupManager.resetOverridesForTesting()
    }

    @After
    fun tearDown() = runTest {
        CalmaWaHealthProbe.resetOverridesForTesting()
        CalmaWaNotificationService.resetKeywordFallbackCountForTesting()
        CalmaWaNotificationService.clearActiveCallState("tearDown")
        CalmaWaNotificationService.clearAllCounts()
        CallAutoHangupManager.resetOverridesForTesting()
        application.dataStore.edit { it.clear() }
    }

    @Test
    fun featureStateManager_whenProbeDegraded_marksCalmaWaDegraded() = runTest {
        CalmaWaHealthProbe.overrideHealthState = CalmaWaHealthState.Degraded(CalmaWaDegradeReason.MIMES_NOT_EXPOSED)

        val stateManager = FeatureStateManager(
            context = application,
            store = settingsStore
        )
        stateManager.refreshSystemPermissions()

        val state = stateManager.getFeatureState(HomeTiles.FeatureIds.CALMA_WA)
        assertThat(state.isDegraded).isTrue()
        assertThat(state.degradedReason).isEqualTo(CalmaWaDegradeReason.MIMES_NOT_EXPOSED.name)
        assertThat(state.isFullyActive).isFalse()
        assertThat(state.hasProblem).isTrue()

        // Probe recovery
        CalmaWaHealthProbe.overrideHealthState = CalmaWaHealthState.Healthy
        stateManager.refreshSystemPermissions()

        val recoveredState = stateManager.getFeatureState(HomeTiles.FeatureIds.CALMA_WA)
        assertThat(recoveredState.isDegraded).isFalse()
        assertThat(recoveredState.degradedReason).isNull()
    }

    @Test
    fun calmaWaNotificationService_whenFeatureDisabled_ignoresWhatsAppNotifications() {
        CalmaWaNotificationService.isCalmaWaEnabledOverride = false

        val sbn = mockk<StatusBarNotification>()
        every { sbn.packageName } returns "com.whatsapp"
        every { sbn.key } returns "test_call_key"
        val notification = Notification.Builder(application, "voip_notification")
            .setCategory(Notification.CATEGORY_CALL)
            .build()
        every { sbn.notification } returns notification

        val service = CalmaWaNotificationService()

        service.onNotificationPosted(sbn)
        assertThat(CalmaWaNotificationService.hasActiveCall.value).isFalse()
        assertThat(CalmaWaNotificationService.unreadCounts.value).isEmpty()
    }

    @Test
    fun callAutoHangupManager_whenFeatureDisabled_isIdle() {
        CallAutoHangupManager.isCalmaWaEnabledOverride = false

        val manager = CallAutoHangupManager(application)
        manager.onAppForegroundChanged(true)
        manager.checkAndScheduleAutoHangup()

        // Should return false and not attempt hangup
        val attempted = manager.attemptHangUp()
        assertThat(attempted).isFalse()
    }

    private suspend fun awaitCondition(timeoutMs: Long = 2000L, condition: () -> Boolean) {
        val start = System.currentTimeMillis()
        while (!condition() && System.currentTimeMillis() - start < timeoutMs) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            kotlinx.coroutines.delay(50)
        }
    }

    @Test
    fun homeViewModel_whenCalmaWaDegradedOrLocked_omitsListenerDrivenWaUi() = runTest {
        val app = application as CalmaLauncherApp
        val viewModel: HomeViewModel = createViewModelViaFactory(app, HomeViewModel.Factory)

        // Simulate active WhatsApp call in listener
        CalmaWaNotificationService.hasActiveCallOverrideForTesting(true)

        // Case 1: Healthy & enabled -> call card present
        CalmaWaHealthProbe.overrideHealthState = CalmaWaHealthState.Healthy
        app.container.featureStateManager.refreshSystemPermissions()
        viewModel.refreshPendingCounts()
        awaitCondition {
            viewModel.uiState.value.notificationFeed.any { it is HomeNotificationItem.ActiveWhatsAppCall }
        }

        val feedHealthy = viewModel.uiState.value.notificationFeed
        assertThat(feedHealthy.any { it is HomeNotificationItem.ActiveWhatsAppCall }).isTrue()

        // Case 2: Degraded -> call card omitted
        CalmaWaHealthProbe.overrideHealthState = CalmaWaHealthState.Degraded(CalmaWaDegradeReason.MIMES_NOT_EXPOSED)
        app.container.featureStateManager.refreshSystemPermissions()
        viewModel.refreshPendingCounts()
        awaitCondition {
            viewModel.uiState.value.notificationFeed.none { it is HomeNotificationItem.ActiveWhatsAppCall }
        }

        val feedDegraded = viewModel.uiState.value.notificationFeed
        assertThat(feedDegraded.any { it is HomeNotificationItem.ActiveWhatsAppCall }).isFalse()

        // Clean up
        CalmaWaNotificationService.clearActiveCallState("test complete")
    }
}
