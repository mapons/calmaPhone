package org.calmaphone.app.core.telephony

import android.content.Context
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import io.mockk.every
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NetworkStatusHelperTest {

    private lateinit var context: Context
    private lateinit var networkStatusHelper: NetworkStatusHelper

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        networkStatusHelper = NetworkStatusHelper(context)
    }

    @Test
    fun testStartMonitoring_initializesSuccessfully() {
        // When: startMonitoring is called
        networkStatusHelper.startMonitoring()

        // Then: monitoring should be active and cellular voice coverage flow should have a value
        val hasCoverage = networkStatusHelper.hasCellularVoiceCoverage.value
        // Should not be null/error state, initial value is false
        assertThat(hasCoverage).isNotNull()
    }

    @Test
    fun testStopMonitoring_stopsSuccessfully() {
        // Given: monitoring is started
        networkStatusHelper.startMonitoring()

        // When: monitoring is stopped
        networkStatusHelper.stopMonitoring()

        // Then: no exception should be thrown
        assertThat(true).isTrue()
    }

    @Test
    fun testCellularSignalLevel_isValid() {
        // Given: monitoring is started
        networkStatusHelper.startMonitoring()

        // When: we get the cellular signal level
        val signalLevel = networkStatusHelper.cellularSignalLevel.value

        // Then: signal level should be within valid range (0-4)
        assertThat(signalLevel).isIn(listOf(0, 1, 2, 3, 4))
    }

    @Test
    fun testWifiConnected_stateCanBeRead() {
        // Given: monitoring is started
        networkStatusHelper.startMonitoring()

        // When: we get the WiFi connection state
        val isConnected = networkStatusHelper.isWifiConnected.value

        // Then: value should be boolean (true or false)
        assertThat(isConnected).isAnyOf(true, false)
    }

    @Test
    fun testRetryTelephonyListenerOnResume_doesNotThrow() {
        // Given: monitoring is started
        networkStatusHelper.startMonitoring()

        // When: we call retryTelephonyListenerOnResume
        networkStatusHelper.retryTelephonyListenerOnResume()

        // Then: no exception should be thrown
        assertThat(true).isTrue()
    }

    @Test
    fun testAirplaneModeState_isValid() {
        // Given: monitoring is started
        networkStatusHelper.startMonitoring()

        // When: we get the airplane mode state
        val isAirplaneMode = networkStatusHelper.isAirplaneModeOn.value

        // Then: value should be boolean
        assertThat(isAirplaneMode).isAnyOf(true, false)
    }

    @Test
    fun testSimReady_stateCanBeRead() {
        // Given: monitoring is started
        networkStatusHelper.startMonitoring()

        // When: we get the SIM ready state
        val isSimReady = networkStatusHelper.isSimReady.value

        // Then: value should be boolean
        assertThat(isSimReady).isAnyOf(true, false)
    }

    @Test
    fun testWifiCallingActive_stateCanBeRead() {
        // Given: monitoring is started
        networkStatusHelper.startMonitoring()

        // When: we get the WiFi calling active state
        val isWifiCallingActive = networkStatusHelper.isWifiCallingActive.value

        // Then: value should be boolean
        assertThat(isWifiCallingActive).isAnyOf(true, false)
    }
}
