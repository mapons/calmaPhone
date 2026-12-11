// PhoneStateListener is deprecated since Android 12, but project minSdk is 23:
// maintains both TelephonyCallback (API 31+) and legacy PhoneStateListener.
@file:Suppress("DEPRECATION")

package org.calmaphone.app.core.telephony

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.PhoneStateListener
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class NetworkStatusHelper(private val context: Context) {

    private val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val _isWifiConnected = MutableStateFlow(false)
    val isWifiConnected = _isWifiConnected.asStateFlow()

    private val _wifiSignalLevel = MutableStateFlow(0)
    val wifiSignalLevel = _wifiSignalLevel.asStateFlow()

    private val _isCellularDataConnected = MutableStateFlow(false)

    private val _hasCellularVoiceCoverage = MutableStateFlow(false)
    val hasCellularVoiceCoverage = _hasCellularVoiceCoverage.asStateFlow()

    private val _cellularSignalLevel = MutableStateFlow(0)
    val cellularSignalLevel = _cellularSignalLevel.asStateFlow()

    /**
     * K-05: airplane mode, watched explicitly.
     *
     * It used to be invisible: the radio simply reported no coverage, which the status bar drew
     * as empty bars -- the same picture as a basement. Airplane mode is the likeliest of the two
     * by far, because it is one tap away in the quick-settings tile behind the notification
     * shade, and unlike a dead spot somebody nearby can undo it in a second.
     */
    private val _isAirplaneModeOn = MutableStateFlow(false)
    val isAirplaneModeOn = _isAirplaneModeOn.asStateFlow()

    /** Whether a usable SIM is present, so "no SIM" can be told apart from "no signal". */
    private val _isSimReady = MutableStateFlow(true)
    val isSimReady = _isSimReady.asStateFlow()

    /** true if registered on Wi-Fi calling (VoWiFi / IWLAN): calls succeed without cellular coverage */
    private val _isWifiCallingActive = MutableStateFlow(false)
    val isWifiCallingActive = _isWifiCallingActive.asStateFlow()

    @Volatile
    private var isMonitoring = false
    private var defaultNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var wifiNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var cellularNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var telephonyCallback: Any? = null
    private var phoneStateListener: PhoneStateListener? = null
    private var airplaneModeReceiver: android.content.BroadcastReceiver? = null

    // Telephony listener registration retry state
    private var telephonyRegistrationRetryCount = 0
    private val maxTelephonyRetries = 3
    private var telephonyRegistrationScheduled = false

    private fun readAirplaneMode(): Boolean = try {
        android.provider.Settings.Global.getInt(
            context.contentResolver,
            android.provider.Settings.Global.AIRPLANE_MODE_ON,
            0
        ) == 1
    } catch (e: Exception) {
        false
    }

    @Synchronized
    fun startMonitoring() {
        if (isMonitoring) {
            checkCurrentNetworkState()
            return
        }
        isMonitoring = true

        // 1. Network monitoring (WiFi and mobile data)
        val cm = connectivityManager
        if (cm != null) {
            try {
                checkCurrentNetworkState()

                // Monitor default network
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    val defaultCb = object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: Network) {
                            checkCurrentNetworkState()
                        }

                        override fun onLost(network: Network) {
                            checkCurrentNetworkState()
                        }

                        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                            checkCurrentNetworkState()
                        }
                    }
                    defaultNetworkCallback = defaultCb
                    cm.registerDefaultNetworkCallback(defaultCb)
                }

                // Dedicated monitoring for the WiFi transport
                val wifiRequest = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .build()

                val wifiCb = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        checkCurrentNetworkState()
                    }

                    override fun onLost(network: Network) {
                        checkCurrentNetworkState()
                    }

                    override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                        checkCurrentNetworkState()
                    }
                }
                wifiNetworkCallback = wifiCb
                cm.registerNetworkCallback(wifiRequest, wifiCb)

                // Specific cellular transport monitoring (needed on Android 6/M, where
                // registerDefaultNetworkCallback is unavailable; harmless on newer versions)
                val cellularRequest = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                    .build()

                val cellularCb = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        checkCurrentNetworkState()
                    }

                    override fun onLost(network: Network) {
                        checkCurrentNetworkState()
                    }
                }
                cellularNetworkCallback = cellularCb
                cm.registerNetworkCallback(cellularRequest, cellularCb)
            } catch (e: Exception) {
                Log.e(TAG, "Error registering network monitoring", e)
            }
        }

        // 2. Airplane mode. ACTION_AIRPLANE_MODE_CHANGED is a protected system broadcast, so the
        //    receiver has to be exported to receive it.
        _isAirplaneModeOn.value = readAirplaneMode()
        try {
            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: Context?, intent: android.content.Intent?) {
                    _isAirplaneModeOn.value = readAirplaneMode()
                    checkCurrentNetworkState()
                }
            }
            androidx.core.content.ContextCompat.registerReceiver(
                context,
                receiver,
                android.content.IntentFilter(android.content.Intent.ACTION_AIRPLANE_MODE_CHANGED),
                androidx.core.content.ContextCompat.RECEIVER_EXPORTED
            )
            airplaneModeReceiver = receiver
        } catch (e: Exception) {
            Log.w(TAG, "Could not observe airplane mode", e)
        }

        // 3. Coverage and cellular signal level monitoring (0 to 4 bars)
        updateCellularState()

        telephonyRegistrationRetryCount = 0
        registerTelephonyListener()
    }

    private fun registerTelephonyListener() {
        val tm = telephonyManager
        if (tm == null) {
            Log.w(TAG, "TelephonyManager unavailable, cannot register listener")
            return
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
                abstract class MultiTelephonyCallback : TelephonyCallback(),
                    TelephonyCallback.ServiceStateListener,
                    TelephonyCallback.SignalStrengthsListener

                val multiCb = object : MultiTelephonyCallback() {
                    override fun onServiceStateChanged(serviceState: ServiceState) {
                        updateCellularState(serviceState)
                    }

                    override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                        updateCellularSignal(signalStrength)
                    }
                }
                telephonyCallback = multiCb
                tm.registerTelephonyCallback(context.mainExecutor, multiCb)
            } else {
                @Suppress("DEPRECATION")
                val listener = object : PhoneStateListener() {
                    @Deprecated("Deprecated in Java")
                    override fun onServiceStateChanged(serviceState: ServiceState?) {
                        updateCellularState(serviceState)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onSignalStrengthsChanged(signalStrength: SignalStrength?) {
                        updateCellularSignal(signalStrength)
                    }
                }
                phoneStateListener = listener
                tm.listen(
                    listener,
                    PhoneStateListener.LISTEN_SERVICE_STATE or PhoneStateListener.LISTEN_SIGNAL_STRENGTHS
                )
            }
            telephonyRegistrationRetryCount = 0
            telephonyRegistrationScheduled = false
            Log.d(TAG, "Telephony listener registered successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error registering telephony listener (attempt ${telephonyRegistrationRetryCount + 1}/$maxTelephonyRetries)", e)
            telephonyRegistrationRetryCount++
            if (telephonyRegistrationRetryCount < maxTelephonyRetries && isMonitoring) {
                scheduleRetry()
            } else if (telephonyRegistrationRetryCount >= maxTelephonyRetries) {
                Log.e(TAG, "Telephony listener registration exhausted retries")
            }
        }
    }

    private fun scheduleRetry() {
        if (telephonyRegistrationScheduled) return
        telephonyRegistrationScheduled = true
        val delayMs = (20_000L * telephonyRegistrationRetryCount).coerceAtMost(60_000L)
        Log.d(TAG, "Scheduling telephony listener retry in ${delayMs}ms")
        Handler(Looper.getMainLooper()).postDelayed({
            if (isMonitoring && telephonyRegistrationRetryCount < maxTelephonyRetries) {
                telephonyRegistrationScheduled = false
                registerTelephonyListener()
            }
        }, delayMs)
    }

    @Synchronized
    fun stopMonitoring() {
        if (!isMonitoring) return
        isMonitoring = false

        val cm = connectivityManager
        if (cm != null) {
            try {
                defaultNetworkCallback?.let { cm.unregisterNetworkCallback(it) }
                wifiNetworkCallback?.let { cm.unregisterNetworkCallback(it) }
                cellularNetworkCallback?.let { cm.unregisterNetworkCallback(it) }
            } catch (e: Exception) {
                Log.e(TAG, "Error unregistering network callbacks", e)
            }
            defaultNetworkCallback = null
            wifiNetworkCallback = null
            cellularNetworkCallback = null
        }

        airplaneModeReceiver?.let {
            try {
                context.unregisterReceiver(it)
            } catch (e: Exception) {
                Log.d(TAG, "Airplane mode receiver already unregistered", e)
            }
        }
        airplaneModeReceiver = null

        val tm = telephonyManager
        if (tm != null) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (telephonyCallback as? TelephonyCallback)?.let { tm.unregisterTelephonyCallback(it) }
                } else {
                    phoneStateListener?.let { tm.listen(it, PhoneStateListener.LISTEN_NONE) }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error unregistering telephony listener", e)
            }
            telephonyCallback = null
            phoneStateListener = null
        }
    }

    /**
     * Retry telephony listener registration on app resume if it previously failed.
     * Resets the retry counter to allow fresh attempts.
     */
    fun retryTelephonyListenerOnResume() {
        if (!isMonitoring) return
        if (telephonyCallback != null || phoneStateListener != null) {
            // Already registered successfully
            return
        }
        Log.d(TAG, "Retrying telephony listener on app resume")
        telephonyRegistrationRetryCount = 0
        telephonyRegistrationScheduled = false
        registerTelephonyListener()
    }

    /**
     * Detects whether device is registered for Wi-Fi calling (VoWiFi / IWLAN).
     * Available through public API since Android 11 (API 30) via NetworkRegistrationInfo;
     * returns false on earlier versions (requires privileged APIs).
     */
    private fun detectWifiCalling(state: ServiceState?): Boolean {
        if (state == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return try {
            state.networkRegistrationInfoList.any { info ->
                info.transportType == android.telephony.AccessNetworkConstants.TRANSPORT_TYPE_WLAN &&
                        info.isRegistered
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * A-03: the last ServiceState the listener delivered.
     *
     * TelephonyManager.getServiceState only exists from API 26, so on Android 6 and 7
     * [safeServiceState] returned null -- and updateCellularState, which every connectivity
     * callback calls, then read that as "not in service" and blanked the coverage. Any Wi-Fi or
     * data event made the status bar flash "no coverage" until the next telephony callback
     * happened to arrive. The listener does supply a ServiceState on those versions; it was
     * simply thrown away after use.
     */
    @Volatile
    private var lastKnownServiceState: ServiceState? = null

    /**
     * Safe ServiceState read: the getter where it exists, otherwise the last one the listener
     * delivered.
     */
    @android.annotation.SuppressLint("MissingPermission")
    private fun safeServiceState(): ServiceState? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                telephonyManager?.serviceState ?: lastKnownServiceState
            } else {
                lastKnownServiceState
            }
        } catch (e: Exception) {
            lastKnownServiceState
        }
    }

    private fun isSimInsertedAndReady(): Boolean {
        return try {
            telephonyManager?.simState == TelephonyManager.SIM_STATE_READY
        } catch (e: Exception) {
            false
        }
    }

    private fun updateCellularState(serviceState: ServiceState? = null) {
        serviceState?.let { lastKnownServiceState = it }
        val simReady = isSimInsertedAndReady()
        _isSimReady.value = simReady
        if (!simReady) {
            _hasCellularVoiceCoverage.value = false
            _cellularSignalLevel.value = 0
            _isWifiCallingActive.value = false
            return
        }

        val state = serviceState ?: safeServiceState()
        _isWifiCallingActive.value = detectWifiCalling(state)

        val inService = state?.state == ServiceState.STATE_IN_SERVICE
        _hasCellularVoiceCoverage.value = inService
        if (!inService) {
            _cellularSignalLevel.value = 0
        } else {
            val level = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    telephonyManager?.signalStrength?.level ?: 3
                } else {
                    3
                }
            } catch (e: Exception) {
                3
            }
            _cellularSignalLevel.value = level.coerceIn(0, 4)
        }
    }

    private fun updateCellularSignal(signalStrength: SignalStrength?) {
        val simReady = isSimInsertedAndReady()
        if (!simReady) {
            _hasCellularVoiceCoverage.value = false
            _cellularSignalLevel.value = 0
            return
        }

        // If ServiceState cannot be read (Android <8 or error), assume in service
        // and evaluate signal level received in callback.
        val inService = safeServiceState()?.let { it.state == ServiceState.STATE_IN_SERVICE } ?: true

        if (!inService) {
            _hasCellularVoiceCoverage.value = false
            _cellularSignalLevel.value = 0
        } else {
            val level = signalStrength?.level ?: 0
            _cellularSignalLevel.value = level.coerceIn(0, 4)
            _hasCellularVoiceCoverage.value = level > 0
        }
    }

    fun checkCurrentNetworkState() {
        try {
            val cm = connectivityManager ?: return
            var hasWifi = false
            var hasCellular = false
            var wifiRssi = -100

            // 1. Check the active network
            val activeNetwork = cm.activeNetwork
            val activeCaps = cm.getNetworkCapabilities(activeNetwork)
            if (activeCaps != null) {
                if (activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    hasWifi = true
                }
                if (activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                    hasCellular = true
                }
            }

            // 2. Check all available networks
            val allNetworks = cm.allNetworks
            for (net in allNetworks) {
                val caps = cm.getNetworkCapabilities(net) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    hasWifi = true
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val transportInfo = caps.transportInfo
                        if (transportInfo is WifiInfo) {
                            wifiRssi = transportInfo.rssi
                        }
                    }
                }
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                    hasCellular = true
                }
            }

            _isWifiConnected.value = hasWifi
            _isCellularDataConnected.value = hasCellular && isSimInsertedAndReady()

            if (hasWifi) {
                if (wifiRssi == -100) {
                    @Suppress("DEPRECATION")
                    wifiRssi = wifiManager?.connectionInfo?.rssi ?: -60
                }
                val level = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    wifiManager?.calculateSignalLevel(wifiRssi) ?: 4
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.calculateSignalLevel(wifiRssi, 5)
                }
                _wifiSignalLevel.value = level.coerceIn(1, 4)
            } else {
                _wifiSignalLevel.value = 0
            }

            updateCellularState()
        } catch (e: Exception) {
            Log.e(TAG, "Error checking connectivity state", e)
        }
    }

    companion object {
        private const val TAG = "NetworkStatusHelper"
    }
}
