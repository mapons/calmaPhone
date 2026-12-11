package org.calmaphone.app.core.sensors

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.testing.FakeDevicePolicyController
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
class WakeSensorServiceTest {

    private lateinit var context: Context
    private lateinit var settingsStore: SettingsStore

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        context.dataStore.edit { it.clear() }
        settingsStore = SettingsStore(context)
    }

    @Test
    fun whenNotDeviceOwner_serviceRefusesToRunOrWake() {
        val fakeDpc = FakeDevicePolicyController(deviceOwner = false)
        val service = WakeSensorService(context, devicePolicyController = fakeDpc)

        assertThat(service.isDeviceOwner()).isFalse()

        // In normal (non-DO) mode, all gesture toggles must strictly return false
        assertThat(service.isWaveToWakeEnabled).isFalse()
        assertThat(service.isPocketProtectionEnabled).isFalse()
        assertThat(service.isLiftToWakeEnabled).isFalse()

        // Setting toggles when not DO must not activate them
        service.isWaveToWakeEnabled = true
        service.isPocketProtectionEnabled = true
        service.isLiftToWakeEnabled = true
        assertThat(service.isWaveToWakeEnabled).isFalse()
        assertThat(service.isPocketProtectionEnabled).isFalse()
        assertThat(service.isLiftToWakeEnabled).isFalse()

        // Starting listening must do nothing in normal (non-DO) mode
        service.startListening()

        // Sensor events in normal mode must be strictly ignored
        service.onSensorChanged(null)
        service.onAccuracyChanged(null, 0)
        assertThat(service.proximityDistance.value).isEqualTo(0f)

        // Wake attempts must be strictly ignored
        service.wakeUpScreen("test_wake")
        assertThat(service.wakeCount.value).isEqualTo(0)
        assertThat(service.lastWakeReason.value).isEqualTo("None")

        service.stopListening()
    }

    @Test
    fun whenDeviceOwner_serviceAllowsListeningAndWaking() {
        val fakeDpc = FakeDevicePolicyController(deviceOwner = true)
        val service = WakeSensorService(context, devicePolicyController = fakeDpc)

        assertThat(service.isDeviceOwner()).isTrue()

        service.startListening()

        service.wakeUpScreen("intentional_wave")
        assertThat(service.wakeCount.value).isEqualTo(1)
        assertThat(service.lastWakeReason.value).isEqualTo("intentional_wave")

        service.stopListening()
    }

    @Test
    fun whenSettingsProvided_togglesReflectSettingsStore() = runTest {
        val fakeDpc = FakeDevicePolicyController(deviceOwner = true)
        settingsStore.set(SettingsCatalog.SENSOR_WAVE_TO_WAKE_ENABLED, true)
        settingsStore.set(SettingsCatalog.SENSOR_POCKET_PROTECTION_ENABLED, false)

        val service = WakeSensorService(
            context = context,
            devicePolicyController = fakeDpc,
            settingsStore = settingsStore
        )

        assertThat(service.isWaveToWakeEnabled).isTrue()
        assertThat(service.isPocketProtectionEnabled).isFalse()
    }
}
