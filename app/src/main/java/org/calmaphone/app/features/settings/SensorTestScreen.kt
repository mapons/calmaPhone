package org.calmaphone.app.features.settings

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import org.calmaphone.app.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.contracts.IPinSecurityManager
import org.calmaphone.app.core.designsystem.contentColorFor3DStyle
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.admin.PinSecurityManager
import org.calmaphone.app.core.sensors.ScreenLockHelper
import org.calmaphone.app.core.sensors.WakeSensorService
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SensorTestScreen(
    onNavigateBack: () -> Unit
) {
    BackHandler { onNavigateBack() }

    val context = LocalContext.current
    val container = LocalAppContainer.current
    val sensorsScrollState = rememberScrollState()
    val sensorService = container.wakeSensorService
    val pinManager = container.pinSecurityManager
    val screenLockHelper = container.screenLockHelper
    val scope = rememberCoroutineScope()

    // Live telemetry
    val proximityDistance by sensorService.proximityDistance.collectAsState()
    val proximityMaxRange by sensorService.proximityMaxRange.collectAsState()
    val isNear by sensorService.isNear.collectAsState()

    val accelX by sensorService.accelX.collectAsState()
    val accelY by sensorService.accelY.collectAsState()
    val accelZ by sensorService.accelZ.collectAsState()
    val accelMagnitude by sensorService.accelMagnitude.collectAsState()

    val lightLux by sensorService.lightLux.collectAsState()
    val lastWaveDurationMs by sensorService.lastWaveDurationMs.collectAsState()
    val lastWakeReason by sensorService.lastWakeReason.collectAsState()
    val wakeCount by sensorService.wakeCount.collectAsState()

    // Saved tolerance settings
    val savedWaveMin by pinManager.waveMinMs.collectAsState(initial = 80)
    val savedWaveMax by pinManager.waveMaxMs.collectAsState(initial = 1400)
    val savedLiftY by pinManager.liftYMin.collectAsState(initial = 5.5f)
    val savedLiftMotion by pinManager.liftMotionThreshold.collectAsState(initial = 1.5f)
    val savedCooldown by pinManager.screenOffCooldownMs.collectAsState(initial = 1500)

    var waveMinSlider by remember(savedWaveMin) { mutableIntStateOf(savedWaveMin) }
    var waveMaxSlider by remember(savedWaveMax) { mutableIntStateOf(savedWaveMax) }
    var liftYSlider by remember(savedLiftY) { mutableFloatStateOf(savedLiftY) }
    var liftMotionSlider by remember(savedLiftMotion) { mutableFloatStateOf(savedLiftMotion) }
    var cooldownSlider by remember(savedCooldown) { mutableIntStateOf(savedCooldown) }

    // Synchronize sensor tolerances with active service
    LaunchedEffect(waveMinSlider, waveMaxSlider, liftYSlider, liftMotionSlider, cooldownSlider) {
        sensorService.waveMinMs = waveMinSlider
        sensorService.waveMaxMs = waveMaxSlider
        sensorService.liftYMin = liftYSlider
        sensorService.liftMotionThreshold = liftMotionSlider
        sensorService.screenOffCooldownMs = cooldownSlider
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.sensors_test_title),
                color = TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Black
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .scrollIndicatorColumn(sensorsScrollState)
                .verticalScroll(sensorsScrollState),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            WakeDiagnosticsCard(lastWakeReason = lastWakeReason, wakeCount = wakeCount)

            ProximityTelemetryCard(
                isNear = isNear,
                proximityDistance = proximityDistance,
                proximityMaxRange = proximityMaxRange,
                lastWaveDurationMs = lastWaveDurationMs,
                waveMinSlider = waveMinSlider,
                waveMaxSlider = waveMaxSlider
            )

            AccelerometerTelemetryCard(
                accelX = accelX,
                accelY = accelY,
                accelZ = accelZ,
                accelMagnitude = accelMagnitude,
                liftYSlider = liftYSlider
            )

            LightTelemetryCard(lightLux = lightLux)

            SensorToleranceCard(
                pinManager = pinManager,
                waveMinSlider = waveMinSlider,
                onWaveMinChange = { waveMinSlider = it },
                waveMaxSlider = waveMaxSlider,
                onWaveMaxChange = { waveMaxSlider = it },
                liftYSlider = liftYSlider,
                onLiftYChange = { liftYSlider = it },
                liftMotionSlider = liftMotionSlider,
                onLiftMotionChange = { liftMotionSlider = it },
                cooldownSlider = cooldownSlider,
                onCooldownChange = { cooldownSlider = it }
            )

            if (!sensorService.isDeviceOwner()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF3E2723))
                        .border(1.5.dp, WarningAmber, RoundedCornerShape(14.dp))
                        .padding(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = WarningAmber)
                        Text(
                            text = stringResource(R.string.sensor_test_device_owner_only),
                            color = Color.White,
                            fontSize = 14.sp
                        )
                    }
                }
            }

            // 6. Quick Test Button (Device Owner mode only)
            if (sensorService.isDeviceOwner()) {
                Elevated3DButton(
                    onClick = {
                        val locked = screenLockHelper.lockScreenNow()
                        if (!locked) {
                            Toast.makeText(context, context.getString(R.string.sensors_test_instruction), Toast.LENGTH_LONG).show()
                        }
                    },
                    style = Button3DStyle.Danger,
                    height = 64.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.PowerSettingsNew, null, tint = Color.White, modifier = Modifier.size(26.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.sensors_test_lock_action), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}


/**
 * What woke the screen last, and how many times.
 */
@Composable
private fun WakeDiagnosticsCard(lastWakeReason: String, wakeCount: Int) {
    // 1. Real-time Wake Diagnostics
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppSurfaceVariant)
            .border(2.dp, PrimaryBlueLight, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.sensors_last_wake_trigger), color = PrimaryBlueLight, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(lastWakeReason, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Black)
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(SuccessGreen)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(stringResource(R.string.sensors_trigger_count, wakeCount), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}

/**
 * Live proximity readings, against the wave window currently configured.
 */
@Composable
private fun ProximityTelemetryCard(
    isNear: Boolean,
    proximityDistance: Float,
    proximityMaxRange: Float,
    lastWaveDurationMs: Long,
    waveMinSlider: Int,
    waveMaxSlider: Int
) {
    // 2. Proximity Sensor Telemetry
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppSurface)
            .border(
                2.dp,
                if (isNear) DangerRed else SuccessGreen,
                RoundedCornerShape(18.dp)
            )
            .padding(14.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Sensors,
                        contentDescription = null,
                        tint = if (isNear) DangerRed else SuccessGreen,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.sensors_proximity_title), color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isNear) DangerRed.copy(alpha = 0.2f) else SuccessGreen.copy(alpha = 0.2f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (isNear) stringResource(R.string.sensortest_near) else stringResource(R.string.sensortest_far),
                        color = if (isNear) DangerRed else SuccessGreen,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(stringResource(R.string.sensortest_distance, "%.1f".format(proximityDistance), "%.1f".format(proximityMaxRange)), color = TextSecondary, fontSize = 14.sp)
                Text(
                    text = if (lastWaveDurationMs > 0) stringResource(R.string.sensortest_last_wave, lastWaveDurationMs) else stringResource(R.string.sensortest_last_wave_none),
                    color = if (lastWaveDurationMs in waveMinSlider..waveMaxSlider) SuccessGreen else WarningAmber,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Live accelerometer readings, against the lift threshold currently configured.
 */
@Composable
private fun AccelerometerTelemetryCard(
    accelX: Float,
    accelY: Float,
    accelZ: Float,
    accelMagnitude: Float,
    liftYSlider: Float
) {
    // Accelerometer Telemetry: hidden when lift-to-wake is disabled
    if (org.calmaphone.app.core.sensors.WakeSensorService.LIFT_TO_WAKE_AVAILABLE) {
        // 3. Accelerometer Telemetry
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(AppSurface)
                .border(2.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                .padding(14.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Smartphone,
                            contentDescription = null,
                            tint = PrimaryBlueLight,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.sensortest_accelerometer), color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                    val orientationState = when {
                        accelY >= liftYSlider -> stringResource(R.string.sensortest_orient_vertical)
                        accelZ >= 8.0f -> stringResource(R.string.sensortest_orient_flat)
                        accelZ <= -8.0f -> stringResource(R.string.sensortest_orient_face_down)
                        else -> stringResource(R.string.sensortest_orient_in_hand)
                    }
                    Text(orientationState, color = PrimaryBlueLight, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(stringResource(R.string.sensortest_accel_x, "%.2f".format(accelX)), color = TextSecondary, fontSize = 13.sp)
                        Text(stringResource(R.string.sensortest_accel_y, "%.2f".format(accelY)), color = if (accelY >= liftYSlider) SuccessGreen else TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Column {
                        Text(stringResource(R.string.sensortest_accel_z, "%.2f".format(accelZ)), color = TextSecondary, fontSize = 13.sp)
                        Text(stringResource(R.string.sensortest_accel_magnitude, "%.2f".format(accelMagnitude)), color = TextSecondary, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

/**
 * Live ambient light reading.
 */
@Composable
private fun LightTelemetryCard(lightLux: Float) {
    // 4. Light Sensor Telemetry
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppSurface)
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lightbulb, null, tint = WarningAmber, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.sensors_light_title), color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            val luxState = when {
                lightLux < 3f -> stringResource(R.string.sensortest_light_darkness)
                lightLux < 100f -> stringResource(R.string.sensortest_light_indoor)
                else -> stringResource(R.string.sensortest_light_bright)
            }
            Text("${"%.1f".format(lightLux)} lux ($luxState)", color = WarningAmber, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * The five tolerance sliders, and the button that persists them.
 */
@Composable
private fun SensorToleranceCard(
    pinManager: IPinSecurityManager,
    waveMinSlider: Int,
    onWaveMinChange: (Int) -> Unit,
    waveMaxSlider: Int,
    onWaveMaxChange: (Int) -> Unit,
    liftYSlider: Float,
    onLiftYChange: (Float) -> Unit,
    liftMotionSlider: Float,
    onLiftMotionChange: (Float) -> Unit,
    cooldownSlider: Int,
    onCooldownChange: (Int) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 5. Tolerance Sliders
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppSurface)
            .border(1.5.dp, PrimaryBlueLight.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Tune, null, tint = PrimaryBlueLight, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.sensors_tuning_title), color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Slider 1: Minimum Hand Wave
            Text(stringResource(R.string.sensortest_wave_min, waveMinSlider), color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Slider(
                value = waveMinSlider.toFloat(),
                onValueChange = { onWaveMinChange(it.roundToInt()) },
                valueRange = 40f..300f,
                steps = 12,
                colors = SliderDefaults.colors(thumbColor = PrimaryBlueLight, activeTrackColor = PrimaryBlueLight)
            )

            // Slider 2: Maximum Hand Wave
            Text(stringResource(R.string.sensortest_wave_max, waveMaxSlider), color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Slider(
                value = waveMaxSlider.toFloat(),
                onValueChange = { onWaveMaxChange(it.roundToInt()) },
                valueRange = 500f..2500f,
                steps = 19,
                colors = SliderDefaults.colors(thumbColor = PrimaryBlueLight, activeTrackColor = PrimaryBlueLight)
            )

            // Lift-to-wake gesture sliders hidden (accelerometer disabled).
            if (org.calmaphone.app.core.sensors.WakeSensorService.LIFT_TO_WAKE_AVAILABLE) {
                // Slider 3: Y Tilt for Lift
                Text(stringResource(R.string.sensortest_lift_y_min, "%.1f".format(liftYSlider)), color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Slider(
                    value = liftYSlider,
                    onValueChange = { onLiftYChange(it) },
                    valueRange = 4.0f..8.5f,
                    steps = 9,
                    colors = SliderDefaults.colors(thumbColor = PrimaryBlueLight, activeTrackColor = PrimaryBlueLight)
                )

                // Slider 4: Movement Sensitivity on Lift
                Text(stringResource(R.string.sensortest_motion_sensitivity, "%.1f".format(liftMotionSlider)), color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Slider(
                    value = liftMotionSlider,
                    onValueChange = { onLiftMotionChange(it) },
                    valueRange = 0.5f..4.0f,
                    steps = 14,
                    colors = SliderDefaults.colors(thumbColor = PrimaryBlueLight, activeTrackColor = PrimaryBlueLight)
                )
            }

            // Slider 5: Cooldown after turning off screen
            Text(stringResource(R.string.sensortest_cooldown, cooldownSlider), color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Slider(
                value = cooldownSlider.toFloat(),
                onValueChange = { onCooldownChange(it.roundToInt()) },
                valueRange = 500f..3500f,
                steps = 11,
                colors = SliderDefaults.colors(thumbColor = PrimaryBlueLight, activeTrackColor = PrimaryBlueLight)
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Elevated3DButton(
                    onClick = {
                        scope.launch {
                            pinManager.updateSensorTolerances(
                                waveMin = waveMinSlider,
                                waveMax = waveMaxSlider,
                                liftY = liftYSlider,
                                liftMotion = liftMotionSlider,
                                cooldownMs = cooldownSlider
                            )
                            Toast.makeText(context, context.getString(R.string.sensors_save_calibration), Toast.LENGTH_SHORT).show()
                        }
                    },
                    style = Button3DStyle.Success,
                    height = 54.dp,
                    modifier = Modifier
                        .weight(1.5f)
                        .fillMaxHeight()
                ) {
                    Text(stringResource(R.string.sensors_save_calibration), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black)
                }

                Elevated3DButton(
                    onClick = {
                        onWaveMinChange(80)
                        onWaveMaxChange(1400)
                        onLiftYChange(5.5f)
                        onLiftMotionChange(1.5f)
                        onCooldownChange(1500)
                        scope.launch {
                            pinManager.updateSensorTolerances(80, 1400, 5.5f, 1.5f, 1500)
                        }
                    },
                    style = Button3DStyle.Surface,
                    height = 54.dp,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Text(stringResource(R.string.action_default), color = contentColorFor3DStyle(Button3DStyle.Surface), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
