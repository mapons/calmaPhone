package org.calmaphone.app.features.settings.security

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
fun WipeFailedDialog(
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.security_factory_reset_title), color = DangerRed, fontWeight = FontWeight.Bold) },
        text = {
            HideSystemBarsInDialog()
            Text(stringResource(R.string.security_wipe_failed), color = TextPrimary)
        },
        confirmButton = {
            Elevated3DButton(onClick = onDismiss, style = Button3DStyle.Surface, height = 46.dp) {
                Text(stringResource(R.string.common_ok), color = TextPrimary, fontWeight = FontWeight.Bold)
            }
        },
        containerColor = AppSurface
    )
}

@Composable
fun MaintenanceModePinDialog(
    viewModel: AdminSecurityViewModel,
    onDismiss: () -> Unit,
    onPinVerified: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pinInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.security_maintenance_mode_title), color = WarningAmber, fontWeight = FontWeight.Bold) },
        text = {
            HideSystemBarsInDialog()
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.security_maintenance_mode_desc),
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it },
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
                        val valid = viewModel.verifyPin(pinInput)
                        if (valid) {
                            onDismiss()
                            onPinVerified()
                        } else {
                            Toast.makeText(context, context.getString(R.string.security_pin_incorrect), Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                style = Button3DStyle.Primary,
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
