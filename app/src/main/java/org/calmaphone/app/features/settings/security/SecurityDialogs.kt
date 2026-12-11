package org.calmaphone.app.features.settings.security

import android.app.Activity
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.HideSystemBarsInDialog
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import org.calmaphone.app.features.settings.viewmodel.AdminSecurityViewModel
import kotlinx.coroutines.launch

@Composable
fun RebootConfirmationDialog(
    viewModel: AdminSecurityViewModel,
    onDismiss: () -> Unit,
    onRebootFailed: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.security_reboot_dialog_title), color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            HideSystemBarsInDialog()
            Text(stringResource(R.string.security_reboot_dialog_msg), color = TextSecondary)
        },
        confirmButton = {
            Elevated3DButton(
                onClick = {
                    onDismiss()
                    val success = viewModel.rebootDevice(context as? Activity)
                    if (!success) {
                        onRebootFailed()
                    }
                },
                style = Button3DStyle.Surface,
                height = 46.dp
            ) {
                Text(stringResource(R.string.security_reboot_now), color = WarningAmber, fontWeight = FontWeight.Black)
            }
        },
        dismissButton = {
            Elevated3DButton(onClick = onDismiss, style = Button3DStyle.Surface, height = 46.dp) {
                Text(stringResource(R.string.action_cancel), color = TextPrimary)
            }
        },
        containerColor = AppSurface
    )
}

@Composable
fun RebootFailedDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.security_reboot_failed_title), color = DangerRed, fontWeight = FontWeight.Bold) },
        text = {
            HideSystemBarsInDialog()
            Text(stringResource(R.string.security_reboot_failed_msg), color = TextSecondary)
        },
        confirmButton = {
            Elevated3DButton(
                onClick = onDismiss,
                style = Button3DStyle.Surface,
                height = 46.dp
            ) {
                Text(stringResource(R.string.common_ok), color = TextPrimary)
            }
        },
        containerColor = AppSurface
    )
}

@Composable
fun ShutdownConfirmationDialog(
    viewModel: AdminSecurityViewModel,
    onDismiss: () -> Unit,
    onPowerMenuEnabled: () -> Unit,
    onShutdownFailed: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.security_power_off_dialog_title), color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            HideSystemBarsInDialog()
            Text(stringResource(R.string.security_power_off_dialog_msg), color = TextSecondary)
        },
        confirmButton = {
            Elevated3DButton(
                onClick = {
                    onDismiss()
                    val success = viewModel.requestShutdownOrPowerMenu(context as? Activity)
                    if (success) {
                        onPowerMenuEnabled()
                    } else {
                        onShutdownFailed()
                    }
                },
                style = Button3DStyle.Danger,
                height = 46.dp
            ) {
                Text(stringResource(R.string.security_power_off_action), color = Color.White, fontWeight = FontWeight.Black)
            }
        },
        dismissButton = {
            Elevated3DButton(onClick = onDismiss, style = Button3DStyle.Surface, height = 46.dp) {
                Text(stringResource(R.string.action_cancel), color = TextPrimary)
            }
        },
        containerColor = AppSurface
    )
}

@Composable
fun PowerMenuEnabledDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.security_power_off_instructions_title), color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            HideSystemBarsInDialog()
            Text(stringResource(R.string.security_power_off_instructions_msg), color = TextSecondary)
        },
        confirmButton = {
            Elevated3DButton(
                onClick = onDismiss,
                style = Button3DStyle.Primary,
                height = 46.dp
            ) {
                Text(stringResource(R.string.common_ok), color = Color.White)
            }
        },
        containerColor = AppSurface
    )
}

@Composable
fun ShutdownFailedDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.security_power_off_failed_title), color = DangerRed, fontWeight = FontWeight.Bold) },
        text = {
            HideSystemBarsInDialog()
            Text(stringResource(R.string.security_power_off_failed_msg), color = TextSecondary)
        },
        confirmButton = {
            Elevated3DButton(
                onClick = onDismiss,
                style = Button3DStyle.Surface,
                height = 46.dp
            ) {
                Text(stringResource(R.string.common_ok), color = TextPrimary)
            }
        },
        containerColor = AppSurface
    )
}

