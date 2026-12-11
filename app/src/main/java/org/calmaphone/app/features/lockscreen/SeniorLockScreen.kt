package org.calmaphone.app.features.lockscreen

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import org.calmaphone.app.core.designsystem.SeniorBannerDuration
import org.calmaphone.app.core.designsystem.SeniorBannerStyle
import org.calmaphone.app.core.designsystem.showSeniorBanner
import androidx.activity.compose.BackHandler
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.util.SeniorClock
import org.calmaphone.app.core.util.rememberMinuteTicker
import org.calmaphone.app.core.designsystem.SeniorHaptics
import org.calmaphone.app.core.data.CallHistoryEntry
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.DangerRedDark
import org.calmaphone.app.core.theme.LocalAppPalette
import org.calmaphone.app.core.theme.PrimaryBlueDark
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.StatusInactive
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.SuccessGreenDark
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.designsystem.BatteryIndicatorIcon
import org.calmaphone.app.core.designsystem.CellularSignalBars
import org.calmaphone.app.core.data.EmergencyContact
import org.calmaphone.app.core.policy.SosPolicy
import org.calmaphone.app.core.data.model.SimpleSms
import org.calmaphone.app.core.designsystem.longPressGate
import org.calmaphone.app.core.telephony.CallHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.Locale

