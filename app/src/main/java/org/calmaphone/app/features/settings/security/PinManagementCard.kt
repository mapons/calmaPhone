package org.calmaphone.app.features.settings.security

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.features.settings.viewmodel.AdminSecurityViewModel
import org.calmaphone.app.features.settings.viewmodel.PinChangeResult
import kotlinx.coroutines.launch

/**
 * Change Admin PIN button and dialog.
 */
@Composable
fun PinManagementCard(
    viewModel: AdminSecurityViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showChangePinDialog by remember { mutableStateOf(false) }
    var currentPinInput by remember { mutableStateOf("") }
    var newPinInput by remember { mutableStateOf("") }
    var pinErrorMessage by remember { mutableStateOf<String?>(null) }

    // 2. Change PIN
    Elevated3DButton(
        onClick = {
            currentPinInput = ""
            newPinInput = ""
            pinErrorMessage = null
            showChangePinDialog = true
        },
        style = Button3DStyle.Surface,
        height = 52.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Default.Security, null, tint = PrimaryBlueLight, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(stringResource(R.string.security_change_admin_pin_action), color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }

    if (showChangePinDialog) {
        AlertDialog(
            onDismissRequest = { showChangePinDialog = false },
            title = { Text(stringResource(R.string.security_change_pin_dialog_title), color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                HideSystemBarsInDialog()
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = currentPinInput,
                        onValueChange = { currentPinInput = it },
                        label = { Text(stringResource(R.string.security_current_or_master_pin)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary)
                    )
                    OutlinedTextField(
                        value = newPinInput,
                        onValueChange = { if (it.length <= 6) newPinInput = it },
                        label = { Text(stringResource(R.string.security_new_pin_field)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary)
                    )
                    if (pinErrorMessage != null) {
                        Text(pinErrorMessage!!, color = DangerRed, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Elevated3DButton(
                    onClick = {
                        scope.launch {
                            if (!viewModel.verifyPin(currentPinInput)) {
                                pinErrorMessage = context.getString(R.string.pin_error)
                                return@launch
                            }
                            when (viewModel.changePin(newPinInput, newPinInput)) {
                                is PinChangeResult.Success -> {
                                    Toast.makeText(context, context.getString(R.string.security_pin_changed), Toast.LENGTH_SHORT).show()
                                    showChangePinDialog = false
                                }
                                else -> {
                                    pinErrorMessage = context.getString(R.string.security_new_pin_prompt)
                                }
                            }
                        }
                    },
                    style = Button3DStyle.Success,
                    height = 46.dp
                ) {
                    Text(stringResource(R.string.action_save), color = Color.White, fontWeight = FontWeight.Black)
                }
            },
            dismissButton = {
                Elevated3DButton(onClick = { showChangePinDialog = false }, style = Button3DStyle.Surface, height = 46.dp) {
                    Text(stringResource(R.string.action_cancel), color = TextPrimary)
                }
            },
            containerColor = AppSurface
        )
    }
}
