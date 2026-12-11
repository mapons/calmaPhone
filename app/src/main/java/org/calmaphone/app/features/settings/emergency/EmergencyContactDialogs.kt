package org.calmaphone.app.features.settings.emergency

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.data.ContactModel
import org.calmaphone.app.core.data.ContactsLoadResult
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.HideSystemBarsInDialog
import org.calmaphone.app.core.designsystem.SeniorContactList
import org.calmaphone.app.core.designsystem.contentColorFor3DStyle
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber

/** The text-field colours the three dialogs share. */
@Composable
private fun dialogFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = PrimaryBlueLight,
    unfocusedBorderColor = TextSecondary.copy(alpha = 0.5f),
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary
)

@Composable
private fun DialogTitle(text: String) {
    Text(text = text, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun CancelButton(label: String, onClick: () -> Unit) {
    Elevated3DButton(onClick = onClick, style = Button3DStyle.Surface, height = 44.dp) {
        Text(
            text = label,
            color = contentColorFor3DStyle(Button3DStyle.Surface),
            fontSize = 14.sp,
            fontWeight = FontWeight.Black
        )
    }
}

/**
 * Step one of adding from the address book: a searchable list of the phone's contacts.
 *
 * Without the contacts permission the list explains that the family has to grant it; the caregiver
 * then uses the manual entry, which needs no permission at all.
 */
@Composable
fun AddressBookPickerDialog(
    addressBook: ContactsLoadResult,
    onPick: (ContactModel) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val all = addressBook.contactsOrEmpty
    val filtered = remember(all, query) {
        if (query.isBlank()) {
            all
        } else {
            all.filter { it.name.contains(query, ignoreCase = true) || it.phoneNumber.contains(query) }
        }
    }
    val errorMessage = (addressBook as? ContactsLoadResult.Error)?.let {
        stringResource(if (it.isPermissionMissing) R.string.permission_missing_ask_family else R.string.contacts_error_loading)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppSurface,
        title = { DialogTitle(stringResource(R.string.contacts_pick_from_book_title)) },
        text = {
            HideSystemBarsInDialog()
            Column(modifier = Modifier.fillMaxWidth().height(380.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.contacts_search_hint), color = TextSecondary) },
                    leadingIcon = { Icon(Icons.Default.Search, null, tint = TextSecondary) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, stringResource(R.string.cd_clear), tint = TextSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    colors = dialogFieldColors(),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
                )
                SeniorContactList(
                    items = filtered,
                    onItemClick = onPick,
                    modifier = Modifier.fillMaxSize(),
                    isLoading = addressBook is ContactsLoadResult.Loading,
                    errorMessage = errorMessage,
                    emptyMessage = stringResource(
                        if (all.isEmpty()) R.string.settings_contacts_not_found else R.string.settings_contacts_no_results
                    )
                )
            }
        },
        confirmButton = {},
        dismissButton = { CancelButton(stringResource(R.string.common_close), onDismiss) }
    )
}

/** Step two of adding from the address book: the optional relationship of the chosen contact. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RelationshipDialog(
    contact: ContactModel,
    onConfirm: (relationship: String) -> Unit,
    onDismiss: () -> Unit
) {
    var relationship by remember { mutableStateOf("") }
    val suggestions = listOf(
        stringResource(R.string.relationship_child),
        stringResource(R.string.relationship_caregiver),
        stringResource(R.string.relationship_partner),
        stringResource(R.string.relationship_family),
        stringResource(R.string.relationship_doctor),
        stringResource(R.string.relationship_neighbour)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppSurface,
        title = { DialogTitle(stringResource(R.string.contacts_add_to_emergency_title)) },
        text = {
            HideSystemBarsInDialog()
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.contacts_contact_label, contact.name),
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.contacts_phone_label, contact.phoneNumber),
                    color = PrimaryBlueLight,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.contacts_relationship_label),
                    color = TextSecondary,
                    fontSize = 14.sp
                )
                OutlinedTextField(
                    value = relationship,
                    onValueChange = { relationship = it },
                    placeholder = { Text(stringResource(R.string.contacts_relationship_hint), color = TextSecondary) },
                    singleLine = true,
                    colors = dialogFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    suggestions.forEach { suggestion ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(AppSurfaceVariant)
                                .clickable { relationship = suggestion }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(suggestion, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Elevated3DButton(
                onClick = { onConfirm(relationship.trim()) },
                style = Button3DStyle.Success,
                height = 44.dp
            ) {
                Text(stringResource(R.string.action_save), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black)
            }
        },
        dismissButton = { CancelButton(stringResource(R.string.action_cancel), onDismiss) }
    )
}

/**
 * Manual entry: the only way to add a contact when the phone has no address-book permission, and
 * the way for a number that is not saved in the phone. Name and number are required; a blank
 * relationship becomes "Family". Nothing is stored until both required fields are filled.
 */
@Composable
fun ManualContactDialog(
    onConfirm: (name: String, relationship: String, phone: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var relationship by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }
    val defaultRelationship = stringResource(R.string.identity_default_relationship)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppSurface,
        title = { DialogTitle(stringResource(R.string.identity_config_new_contact_title)) },
        text = {
            HideSystemBarsInDialog()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.identity_config_contact_name_hint)) },
                    singleLine = true,
                    colors = dialogFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = relationship,
                    onValueChange = { relationship = it },
                    label = { Text(stringResource(R.string.identity_config_relationship_hint)) },
                    singleLine = true,
                    colors = dialogFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(stringResource(R.string.field_phone)) },
                    singleLine = true,
                    colors = dialogFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (showError) {
                    Text(
                        text = stringResource(R.string.identity_error_fill_name_and_phone),
                        color = WarningAmber,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        confirmButton = {
            Elevated3DButton(
                onClick = {
                    if (name.isBlank() || phone.isBlank()) {
                        showError = true
                    } else {
                        onConfirm(name.trim(), relationship.trim().ifBlank { defaultRelationship }, phone.trim())
                    }
                },
                style = Button3DStyle.Success,
                height = 44.dp
            ) {
                Text(stringResource(R.string.common_add), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black)
            }
        },
        dismissButton = { CancelButton(stringResource(R.string.common_cancel_action), onDismiss) }
    )
}