@Composable
fun FactoryResetPinDialog(
    viewModel: AdminSecurityViewModel,
    onDismiss: () -> Unit,
    onPinVerified: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var masterPinInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.security_factory_reset_dialog_title), color = DangerRed, fontWeight = FontWeight.Bold) },
        text = {
            HideSystemBarsInDialog()
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.security_factory_reset_prompt),
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = masterPinInput,
                    onValueChange = { masterPinInput = it },
                    label = { Text(stringResource(R.string.admin_pin_title)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary)
                )
            }
        },
        confirmButton = {
            Elevated3DButton(
                onClick = {
                    scope.launch {
                        val valid = viewModel.verifyPin(masterPinInput)
                        if (valid) {
                            onDismiss()
                            onPinVerified()
                        } else {
                            Toast.makeText(context, context.getString(R.string.security_pin_incorrect), Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                style = Button3DStyle.Danger,
                height = 46.dp
            ) {
                Text(stringResource(R.string.action_continue), color = Color.White, fontWeight = FontWeight.Black)
            }
        },
        dismissButton = {
            Elevated3DButton(onClick = onDismiss, style = Button3DStyle.Surface, height = 46.dp) {
                Text(stringResource(R.string.action_cancel), color = TextPrimary)
            }
        },
        containerColor = AppSurface
    )
}

@Composable
fun FactoryResetFinalConfirmDialog(
    viewModel: AdminSecurityViewModel,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.security_final_warning_title), color = DangerRed, fontWeight = FontWeight.Bold) },
        text = {
            HideSystemBarsInDialog()
            Text(
                text = stringResource(R.string.security_factory_reset_warning),
                color = TextPrimary
            )
        },
        confirmButton = {
            Elevated3DButton(
                onClick = {
                    onDismiss()
                    viewModel.wipeDevice()
                },
                style = Button3DStyle.Danger,
                height = 46.dp
            ) {
                Text(stringResource(R.string.security_yes_reset_all), color = Color.White, fontWeight = FontWeight.Black)
            }
        },
        dismissButton = {
            Elevated3DButton(onClick = onDismiss, style = Button3DStyle.Surface, height = 46.dp) {
                Text(stringResource(R.string.action_cancel), color = TextPrimary)
            }
        },
        containerColor = AppSurface
    )
}

@Composable
fun ClearDeviceOwnerPinDialog(
    viewModel: AdminSecurityViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var masterPinInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.security_deactivate_device_owner_title), color = WarningAmber, fontWeight = FontWeight.Bold) },
        text = {
            HideSystemBarsInDialog()
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.security_deactivate_device_owner_msg),
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = masterPinInput,
                    onValueChange = { masterPinInput = it },
                    label = { Text(stringResource(R.string.admin_pin_title)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary)
                )
            }
        },
        confirmButton = {
            Elevated3DButton(
                onClick = {
                    scope.launch {
                        val valid = viewModel.verifyPin(masterPinInput)
                        if (valid) {
                            onDismiss()
                            viewModel.clearDeviceOwnerAndResetLauncher(context as? Activity)
                            Toast.makeText(context, context.getString(R.string.security_device_owner_cleared), Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(context, context.getString(R.string.security_pin_incorrect), Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                style = Button3DStyle.Surface,
                height = 46.dp
            ) {
                Text(stringResource(R.string.security_deactivate_action), color = WarningAmber, fontWeight = FontWeight.Black)
            }
        },
        dismissButton = {
            Elevated3DButton(onClick = onDismiss, style = Button3DStyle.Surface, height = 46.dp) {
                Text(stringResource(R.string.action_cancel), color = TextPrimary)
            }
        },
        containerColor = AppSurface
    )
}

@Composable
fun CleanUninstallPinDialog(
    viewModel: AdminSecurityViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var masterPinInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.security_uninstall_confirm_title), color = DangerRed, fontWeight = FontWeight.Bold) },
        text = {
            HideSystemBarsInDialog()
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.security_uninstall_confirm_msg),
                    color = TextSecondary
                )
                Text(
                    text = stringResource(R.string.security_uninstall_admin_warning),
                    color = WarningAmber,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = masterPinInput,
                    onValueChange = { masterPinInput = it },
                    label = { Text(stringResource(R.string.admin_pin_title)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary)
                )
            }
        },
        confirmButton = {
            Elevated3DButton(
                onClick = {
                    scope.launch {
                        val valid = viewModel.verifyPin(masterPinInput)
                        if (valid) {
                            onDismiss()
                            (context as? Activity)?.let { act ->
                                viewModel.performCleanUninstall(act)
                            }
                        } else {
                            Toast.makeText(context, context.getString(R.string.security_pin_incorrect), Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                style = Button3DStyle.Danger,
                height = 46.dp
            ) {
                Text(
                    text = if (viewModel.wasInstalledFromPlay()) stringResource(R.string.security_open_play) else stringResource(R.string.security_uninstall),
                    color = Color.White,
                    fontWeight = FontWeight.Black
                )
            }
        },
        dismissButton = {
            Elevated3DButton(onClick = onDismiss, style = Button3DStyle.Surface, height = 46.dp) {
                Text(stringResource(R.string.action_cancel), color = TextPrimary)
            }
        },
        containerColor = AppSurface
    )
}
