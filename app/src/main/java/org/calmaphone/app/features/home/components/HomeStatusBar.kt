package org.calmaphone.app.features.home.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.core.designsystem.BatteryIndicatorIcon
import org.calmaphone.app.core.designsystem.CellularSignalBars
import org.calmaphone.app.core.designsystem.longPressGate
import org.calmaphone.app.core.designsystem.seniorClickable
import org.calmaphone.app.core.theme.TextSize

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import org.calmaphone.app.core.theme.Radius
import org.calmaphone.app.core.theme.TouchTarget
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import org.calmaphone.app.core.theme.ControlBorder
import org.calmaphone.app.core.theme.ControlIcon
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.StatusActive
import org.calmaphone.app.core.theme.StatusInactive
import org.calmaphone.app.core.theme.DangerRedLight
import org.calmaphone.app.core.theme.LocalAppPalette
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import androidx.compose.ui.res.stringResource
import org.calmaphone.app.R


@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeStatusBar(
    batteryPercentage: Int,
    isCharging: Boolean,
    isWifiConnected: Boolean,
    hasCellularCoverage: Boolean,
    cellularSignalLevel: Int,
    timeString: String,
    dateString: String,
    isSilenceActive: Boolean,
    silenceRemainingMinutes: Int?,
    /** L-03: false hides the button entirely, which is what the caregiver's switch means. */
    showSilenceButton: Boolean,
    onNavigateToAdmin: () -> Unit,
    onSilenceClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalAppPalette.current.isDark
    val statusGreen = StatusActive
    val statusInactive = StatusInactive

    // Subtle settings and silence button styling: rounded 12dp border, identical squares (T-219)
    val settingsBorderColor = ControlBorder
    val settingsIconColor = ControlIcon

    val silenceBorderColor = if (isSilenceActive) WarningAmber.copy(alpha = 0.85f) else settingsBorderColor
    val silenceIconColor = if (isSilenceActive) WarningAmber else settingsIconColor
    val silenceBgColor = if (isSilenceActive) WarningAmber.copy(alpha = 0.15f) else Color.Transparent

    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    // If NO notch: clock sits right at the top edge (y = 0 relative to Box).
    // If notch present: clock sits right below the notch with a minimal margin (2.dp).
    val clockTopPadding = if (cutoutTop > 0.dp) {
        (cutoutTop - 6.dp + 2.dp).coerceAtLeast(0.dp)
    } else {
        0.dp
    }

    // T-219: the side columns start below the system status-bar strip. The bar is hidden, but
    // Android still draws its privacy indicators there (green microphone, camera or location
    // chip, top right) and they landed on top of Calma's battery icon.
    val statusBarTop = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    val sideColumnsTop = (statusBarTop - HEADER_TOP_PADDING).coerceAtLeast(0.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = HEADER_TOP_PADDING, bottom = 2.dp)
    ) {
        // 1. Center: Time & Date
        // Elevated to the top if no notch, or right below the notch if present.
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = clockTopPadding, start = 68.dp, end = 68.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = timeString.ifEmpty { "--:--" },
                color = TextPrimary,
                fontSize = 50.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                letterSpacing = (-1).sp,
                lineHeight = 52.sp,
                maxLines = 1
            )

            // T-214 (P-14): a second line rather than "Viernes, 23 de octub..." on a 320 dp phone.
            Text(
                text = dateString,
                color = TextSecondary,
                fontSize = TextSize.label,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            // S-07 / T-304: the remaining minutes are shown under the date whenever silence is
            // active, so the countdown survives the icon-only silence button.
            if (isSilenceActive && silenceRemainingMinutes != null) {
                Text(
                    text = stringResource(R.string.home_silence_remaining, silenceRemainingMinutes),
                    color = WarningAmber,
                    fontSize = TextSize.label,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )
            }
        }

        // 2. Left: Antennas on top, Settings button directly below (elevated, no overlap)
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = sideColumnsTop),
            horizontalAlignment = Alignment.Start
        ) {
            // Wi-Fi and Cellular signal icons. T-219: the same height as the battery row opposite,
            // so the settings and silence buttons below them line up.
            Row(
                modifier = Modifier.height(STATUS_ROW_HEIGHT),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isWifiConnected) {
                    Icon(
                        imageVector = Icons.Default.Wifi,
                        contentDescription = stringResource(R.string.cd_wifi_connected),
                        tint = statusGreen,
                        modifier = Modifier.size(22.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.WifiOff,
                        contentDescription = stringResource(R.string.cd_wifi_off),
                        tint = statusInactive,
                        modifier = Modifier.size(22.dp)
                    )
                }

                CellularSignalBars(
                    hasCoverage = hasCellularCoverage,
                    level = cellularSignalLevel,
                    activeColor = statusGreen,
                    inactiveColor = statusInactive,
                    modifier = Modifier.size(width = 20.dp, height = 18.dp)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Settings button: the same square as the silence button opposite (T-219; it was 48dp
            // against the silence button's 64dp), with a 12dp rounded corner, border, subtle tint.
            //
            // L-02: a sustained press, as the product has always specified. This was a plain tap
            // on a 46dp target sitting on the senior's Home screen, one accidental brush away
            // from the PIN prompt -- and the PIN prompt is where a confused user starts guessing,
            // spends the lockout attempts, and ends up locked out of a phone that was working.
            // The gate is the same one guarding the SOS tile, so the two critical controls on
            // this screen now behave alike.
            Box(
                modifier = Modifier
                    .size(TouchTarget.comfortable)
                    .clip(RoundedCornerShape(Radius.control))
                    .border(1.5.dp, settingsBorderColor, RoundedCornerShape(Radius.control))
                    .longPressGate(holdMillis = 1500L, onActivated = onNavigateToAdmin),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = stringResource(R.string.cd_settings),
                    tint = settingsIconColor,
                    modifier = Modifier.size(HEADER_ICON_SIZE)
                )
            }
        }

        // 3. Right: Battery on top, Power Off button directly below (elevated, no overlap)
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = sideColumnsTop),
            horizontalAlignment = Alignment.End
        ) {
            // Battery percentage + icon
            Row(
                modifier = Modifier.height(STATUS_ROW_HEIGHT),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.battery_percentage, batteryPercentage),
                    color = statusGreen,
                    fontSize = TextSize.status,
                    lineHeight = TextSize.status,
                    fontWeight = FontWeight.Black,
                    maxLines = 1
                )

                BatteryIndicatorIcon(
                    percentage = batteryPercentage,
                    isCharging = isCharging,
                    color = statusGreen,
                    modifier = Modifier.size(width = 30.dp, height = 15.dp)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            // T-202 / S-07: Silence Button (>=64dp touch target, labelled, state-true icon, live countdown)
            if (showSilenceButton) {
                val silenceDescription = stringResource(
                    if (isSilenceActive) R.string.cd_sound_silenced else R.string.cd_silence_sound
                )

                Box(
                    modifier = Modifier
                        .size(TouchTarget.comfortable)
                        .clip(RoundedCornerShape(Radius.control))
                        .background(silenceBgColor)
                        .border(1.5.dp, silenceBorderColor, RoundedCornerShape(Radius.control))
                        .seniorClickable(onClick = onSilenceClick)
                        .semantics {
                            role = Role.Button
                            this.contentDescription = silenceDescription
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isSilenceActive) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        tint = silenceIconColor,
                        modifier = Modifier.size(HEADER_ICON_SIZE)
                    )
                }
            }
        }
    }
}

private val HEADER_TOP_PADDING = 6.dp

/** Height of the signal and battery rows, so both side columns start their button at one height. */
private val STATUS_ROW_HEIGHT = 32.dp

/** The icon inside the settings and silence buttons. */
private val HEADER_ICON_SIZE = 26.dp
