package org.calmaphone.app.features.settings.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PhoneCallback
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import org.calmaphone.app.core.data.ContactModel
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.features.settings.components.AdminSwitchRow
import org.calmaphone.app.features.settings.viewmodel.AdminPhoneViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Caregiver configuration card for configurable selective auto-answer.
 *
 * Strictly opt-in (off by default). Caregivers toggle it on and pick trusted contacts by name
 * from the device address book; incoming calls from those numbers ring for 4 seconds with a
 * visible notice before answering automatically on speakerphone.
 */
@Composable
fun AutoAnswerCard(viewModel: AdminPhoneViewModel) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()

    val autoAnswerEnabled by viewModel.autoAnswerEnabled.collectAsState()
    val trustedNumbers by viewModel.autoAnswerNumbers.collectAsState()
    var showContactPicker by remember { mutableStateOf(false) }

    val switchColors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SuccessGreen)

    PhoneCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.PhoneCallback,
                    contentDescription = null,
                    tint = SuccessGreen,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = stringResource(R.string.auto_answer_card_title),
                        color = TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = stringResource(R.string.auto_answer_card_desc),
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            AdminSwitchRow(
                title = stringResource(R.string.auto_answer_toggle_title),
                description = stringResource(R.string.auto_answer_toggle_desc),
                checked = autoAnswerEnabled,
                onCheckedChange = { scope.launch { viewModel.setAutoAnswerEnabled(it) } },
                icon = Icons.AutoMirrored.Filled.PhoneCallback,
                colors = switchColors
            )

            if (autoAnswerEnabled) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(AppSurfaceVariant)
                        .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (trustedNumbers.isEmpty()) {
                        Text(
                            text = stringResource(R.string.auto_answer_none_selected),
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    } else {
                        trustedNumbers.sorted().forEach { number ->
                            Text(
                                text = number,
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Elevated3DButton(
                        onClick = { showContactPicker = true },
                        style = Button3DStyle.Primary,
                        height = 48.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.People,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.auto_answer_pick_contacts, trustedNumbers.size),
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    if (showContactPicker) {
        var contacts by remember { mutableStateOf<List<ContactModel>>(emptyList()) }
        var selectedNumbers by remember(trustedNumbers) { mutableStateOf(trustedNumbers) }

        LaunchedEffect(Unit) {
            contacts = withContext(Dispatchers.IO) {
                container.contactsRepository.getContacts()
                    .filter { it.phoneNumber.isNotBlank() }
                    .distinctBy { it.phoneNumber }
                    .sortedBy { it.name.lowercase() }
            }
        }

        AlertDialog(
            onDismissRequest = { showContactPicker = false },
            containerColor = AppSurface,
            title = {
                Text(
                    text = stringResource(R.string.auto_answer_dialog_title),
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                if (contacts.isEmpty()) {
                    Text(
                        text = stringResource(R.string.auto_answer_no_contacts),
                        color = TextSecondary,
                        fontSize = 14.sp
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(contacts, key = { "${it.id}_${it.phoneNumber}" }) { contact ->
                            val isChecked = contact.phoneNumber in selectedNumbers
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedNumbers = if (isChecked) {
                                            selectedNumbers - contact.phoneNumber
                                        } else {
                                            selectedNumbers + contact.phoneNumber
                                        }
                                    }
                                    .padding(vertical = 4.dp)
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        selectedNumbers = if (checked) {
                                            selectedNumbers + contact.phoneNumber
                                        } else {
                                            selectedNumbers - contact.phoneNumber
                                        }
                                    }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Text(
                                        text = contact.name,
                                        color = TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = contact.phoneNumber,
                                        color = PrimaryBlueLight,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch { viewModel.setAutoAnswerNumbers(selectedNumbers) }
                        showContactPicker = false
                    }
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showContactPicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
