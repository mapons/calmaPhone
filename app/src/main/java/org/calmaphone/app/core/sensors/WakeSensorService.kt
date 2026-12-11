package org.calmaphone.app.core.sensors

import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import org.calmaphone.app.core.contracts.IDevicePolicyController
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Service managing wake gestures (wave to wake, pocket detection).
 * Strictly restricted to Device Owner mode; under no circumstances should it work in normal mode.
 * Balances wake responsiveness with battery optimization (Doze / Deep Sleep).
 */
class WakeSensorService(
    private val context: Context,
    private val devicePolicyController: IDevicePolicyController? = null,
    private val settingsStore: SettingsStore? = null,
    private val coroutineScope: CoroutineScope? = (context.applicationContext as? AppContainerProvider)?.container?.appScope
) : SensorEventListener {

    fun isDeviceOwner(): Boolean {
        if (devicePolicyController != null) {
            return devicePolicyController.isDeviceOwner()
        }
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        return dpm?.isDeviceOwnerApp(context.packageName) == true
    }

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager

    private var proximitySensor: Sensor? = null
    private var accelerometer: Sensor? = null
    private var lightSensor: Sensor? = null

    private var isListening = false
    val isListeningActive: Boolean get() = isListening
    private var isScreenInteractive = true

    // Proximity gesture state
    private var isCovered = false
    private var coveredTimestamp = 0L
    private var screenOffTimestamp = 0L

    // Accelerometer history for dynamic motion detection
    private var lastAccelX = 0f
    private var lastAccelY = 0f
    private var lastAccelZ = 9.8f
    private var wasResting = true

    // Disabled by default: strictly reserved for Device Owner mode
    var isWaveToWakeEnabled = false
        get() = if (isDeviceOwner()) field else false
        set(value) {
            field = if (isDeviceOwner()) value else false
            adjustSensorListeners()
        }

    // Default disabled: see WakeSensorService.LIFT_TO_WAKE_AVAILABLE
    var isLiftToWakeEnabled = false
        get() = if (isDeviceOwner()) field else false
        set(value) {
            field = if (isDeviceOwner()) value else false
            adjustSensorListeners()
        }

    var isPocketProtectionEnabled = false
        get() = if (isDeviceOwner()) field else false
        set(value) {
            field = if (isDeviceOwner()) value else false
            adjustSensorListeners()
        }

    var waveMinMs: Int = 80
    var waveMaxMs: Int = 1400
    var liftYMin: Float = 5.5f
    var liftMotionThreshold: Float = 1.5f
    var screenOffCooldownMs: Int = 1500

    // Real-time telemetry flows for sensor diagnostics screen
    private val _proximityDistance = MutableStateFlow(0f)
    val proximityDistance: StateFlow<Float> = _proximityDistance.asStateFlow()

    private val _proximityMaxRange = MutableStateFlow(5f)
    val proximityMaxRange: StateFlow<Float> = _proximityMaxRange.asStateFlow()

    private val _isNear = MutableStateFlow(false)
    val isNear: StateFlow<Boolean> = _isNear.asStateFlow()

    private val _lastWaveDurationMs = MutableStateFlow(0L)
    val lastWaveDurationMs: StateFlow<Long> = _lastWaveDurationMs.asStateFlow()

    private val _accelX = MutableStateFlow(0f)
    val accelX: StateFlow<Float> = _accelX.asStateFlow()

    private val _accelY = MutableStateFlow(0f)
    val accelY: StateFlow<Float> = _accelY.asStateFlow()

    private val _accelZ = MutableStateFlow(9.8f)
    val accelZ: StateFlow<Float> = _accelZ.asStateFlow()

    private val _accelMagnitude = MutableStateFlow(9.8f)
    val accelMagnitude: StateFlow<Float> = _accelMagnitude.asStateFlow()

    private val _lightLux = MutableStateFlow(0f)
    val lightLux: StateFlow<Float> = _lightLux.asStateFlow()

    private val _wakeCount = MutableStateFlow(0)
    val wakeCount: StateFlow<Int> = _wakeCount.asStateFlow()

    private val _lastWakeReason = MutableStateFlow("None")
    val lastWakeReason: StateFlow<String> = _lastWakeReason.asStateFlow()

    // Screen state receiver for power optimization (Deep Sleep)
    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, intent: Intent?) {
            if (!isDeviceOwner()) {
                stopListening()
                return
            }
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    screenOffTimestamp = System.currentTimeMillis()
                    Log.d(TAG, "Screen off received -> adjusting sensors for Deep Sleep")
                    adjustSensorListeners()
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenInteractive = true
                    Log.d(TAG, "Screen on received -> adjusting sensors")
                    adjustSensorListeners()
                }
            }
        }
    }

    init {
        if (isDeviceOwner()) {
            proximitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
            accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
            isScreenInteractive = powerManager.isInteractive

            settingsStore?.let { store ->
                isWaveToWakeEnabled = store.now(SettingsCatalog.SENSOR_WAVE_TO_WAKE_ENABLED)
                isPocketProtectionEnabled = store.now(SettingsCatalog.SENSOR_POCKET_PROTECTION_ENABLED)
                coroutineScope?.launch {
                    store.flow(SettingsCatalog.SENSOR_WAVE_TO_WAKE_ENABLED).collect {
                        if (isDeviceOwner()) {
                            isWaveToWakeEnabled = it
                        }
                    }
                }
                coroutineScope?.launch {
                    store.flow(SettingsCatalog.SENSOR_POCKET_PROTECTION_ENABLED).collect {
                        if (isDeviceOwner()) {
                            isPocketProtectionEnabled = it
                        }
                    }
                }
            }
        }
    }

    fun startListening() {
        if (!isDeviceOwner()) {
            Log.w(TAG, "WakeSensorService is restricted to Device Owner mode; cannot start in normal mode")
            stopListening()
            return
        }
        if (isListening) return

        if (proximitySensor == null) {
            proximitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
            accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
            isScreenInteractive = powerManager.isInteractive
        }

        isListening = true

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(
            context,
            screenStateReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        adjustSensorListeners()
        Log.i(TAG, "WakeSensorService started")
    }

    fun stopListening() {
        if (!isListening) return
        isListening = false

        try {
            context.unregisterReceiver(screenStateReceiver)
        } catch (e: Exception) {
            Log.d(TAG, "screenStateReceiver already unregistered or not registered", e)
        }

        sensorManager.unregisterListener(this)
        Log.i(TAG, "WakeSensorService stopped")
    }

    /**
     * Power consumption optimization:
     * - Proximity: Hardware interrupt on-change sensor (~0% background consumption).
     * - Accelerometer: Disabled while screen is off to preserve Deep Sleep.
     * - Light: Disabled when screen is off to avoid continuous ADC sampling.
     */
    private fun adjustSensorListeners() {
        if (!isDeviceOwner()) {
            Log.w(TAG, "WakeSensorService adjusting sensors aborted: device is not in Device Owner mode")
            if (isListening) {
                stopListening()
            }
            return
        }
        if (!isListening) return

        sensorManager.unregisterListener(this)

        // 1. Proximity Sensor (Near 0 power - On Change)
        if (isWaveToWakeEnabled || isPocketProtectionEnabled || isScreenInteractive) {
            proximitySensor?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
            }
        }

        // 2. Accelerometer - Disabled to preserve battery (see [LIFT_TO_WAKE_AVAILABLE]).
        if (LIFT_TO_WAKE_AVAILABLE) {
            if (isScreenInteractive) {
                accelerometer?.let {
                    sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
                }
                lightSensor?.let {
                    sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
                }
            } else if (isLiftToWakeEnabled) {
                accelerometer?.let {
                    sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
                }
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (!isDeviceOwner() || event == null) return

        when (event.sensor.type) {
            Sensor.TYPE_PROXIMITY -> {
                val distance = event.values[0]
                val maxRange = event.sensor.maximumRange
                _proximityDistance.value = distance
                _proximityMaxRange.value = maxRange

                val currentlyNear = distance < maxRange
                _isNear.value = currentlyNear

                val now = System.currentTimeMillis()

                if (currentlyNear) {
                    // Hand just covered the sensor or phone entered pocket
                    if (!isCovered) {
                        isCovered = true
                        coveredTimestamp = now
                        Log.d(TAG, "Proximity sensor covered (NEAR)")
                    }
                } else {
                    // Sensor uncovered (FAR)
                    if (isCovered) {
                        val duration = now - coveredTimestamp
                        _lastWaveDurationMs.value = duration
                        isCovered = false
                        Log.d(TAG, "Proximity sensor uncovered (FAR) after $duration ms")

                        val cooldownPassed = (now - screenOffTimestamp) >= screenOffCooldownMs

                        if (cooldownPassed) {
                            if (duration in waveMinMs..waveMaxMs && isWaveToWakeEnabled) {
                                // Intentional wave gesture
                                wakeUpScreen("Wave to wake ($duration ms)")
                            } else if (duration > 2000L && isPocketProtectionEnabled) {
                                // Extracted from pocket/bag after extended duration
                                wakeUpScreen("Removed from pocket ($duration ms)")
                            }
                        } else {
                            Log.d(TAG, "Wake ignored due to cooldown (${now - screenOffTimestamp} ms < $screenOffCooldownMs ms)")
                        }
                    }
                }
            }

            Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]

                _accelX.value = x
                _accelY.value = y
                _accelZ.value = z

                val magnitude = sqrt((x * x + y * y + z * z).toDouble()).toFloat()
                _accelMagnitude.value = magnitude

                val deltaMotion = sqrt(
                    ((x - lastAccelX) * (x - lastAccelX) +
                     (y - lastAccelY) * (y - lastAccelY) +
                     (z - lastAccelZ) * (z - lastAccelZ)).toDouble()
                ).toFloat()

                // If device was resting horizontally (flat on desk or facing down in pocket)
                if (y < 3.0f && z > 6.0f) {
                    wasResting = true
                }

                val now = System.currentTimeMillis()
                val cooldownPassed = (now - screenOffTimestamp) >= screenOffCooldownMs

                // If lifted towards face (Y increases with sufficient dynamic motion while previously resting)
                if (isLiftToWakeEnabled && cooldownPassed && !isCovered) {
                    if (wasResting && y >= liftYMin && deltaMotion >= liftMotionThreshold) {
                        wasResting = false
                        wakeUpScreen("Lift to wake (Y=${"%.1f".format(y)}, Motion=${"%.1f".format(deltaMotion)})")
                    }
                }

                lastAccelX = x
                lastAccelY = y
                lastAccelZ = z
            }

            Sensor.TYPE_LIGHT -> {
                val lux = event.values[0]
                _lightLux.value = lux
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (!isDeviceOwner()) return
    }

    @Suppress("DEPRECATION")
    fun wakeUpScreen(reason: String) {
        if (!isDeviceOwner()) {
            Log.w(TAG, "Wake up screen ignored: device is not in Device Owner mode")
            return
        }

        if (isCovered && isPocketProtectionEnabled) {
            Log.d(TAG, "Wake aborted: proximity sensor covered")
            return
        }

        _lastWakeReason.value = reason
        _wakeCount.value = _wakeCount.value + 1

        try {
            if (!powerManager.isInteractive) {
                Log.d(TAG, "WAKING UP SCREEN! Reason: $reason")
                val wakeLock = powerManager.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "CalmaLauncher:WakeSensorLock"
                )
                wakeLock.acquire(3000)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error waking up screen", e)
        }
    }

    companion object {
        /**
         * Lift to wake toggle (accelerometer gesture).
         * Disabled to prevent CPU wake locks from draining battery during Doze / Deep Sleep.
         */
        const val LIFT_TO_WAKE_AVAILABLE = false

        private const val TAG = "WakeSensorService"
    }
}