@Composable
fun SeniorLockScreen(
    hasSecureLock: Boolean = false,
    onUnlock: () -> Unit,
    batteryPercentageOverride: Int? = null,
    isChargingOverride: Boolean? = null,
    recentMissedCallsOverride: List<CallHistoryEntry>? = null,
    unreadSmsOverride: List<SimpleSms>? = null,
    sosContactOverride: EmergencyContact? = null,
    sosButtonEnabledOverride: Boolean? = null,
    unlockDelayMs: Long = 120L,
    placeCall: (Context, String) -> Boolean = CallHelper::placeCall
) {
    val context = LocalContext.current
    val view = LocalView.current
    val container = LocalAppContainer.current

    val sosContactsJson by container.pinSecurityManager.userIdentityContactsJson
        .collectAsStateWithLifecycle(initialValue = "")
    val sosButtonEnabled by container.pinSecurityManager.isSosButtonEnabled
        .collectAsStateWithLifecycle(initialValue = sosButtonEnabledOverride ?: true)
    val resolvedSosContact = sosContactOverride?.takeIf { sosButtonEnabledOverride ?: true }
        ?: remember(sosButtonEnabledOverride, sosButtonEnabled, sosContactsJson) {
            SosPolicy.targetFromJson(sosButtonEnabledOverride ?: sosButtonEnabled, sosContactsJson)
        }

    BackHandler {
        // Guard kiosk mode: lock screen consumes Back button to prevent unintended dismissal
    }

    var currentTime by remember { mutableStateOf("") }
    var currentDate by remember { mutableStateOf("") }
    var batteryPercentage by remember(batteryPercentageOverride) {
        mutableIntStateOf(batteryPercentageOverride ?: 100)
    }
    var isCharging by remember(isChargingOverride) {
        mutableStateOf(isChargingOverride ?: false)
    }

    val pendingActivityRepo = container.pendingActivityRepository
    val pendingCounts by pendingActivityRepo.pendingCounts.collectAsStateWithLifecycle()

    val recentMissedCalls = recentMissedCallsOverride ?: pendingCounts.recentMissedCalls
    val unreadSmsList = unreadSmsOverride ?: pendingCounts.unreadSmsList

    val holdProgress = remember { Animatable(0f) }
    var isHolding by remember { mutableStateOf(false) }
    var isUnlocked by remember { mutableStateOf(false) }
    var isFailedAttempt by remember { mutableStateOf(false) }

    val is24HourFormat by container.pinSecurityManager.is24HourFormat.collectAsStateWithLifecycle(initialValue = true)

    val pulseScale = if (isFailedAttempt && !hasSecureLock) {
        val infiniteTransition = rememberInfiniteTransition(label = "FailedPulse")
        val scale by infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 400),
                repeatMode = RepeatMode.Reverse
            ),
            label = "PulseScale"
        )
        scale
    } else {
        1f
    }

    val blinkAlpha = remember { Animatable(1f) }
    LaunchedEffect(batteryPercentage, isCharging) {
        if (!isCharging && batteryPercentage <= 20) {
            blinkAlpha.animateTo(
                targetValue = 0.25f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 500),
                    repeatMode = RepeatMode.Reverse
                )
            )
        } else {
            blinkAlpha.snapTo(1f)
        }
    }

    val isWifiConnected by container.networkStatusHelper.isWifiConnected.collectAsStateWithLifecycle()
    val wifiSignalLevel by container.networkStatusHelper.wifiSignalLevel.collectAsStateWithLifecycle()
    val hasCellularVoiceCoverage by container.networkStatusHelper.hasCellularVoiceCoverage.collectAsStateWithLifecycle()
    val cellularSignalLevel by container.networkStatusHelper.cellularSignalLevel.collectAsStateWithLifecycle()

    DisposableEffect(context, batteryPercentageOverride, isChargingOverride) {
        if (batteryPercentageOverride != null || isChargingOverride != null) {
            return@DisposableEffect onDispose {}
        }
        val batteryReceiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0

                if (level >= 0 && scale > 0) {
                    batteryPercentage = (level * 100) / scale
                }
                isCharging = plugged > 0 ||
                    status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        ContextCompat.registerReceiver(context, batteryReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            context.unregisterReceiver(batteryReceiver)
        }
    }

    // L-07: driven by the system's minute tick, not a 1 s polling loop, and formatted the way
    // this locale writes a date rather than with a Spanish preposition quoted into the pattern.
    val lastTick = rememberMinuteTicker()
    LaunchedEffect(is24HourFormat, lastTick) {
        val now = Date(lastTick)
        currentTime = SeniorClock.formatTime(now, is24HourFormat)
        currentDate = SeniorClock.formatDate(now)
    }

    LaunchedEffect(isHolding, hasSecureLock) {
        if (!hasSecureLock) {
            if (isHolding && !isUnlocked) {
                isFailedAttempt = false
                holdProgress.animateTo(
                    targetValue = 1.0f,
                    animationSpec = tween(durationMillis = 1200)
                )
                if (holdProgress.value >= 0.96f) {
                    isUnlocked = true
                }
            } else if (!isUnlocked) {
                val currentVal = holdProgress.value
                if (currentVal in 0.05f..0.95f) {
                    isFailedAttempt = true
                    SeniorHaptics.reject(view)
                }
                holdProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 200)
                )
            }
        }
    }

    LaunchedEffect(isUnlocked) {
        if (isUnlocked) {
            SeniorHaptics.confirm(view)
            if (unlockDelayMs > 0L) {
                delay(unlockDelayMs)
            }
            onUnlock()
            // Reset after delay in case dismissal was cancelled by user
            delay(600)
            isUnlocked = false
        }
    }

    LaunchedEffect(isFailedAttempt) {
        if (isFailedAttempt) {
            delay(4000)
            isFailedAttempt = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                LockStatusRow(
                    currentTime = currentTime,
                    batteryPercentage = batteryPercentage,
                    isCharging = isCharging,
                    isWifiConnected = isWifiConnected,
                    wifiSignalLevel = wifiSignalLevel,
                    cellularSignalLevel = cellularSignalLevel,
                    hasCellularVoiceCoverage = hasCellularVoiceCoverage
                )

                Text(
                    text = currentDate,
                    color = TextSecondary,
                    fontSize = TextSize.label,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(16.dp))

                ChargingCard(
                    isCharging = isCharging,
                    batteryPercentage = batteryPercentage,
                    blinkAlpha = blinkAlpha
                )

                MissedCallsCard(recentMissedCalls = recentMissedCalls)

                UnreadSmsCard(unreadSmsList = unreadSmsList)
            }

            if (resolvedSosContact != null) {
                LockScreenSosButton(
                    contact = resolvedSosContact,
                    onSosActivated = {
                        val placed = placeCall(context, resolvedSosContact.phoneNumber)
                        if (!placed) {
                            android.util.Log.e("SeniorLockScreen", "Could not start SOS call")
                            context.showSeniorBanner(
                                messageRes = R.string.error_starting_sos,
                                style = SeniorBannerStyle.Error,
                                durationMillis = SeniorBannerDuration.LONG
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 8.dp)
                )
            }

            // Bottom Section: Padlock & Progress Bar
            val bottomModifier = if (hasSecureLock) {
                Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { _, dragAmount ->
                            if (dragAmount < -25f && !isUnlocked) {
                                isUnlocked = true
                            }
                        }
                    }
                    .padding(bottom = 24.dp)
            } else {
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = bottomModifier
            ) {
                AnimatedVisibility(
                    visible = isFailedAttempt && !hasSecureLock,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                            .graphicsLayer {
                                scaleX = pulseScale
                                scaleY = pulseScale
                            }
                            .clip(RoundedCornerShape(18.dp))
                            .background(DangerRedDark)
                            .border(2.dp, DangerRed, RoundedCornerShape(18.dp))
                            .padding(14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.TouchApp,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.lock_screen_hold_hint),
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                val progressPercent = (holdProgress.value * 100).toInt()
                val instructionText = when {
                    isUnlocked -> stringResource(R.string.lock_screen_unlocked).uppercase()
                    hasSecureLock -> stringResource(R.string.lock_screen_drag_hint).uppercase()
                    isHolding -> "$progressPercent%"
                    else -> stringResource(R.string.lock_screen_hold_hint).uppercase()
                }
                val instructionColor = when {
                    isUnlocked -> SuccessGreen
                    isHolding -> PrimaryBlueLight
                    else -> TextPrimary
                }

                Text(
                    text = instructionText,
                    color = instructionColor,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center,
                    letterSpacing = 0.5.sp
                )

                if (!hasSecureLock) {
                    Spacer(modifier = Modifier.height(14.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(18.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(AppSurfaceVariant)
                            .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(9.dp))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(holdProgress.value.coerceIn(0f, 1f))
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(PrimaryBlueLight, SuccessGreen)
                                    )
                                )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                val isLightTheme = !LocalAppPalette.current.isDark
                val buttonBg = when {
                    isUnlocked -> listOf(SuccessGreen, SuccessGreenDark)
                    isHolding -> listOf(PrimaryBlueLight, PrimaryBlueDark)
                    else -> if (isLightTheme) listOf(AppSurface, AppSurfaceVariant)
                    else listOf(AppSurfaceVariant, AppSurface)
                }
                val lockShadowColor = if (isLightTheme) Color(0xFFAEB8C6) else Color(0xFF07090C)
                val iconVector = if (isUnlocked) Icons.Default.LockOpen else Icons.Default.Lock
                val iconTint = if (isUnlocked || isHolding) Color.White else PrimaryBlueLight

                val padlockModifier = if (hasSecureLock) {
                    Modifier
                        .size(116.dp)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    if (!isUnlocked) {
                                        isUnlocked = true
                                    }
                                }
                            )
                        }
                } else {
                    Modifier
                        .size(116.dp)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    isHolding = true
                                    SeniorHaptics.tap(view)
                                    tryAwaitRelease()
                                    isHolding = false
                                }
                            )
                        }
                }

                // C-13: the padlock is a raw pointerInput, which produces NO accessibility node.
                // A TalkBack user therefore had no way to unlock a device they cannot leave: the
                // launcher is the Home app, under lock task, and this screen has no other exit.
                //
                // The gesture is deliberately left untouched. Making it a normal clickable would
                // turn the 1.2 s hold into a single tap and destroy the guard against accidental
                // unlocks from pocket contact or tremor. Semantics are added ALONGSIDE it, so a
                // screen reader gets a real Unlock action while touch keeps requiring the hold.
                //
                // mergeDescendants matters: without it the labelled Icon stays its own focusable
                // node and TalkBack focus can land on the non-actionable child instead.
                val unlockActionLabel = stringResource(R.string.lock_screen_unlock_action)
                val padlockLabel = stringResource(R.string.lock_screen_padlock_label)
                val unlockedLabel = stringResource(R.string.lock_screen_unlocked)
                val holdProgressLabel = stringResource(
                    R.string.lock_screen_hold_progress,
                    (holdProgress.value * 100).toInt()
                )

                Box(
                    modifier = padlockModifier.semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = if (isUnlocked) unlockedLabel else padlockLabel
                        if (isHolding) {
                            stateDescription = holdProgressLabel
                        }
                        if (!isUnlocked) {
                            onClick(label = unlockActionLabel) {
                                isUnlocked = true
                                true
                            }
                        }
                    }
                ) {
                    Box(
                        modifier = Modifier
                            .size(116.dp)
                            .offset(y = 8.dp)
                            .clip(CircleShape)
                            .background(lockShadowColor)
                    )

                    Box(
                        modifier = Modifier
                            .size(116.dp)
                            .offset { IntOffset(x = 0, y = if (isHolding) 6.dp.roundToPx() else 0) }
                            .clip(CircleShape)
                            .background(
                                Brush.verticalGradient(colors = buttonBg)
                            )
                            .drawBehind {
                                drawLine(
                                    color = Color(0x44FFFFFF),
                                    start = Offset(0f, 0f),
                                    end = Offset(size.width, 0f),
                                    strokeWidth = 3f
                                )
                            }
                            .border(
                                width = if (isHolding) 3.dp else 2.dp,
                                color = if (isHolding) SuccessGreen else Color(0x44FFFFFF),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = iconVector,
                            // Described by the padlock Box above, which owns the action.
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(54.dp)
                        )
                    }
                }
            }
        }
    }
}


