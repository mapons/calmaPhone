package org.calmaphone.app.features.calmawa.health

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.policy.features.health.CalmaWaDegradeReason
import org.calmaphone.app.core.policy.features.health.CalmaWaHealthState
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalmaWaHealthProbeTest {

    private lateinit var context: Context
    private lateinit var settingsStore: SettingsStore
    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    @get:Rule
    val tempFolder = TemporaryFolder()

    // T-177 follow-up: the app's own probe (FeatureStateManager at Robolectric startup) persists its
    // verdict to the process-wide `context.dataStore` in the background; under load that write could
    // land after this test's and flip the stored reason. Each test gets a private store instead.
    private lateinit var storeScope: CoroutineScope

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        org.robolectric.shadows.ShadowLooper.shadowMainLooper().idle()
        kotlinx.coroutines.runBlocking { context.dataStore.edit { it.clear() } }
        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val privateStore = PreferenceDataStoreFactory.create(scope = storeScope) {
            java.io.File(tempFolder.root, "calma_wa_probe_test.preferences_pb")
        }
        settingsStore = SettingsStore(context, dataStore = privateStore)
        CalmaWaHealthProbe.resetOverridesForTesting()
    }

    @After
    fun tearDown() {
        CalmaWaHealthProbe.resetOverridesForTesting()
        storeScope.cancel()
        kotlinx.coroutines.runBlocking { context.dataStore.edit { it.clear() } }
        org.robolectric.shadows.ShadowLooper.shadowMainLooper().idle()
    }

    @Test
    fun probe_whenAllSurfacesHealthy_reportsHealthy() = runTest {
        CalmaWaHealthProbe.isWhatsAppInstalledOverride = true
        CalmaWaHealthProbe.areMimesExposedOverride = true
        CalmaWaHealthProbe.isNotificationListenerConnectedOverride = true

        val probe = CalmaWaHealthProbe(context, settingsStore, this)
        val state = probe.probe()
        probe.lastPersistJob?.join()
        org.robolectric.shadows.ShadowLooper.shadowMainLooper().idle()

        assertThat(state).isEqualTo(CalmaWaHealthState.Healthy)
        assertThat(probe.currentHealthState.isHealthy).isTrue()
        assertThat(settingsStore.now(SettingsCatalog.CALMA_WA_LAST_HEALTHY_MS)).isGreaterThan(0L)
        assertThat(settingsStore.now(SettingsCatalog.CALMA_WA_DEGRADED_REASON)).isNull()
    }

    @Test
    fun probe_whenWhatsAppNotInstalled_reportsDegradedNotInstalled() = runTest {
        CalmaWaHealthProbe.isWhatsAppInstalledOverride = false
        CalmaWaHealthProbe.areMimesExposedOverride = true
        CalmaWaHealthProbe.isNotificationListenerConnectedOverride = true

        val probe = CalmaWaHealthProbe(context, settingsStore, this)
        val state = probe.probe()
        probe.lastPersistJob?.join()
        org.robolectric.shadows.ShadowLooper.shadowMainLooper().idle()

        assertThat(state).isInstanceOf(CalmaWaHealthState.Degraded::class.java)
        val degraded = state as CalmaWaHealthState.Degraded
        assertThat(degraded.reason).isEqualTo(CalmaWaDegradeReason.WHATSAPP_NOT_INSTALLED)
        assertThat(settingsStore.now(SettingsCatalog.CALMA_WA_DEGRADED_REASON))
            .isEqualTo(CalmaWaDegradeReason.WHATSAPP_NOT_INSTALLED.name)
        assertThat(settingsStore.now(SettingsCatalog.CALMA_WA_DEGRADED_SINCE_MS)).isGreaterThan(0L)
    }

    @Test
    fun probe_whenMimesMissing_reportsDegradedMimesNotExposed() = runTest {
        CalmaWaHealthProbe.isWhatsAppInstalledOverride = true
        CalmaWaHealthProbe.areMimesExposedOverride = false
        CalmaWaHealthProbe.isNotificationListenerConnectedOverride = true

        val probe = CalmaWaHealthProbe(context, settingsStore, this)
        val state = probe.probe()
        probe.lastPersistJob?.join()
        org.robolectric.shadows.ShadowLooper.shadowMainLooper().idle()

        assertThat(state).isInstanceOf(CalmaWaHealthState.Degraded::class.java)
        val degraded = state as CalmaWaHealthState.Degraded
        assertThat(degraded.reason).isEqualTo(CalmaWaDegradeReason.MIMES_NOT_EXPOSED)
        assertThat(settingsStore.now(SettingsCatalog.CALMA_WA_DEGRADED_REASON))
            .isEqualTo(CalmaWaDegradeReason.MIMES_NOT_EXPOSED.name)
    }

    @Test
    fun probe_whenNotificationListenerDisconnected_reportsDegradedListenerDisconnected() = runTest {
        CalmaWaHealthProbe.isWhatsAppInstalledOverride = true
        CalmaWaHealthProbe.areMimesExposedOverride = true
        CalmaWaHealthProbe.isNotificationListenerConnectedOverride = false

        val probe = CalmaWaHealthProbe(context, settingsStore, this)
        val state = probe.probe()
        probe.lastPersistJob?.join()
        org.robolectric.shadows.ShadowLooper.shadowMainLooper().idle()

        assertThat(state).isInstanceOf(CalmaWaHealthState.Degraded::class.java)
        val degraded = state as CalmaWaHealthState.Degraded
        assertThat(degraded.reason).isEqualTo(CalmaWaDegradeReason.NOTIFICATION_LISTENER_DISCONNECTED)
        assertThat(settingsStore.now(SettingsCatalog.CALMA_WA_DEGRADED_REASON))
            .isEqualTo(CalmaWaDegradeReason.NOTIFICATION_LISTENER_DISCONNECTED.name)
    }

    @Test
    fun probe_whenDegradedRecovers_clearsDegradedReasonAndAccumulatesDuration() = runTest {
        // Step 1: Start degraded
        CalmaWaHealthProbe.isWhatsAppInstalledOverride = false
        val probe = CalmaWaHealthProbe(context, settingsStore, this)
        probe.probe()
        probe.lastPersistJob?.join()
        org.robolectric.shadows.ShadowLooper.shadowMainLooper().idle()

        val degradedSince = settingsStore.now(SettingsCatalog.CALMA_WA_DEGRADED_SINCE_MS)
        assertThat(degradedSince).isGreaterThan(0L)
        assertThat(settingsStore.now(SettingsCatalog.CALMA_WA_DEGRADED_REASON))
            .isEqualTo(CalmaWaDegradeReason.WHATSAPP_NOT_INSTALLED.name)

        // Step 2: Recover to healthy
        CalmaWaHealthProbe.isWhatsAppInstalledOverride = true
        CalmaWaHealthProbe.areMimesExposedOverride = true
        CalmaWaHealthProbe.isNotificationListenerConnectedOverride = true

        val state = probe.probe()
        probe.lastPersistJob?.join()
        org.robolectric.shadows.ShadowLooper.shadowMainLooper().idle()

        assertThat(state).isEqualTo(CalmaWaHealthState.Healthy)
        assertThat(settingsStore.now(SettingsCatalog.CALMA_WA_DEGRADED_REASON)).isNull()
        assertThat(settingsStore.now(SettingsCatalog.CALMA_WA_DEGRADED_SINCE_MS)).isEqualTo(0L)
        assertThat(settingsStore.now(SettingsCatalog.CALMA_WA_TOTAL_DEGRADED_DURATION_MS)).isAtLeast(0L)
        assertThat(settingsStore.now(SettingsCatalog.CALMA_WA_LAST_HEALTHY_MS)).isGreaterThan(0L)
    }
}
