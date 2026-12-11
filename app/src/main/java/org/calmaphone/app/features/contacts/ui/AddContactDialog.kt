package org.calmaphone.app.features.contacts.ui

import androidx.compose.foundation.background
import org.calmaphone.app.core.designsystem.HideSystemBarsInDialog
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
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import org.calmaphone.app.core.designsystem.seniorClickable
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber

@Composable
fun AddContactDialog(
    initialNumber: String = "",
    allowMarkingFavorite: Boolean = true,
    onDismiss: () -> Unit,
    onSaveContact: (name: String, number: String, isStarred: Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phoneNumber by remember { mutableStateOf(initialNumber) }
    var isStarred by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.PersonAdd, null, tint = PrimaryBlueLight, modifier = Modifier.size(28.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.add_contact_dialog_title),
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            HideSystemBarsInDialog()
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.contact_name_label), color = TextSecondary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = PrimaryBlueLight,
                        unfocusedBorderColor = Color(0x66FFFFFF),
                        focusedLabelColor = PrimaryBlueLight
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { phoneNumber = it },
                    label = { Text(stringResource(R.string.contact_phone_label), color = TextSecondary) },
                    singleLine = true,
                    // S-10: the dial pad, not the letter keyboard, for a phone number.
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = PrimaryBlueLight,
                        unfocusedBorderColor = Color(0x66FFFFFF),
                        focusedLabelColor = PrimaryBlueLight
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                if (allowMarkingFavorite) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isStarred) Color(0xFF2C2411) else AppSurfaceVariant)
                            .border(1.dp, if (isStarred) WarningAmber else Color(0x22FFFFFF), RoundedCornerShape(12.dp))
                            .seniorClickable { isStarred = !isStarred }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isStarred) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = null,
                                tint = if (isStarred) WarningAmber else TextSecondary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.contact_mark_favourite),
                                color = if (isStarred) WarningAmber else TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Elevated3DButton(
                onClick = {
                    if (phoneNumber.isBlank()) {
                        return@Elevated3DButton
                    }
                    onSaveContact(name.trim(), phoneNumber.trim(), isStarred)
                },
                style = Button3DStyle.Success,
                height = 46.dp,
                enabled = phoneNumber.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.contact_save).uppercase(),
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black
                )
            }
        },
        dismissButton = {
            Elevated3DButton(
                onClick = onDismiss,
                style = Button3DStyle.Surface,
                height = 44.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.cancel).uppercase(),
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}
