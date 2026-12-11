package org.calmaphone.app.features.settings.security

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.system.SystemSettingsNavigator
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.DangerRedLight
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber

/**
 * Power controls (reboot, shutdown) and Device Owner actions (factory reset, clear DO, uninstall).
 */
@Composable
fun DeviceOwnerActionsCard(
    isDeviceOwner: Boolean,
    isQrProvisioned: Boolean,
    isMaintenanceModeActive: Boolean = false,
    maintenanceExpiresAt: Long = 0L,
    onReboot: () -> Unit,
    onShutdown: () -> Unit,
    onFactoryReset: () -> Unit,
    onClearDeviceOwner: () -> Unit,
    onUninstall: () -> Unit,
    onEnterMaintenanceMode: () -> Unit = {},
    onExitMaintenanceMode: () -> Unit = {}
) {
    val context = LocalContext.current

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 4. Power Control (Reboot and Shutdown)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(AppSurface)
                .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.security_power_control_title), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Elevated3DButton(
                        onClick = onReboot,
                        style = Button3DStyle.Surface,
                        height = 48.dp,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Icon(Icons.Default.RestartAlt, null, tint = WarningAmber, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.security_reboot_action), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Black)
                    }

                    Elevated3DButton(
                        onClick = onShutdown,
                        style = Button3DStyle.Danger,
                        height = 48.dp,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Icon(Icons.Default.PowerSettingsNew, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.security_power_off_action), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Black)
                    }
                }
            }
        }

        // 5. Device Owner Mode Management and Uninstallation
        if (isDeviceOwner) {
            // DP-06: Maintenance Mode (Time-limited lift of Lock Task)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (isMaintenanceModeActive) Color(0xFF3E2723) else AppSurface)
                    .border(
                        1.5.dp,
                        if (isMaintenanceModeActive) WarningAmber else Color(0x33FFFFFF),
                        RoundedCornerShape(18.dp)
                    )
                    .padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AdminPanelSettings,
                            contentDescription = null,
                            tint = if (isMaintenanceModeActive) WarningAmber else Color(0xFF64B5F6),
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.security_maintenance_mode_title),
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (isMaintenanceModeActive) {
                        var currentTimeMs by remember { mutableStateOf(android.os.SystemClock.elapsedRealtime()) }
                        LaunchedEffect(isMaintenanceModeActive, maintenanceExpiresAt) {
                            while (true) {
                                currentTimeMs = android.os.SystemClock.elapsedRealtime()
                                delay(1000L)
                            }
                        }
                        val remainingMs = (maintenanceExpiresAt - currentTimeMs).coerceAtLeast(0L)
                        val minutes = (remainingMs / 1000) / 60
                        val seconds = (remainingMs / 1000) % 60
                        Text(
                            text = stringResource(R.string.security_maintenance_mode_active, minutes, seconds),
                            color = WarningAmber,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Elevated3DButton(
                            onClick = onExitMaintenanceMode,
                            style = Button3DStyle.Danger,
                            height = 48.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                stringResource(R.string.security_maintenance_mode_exit),
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.security_maintenance_mode_desc),
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                        Elevated3DButton(
                            onClick = onEnterMaintenanceMode,
                            style = Button3DStyle.Surface,
                            height = 48.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                stringResource(R.string.security_maintenance_mode_enter),
                                color = TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }
            }

            // Primary Device Owner Reset: 2-step Factory Reset
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF3E2723))
                    .border(1.5.dp, DangerRed, RoundedCornerShape(18.dp))
                    .padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.DeleteForever, null, tint = DangerRedLight, modifier = Modifier.size(26.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.security_factory_reset_title),
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = stringResource(R.string.security_factory_reset_owner_desc),
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    Elevated3DButton(
                        onClick = onFactoryReset,
                        style = Button3DStyle.Danger,
                        height = 50.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.DeleteForever, null, tint = Color.White, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.security_factory_reset_action), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Black)
                    }
                }
            }

            // Developer Option (ADB provisioned only)
            if (!isQrProvisioned) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(AppSurface)
                        .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                        .padding(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.security_adb_options_title),
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.security_adb_options_desc),
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                        Elevated3DButton(
                            onClick = onClearDeviceOwner,
                            style = Button3DStyle.Surface,
                            height = 48.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.AdminPanelSettings, null, tint = WarningAmber, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.security_remove_device_owner_adb), color = WarningAmber, fontSize = 13.sp, fontWeight = FontWeight.Black)
                        }
                    }
                }
            }
        } else {
            // Standard Mode (no Device Owner)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Elevated3DButton(
                    onClick = {
                        SystemSettingsNavigator.openChooseHomeApp(context)
                    },
                    style = Button3DStyle.Surface,
                    height = 50.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Home, null, tint = WarningAmber, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.security_choose_other_home), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Black)
                }

                Elevated3DButton(
                    onClick = onUninstall,
                    style = Button3DStyle.Danger,
                    height = 50.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Delete, null, tint = Color.White, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.security_uninstall_app).uppercase(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Black)
                }
            }
        }
    }
}
