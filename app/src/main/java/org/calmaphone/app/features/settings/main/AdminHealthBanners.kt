package org.calmaphone.app.features.settings.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.policy.features.health.CalmaWaDegradeReason
import org.calmaphone.app.core.settings.SettingsHealth
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.DangerRedLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber

@Composable
fun AdminHealthBanner(
    warningCount: Int,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val isHealthy = warningCount == 0
    val statusColor = if (isHealthy) SuccessGreen else if (warningCount >= 3) DangerRedLight else WarningAmber
    val statusIcon = if (isHealthy) Icons.Default.CheckCircle else Icons.Default.Warning

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppSurface)
            .border(1.5.dp, statusColor.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
            .clickable(enabled = !isHealthy) { onToggleExpand() }
            .padding(16.dp)
    ) {
        // T-213 R-11: texts get the full card width and the details chip moves below them.
        // Sharing one row with the chip left the title a half-width column, which under the
        // senior text floor and a large system font wrapped into seven short, airy lines.
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(statusColor.copy(alpha = 0.15f))
                        .border(1.dp, statusColor.copy(alpha = 0.3f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.admin_health_status_title),
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isHealthy) {
                            stringResource(R.string.admin_health_status_ok)
                        } else if (warningCount == 1) {
                            stringResource(R.string.admin_health_status_warning_singular)
                        } else {
                            stringResource(R.string.admin_health_status_warnings, warningCount)
                        },
                        color = if (isHealthy) SuccessGreen else statusColor,
                        fontSize = 13.sp
                    )
                }
            }
            if (!isHealthy) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .align(Alignment.End)
                        .clip(RoundedCornerShape(8.dp))
                        .background(statusColor.copy(alpha = 0.15f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (isExpanded) R.string.admin_health_status_hide_details else R.string.admin_health_status_show_details
                        ),
                        color = statusColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * The launcher is no longer Android's Home app, which is the one thing that must be true.
 */
@Composable
fun HomeRoleWarningCard(
    hasLostHomeRole: Boolean,
    onRequestHomeRole: () -> Unit
) {
    if (!hasLostHomeRole) return

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF3E1F1F))
            .border(2.dp, DangerRed, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, tint = DangerRed, modifier = Modifier.size(30.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = stringResource(R.string.admin_alert_not_home_title),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.admin_alert_not_home_desc),
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
            Elevated3DButton(
                onClick = onRequestHomeRole,
                style = Button3DStyle.Danger,
                height = 50.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Home, null, tint = Color.White, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.admin_alert_not_home_action), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}

/**
 * T-132: the settings storage needs the caregiver.
 */
@Composable
fun SettingsHealthWarningCards(
    health: SettingsHealth,
    onAcknowledgeReset: () -> Unit,
    onAcknowledgeWriteFailure: () -> Unit
) {
    if (health.reset != null) {
        SettingsHealthWarningCard(
            title = stringResource(R.string.admin_alert_settings_reset_title),
            description = stringResource(R.string.admin_alert_settings_reset_desc),
            onAcknowledge = onAcknowledgeReset
        )
    }
    if (health.hasStorageProblem) {
        SettingsHealthWarningCard(
            title = stringResource(R.string.admin_alert_settings_storage_title),
            description = stringResource(R.string.admin_alert_settings_storage_desc),
            onAcknowledge = if (health.lastWriteFailureAtMs != null) onAcknowledgeWriteFailure else null
        )
    }
}

@Composable
fun SettingsHealthWarningCard(
    title: String,
    description: String,
    onAcknowledge: (() -> Unit)?
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF3E2723))
            .border(2.dp, WarningAmber, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, tint = WarningAmber, modifier = Modifier.size(30.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = description,
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
            if (onAcknowledge != null) {
                Elevated3DButton(
                    onClick = onAcknowledge,
                    style = Button3DStyle.Primary,
                    height = 50.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.common_understood), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

/**
 * Device admin was never granted, so the lock and wipe policies are inert.
 */
@Composable
fun DeviceAdminWarningCard(
    needsDeviceAdmin: Boolean,
    onRequestDeviceAdmin: () -> Unit
) {
    if (!needsDeviceAdmin) return

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF3E2723))
            .border(2.dp, WarningAmber, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.PowerSettingsNew, null, tint = WarningAmber, modifier = Modifier.size(30.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = stringResource(R.string.admin_alert_screen_off_disabled_title),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.admin_alert_screen_off_disabled_desc),
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
            Elevated3DButton(
                onClick = onRequestDeviceAdmin,
                style = Button3DStyle.Primary,
                height = 50.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.admin_alert_screen_off_disabled_action), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}

/**
 * T-134: screen pinning is configured ON by caregiver, but containment is not active.
 */
@Composable
fun ScreenPinningWarningCard(
    onReArmPinning: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF3E2723))
            .border(2.dp, WarningAmber, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Security, null, tint = WarningAmber, modifier = Modifier.size(30.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = stringResource(R.string.admin_alert_pinning_not_engaged_title),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.admin_alert_pinning_not_engaged_desc),
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
            Elevated3DButton(
                onClick = onReArmPinning,
                style = Button3DStyle.Primary,
                height = 50.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.admin_alert_pinning_not_engaged_action),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}