/**
 * Clock, battery and signal, across the top of the lock screen.
 */
@Composable
private fun LockStatusRow(
    currentTime: String,
    batteryPercentage: Int,
    isCharging: Boolean,
    isWifiConnected: Boolean,
    wifiSignalLevel: Int,
    cellularSignalLevel: Int,
    hasCellularVoiceCoverage: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = currentTime,
            color = TextPrimary,
            fontSize = 44.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1
        )

        Spacer(modifier = Modifier.weight(1f))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val wifiColor = when {
                !isWifiConnected -> TextSecondary.copy(alpha = 0.35f)
                wifiSignalLevel >= 3 -> SuccessGreen
                wifiSignalLevel == 2 -> WarningAmber
                else -> DangerRed
            }
            Icon(
                imageVector = if (isWifiConnected) Icons.Default.Wifi else Icons.Default.WifiOff,
                contentDescription = stringResource(R.string.cd_wifi),
                tint = wifiColor,
                modifier = Modifier.size(22.dp)
            )

            CellularSignalBars(
                hasCoverage = hasCellularVoiceCoverage,
                level = cellularSignalLevel,
                activeColor = SuccessGreen,
                inactiveColor = StatusInactive,
                modifier = Modifier.size(width = 20.dp, height = 18.dp)
            )

            val batteryColor = when {
                isCharging -> SuccessGreen
                batteryPercentage <= 20 -> DangerRed
                batteryPercentage <= 40 -> WarningAmber
                else -> SuccessGreen
            }
            BatteryIndicatorIcon(
                percentage = batteryPercentage,
                isCharging = isCharging,
                color = batteryColor,
                modifier = Modifier.size(width = 30.dp, height = 15.dp)
            )
            Text(
                text = stringResource(R.string.battery_percentage, batteryPercentage),
                color = batteryColor,
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1
            )
        }
    }
}

/**
 * The charging state, which is the reassurance a senior looks for on a dark screen.
 */
@Composable
private fun ChargingCard(
    isCharging: Boolean,
    batteryPercentage: Int,
    blinkAlpha: Animatable<Float, AnimationVector1D>
) {
    if (isCharging) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF0F3920))
                .border(2.dp, SuccessGreen, RoundedCornerShape(16.dp))
                .padding(vertical = 8.dp, horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Bolt, null, tint = SuccessGreen, modifier = Modifier.size(26.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.battery_charging, batteryPercentage),
                    color = Color.White,
                    fontSize = TextSize.label,
                    fontWeight = FontWeight.Black
                )
            }
        }
    } else if (batteryPercentage <= 20) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = blinkAlpha.value }
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF4A0000))
                .border(2.dp, DangerRed, RoundedCornerShape(16.dp))
                .padding(vertical = 10.dp, horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, tint = Color.White, modifier = Modifier.size(28.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = stringResource(R.string.battery_low_warning, batteryPercentage),
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = stringResource(R.string.battery_charge_prompt),
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * Calls missed while the phone was locked.
 */
@Composable
private fun MissedCallsCard(recentMissedCalls: List<CallHistoryEntry>) {
    if (recentMissedCalls.isNotEmpty()) {
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF3B1515))
                .border(2.dp, DangerRed, RoundedCornerShape(16.dp))
                .padding(vertical = 10.dp, horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.CallMissed,
                    contentDescription = null,
                    tint = DangerRed,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    val totalMissed = recentMissedCalls.size
                    Text(
                        text = pluralStringResource(R.plurals.missed_calls_count, totalMissed, totalMissed),
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black
                    )
                    val senders = recentMissedCalls.take(2).joinToString(", ") { it.contactName }
                    Text(
                        text = stringResource(R.string.from_sender, senders),
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Messages waiting, shown before the phone is unlocked.
 */
@Composable
private fun UnreadSmsCard(unreadSmsList: List<SimpleSms>) {
    if (unreadSmsList.isNotEmpty()) {
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF0F263B))
                .border(2.dp, PrimaryBlueLight, RoundedCornerShape(16.dp))
                .padding(vertical = 10.dp, horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Chat,
                    contentDescription = null,
                    tint = PrimaryBlueLight,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    val totalSms = unreadSmsList.size
                    Text(
                        text = pluralStringResource(R.plurals.unread_messages_count, totalSms, totalSms),
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black
                    )
                    val senders = unreadSmsList.take(2).joinToString(", ") { it.senderName }
                    Text(
                        text = stringResource(R.string.from_sender, senders),
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * T-203 (S-08): Lock-screen SOS button.
 *
 * Dedicated, sustained-hold button visible only when an emergency contact is configured.
 * Uses the same 2 s [longPressGate] as the Home SOS tile, providing radial and linear fill
 * progress feedback while pressed, and dialing [CallHelper.placeCall] upon completion.
 */
@Composable
private fun LockScreenSosButton(
    contact: EmergencyContact,
    onSosActivated: () -> Unit,
    modifier: Modifier = Modifier
) {
    val trimmedName = contact.name.trim()
    val sosText = if (trimmedName.isNotEmpty()) {
        stringResource(R.string.sos_call_contact, trimmedName)
    } else {
        stringResource(R.string.sos_call_general)
    }
    val holdHint = if (trimmedName.isNotEmpty()) {
        stringResource(R.string.sos_hold_hint_contact, trimmedName)
    } else {
        stringResource(R.string.sos_hold_hint)
    }
    var holdProgress by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(DangerRedDark)
            .border(2.dp, DangerRed, RoundedCornerShape(16.dp))
            .longPressGate(
                holdMillis = 2000L,
                hintText = holdHint,
                onProgress = { holdProgress = it },
                onActivated = onSosActivated
            ),
        contentAlignment = Alignment.Center
    ) {
        // Linear fill animation during sustained hold
        if (holdProgress > 0f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                DangerRed.copy(alpha = 0.35f),
                                DangerRed.copy(alpha = 0.75f)
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(holdProgress.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(DangerRed.copy(alpha = 0.45f))
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (holdProgress > 0f) {
                    CircularProgressIndicator(
                        progress = { holdProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.size(36.dp),
                        color = Color.White,
                        strokeWidth = 3.dp,
                        trackColor = Color.White.copy(alpha = 0.2f)
                    )
                }
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = sosText,
                color = Color.White,
                fontSize = TextSize.label,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
