package org.calmaphone.app.features.settings.emergency

import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.calmaphone.app.R
import org.calmaphone.app.core.data.ContactModel
import org.calmaphone.app.core.data.EmergencyContact
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.theme.WarningAmber
import org.calmaphone.app.features.settings.viewmodel.AdminEmergencyViewModel
import kotlinx.coroutines.launch

/**
 * The emergency contacts: the list, with the one SOS calls marked, a delete button per row, and the
 * two ways to add one (address book, or typing the number in).
 */
@Composable
fun EmergencyContactsCard(viewModel: AdminEmergencyViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val contacts by viewModel.contacts.collectAsState()
    val target by viewModel.sosTarget.collectAsState()
    val addressBook by viewModel.addressBook.collectAsState()

    var showPicker by remember { mutableStateOf(false) }
    var pickedContact by remember { mutableStateOf<ContactModel?>(null) }
    var showManual by remember { mutableStateOf(false) }

    fun announceAdded(name: String) {
        Toast.makeText(context, context.getString(R.string.contacts_emergency_added, name), Toast.LENGTH_SHORT).show()
    }

    EmergencyCard(highlight = if (contacts.isNotEmpty()) SuccessGreen.copy(alpha = 0.5f) else null) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.contacts_emergency_header, contacts.size),
                color = TextPrimary,
                fontSize = TextSize.label,
                fontWeight = FontWeight.Black
            )
            Text(
                text = stringResource(R.string.contacts_emergency_explainer),
                color = TextSecondary,
                fontSize = TextSize.MINIMUM_CAREGIVER
            )

            if (contacts.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppSurfaceVariant)
                        .padding(14.dp)
                ) {
                    Text(
                        text = stringResource(R.string.contacts_emergency_empty),
                        color = WarningAmber,
                        fontSize = TextSize.MINIMUM_CAREGIVER,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            val calleeIndex = contacts.indexOfFirst { it.phoneNumber.isNotBlank() }
            contacts.forEachIndexed { index, contact ->
                ContactRow(
                    contact = contact,
                    isSosCallee = target != null && index == calleeIndex,
                    onDelete = {
                        scope.launch { viewModel.removeContact(contact) }
                        Toast.makeText(context, context.getString(R.string.contacts_deleted), Toast.LENGTH_SHORT).show()
                    }
                )
            }

            Elevated3DButton(
                onClick = {
                    viewModel.loadAddressBook()
                    showPicker = true
                },
                style = Button3DStyle.Primary,
                height = 56.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.PersonAdd, null, tint = Color.White, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    stringResource(R.string.contacts_add_emergency_action),
                    color = Color.White,
                    fontSize = TextSize.MINIMUM_CAREGIVER,
                    fontWeight = FontWeight.Black
                )
            }
            Elevated3DButton(
                onClick = { showManual = true },
                style = Button3DStyle.Surface,
                height = 56.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Edit, null, tint = PrimaryBlueLight, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    stringResource(R.string.emergency_add_manually),
                    color = TextPrimary,
                    fontSize = TextSize.MINIMUM_CAREGIVER,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }

    if (showPicker) {
        AddressBookPickerDialog(
            addressBook = addressBook,
            onPick = {
                pickedContact = it
                showPicker = false
            },
            onDismiss = { showPicker = false }
        )
    }

    pickedContact?.let { contact ->
        RelationshipDialog(
            contact = contact,
            onConfirm = { relationship ->
                scope.launch { viewModel.addContact(contact.name, relationship, contact.phoneNumber) }
                announceAdded(contact.name)
                pickedContact = null
            },
            onDismiss = { pickedContact = null }
        )
    }

    if (showManual) {
        ManualContactDialog(
            onConfirm = { name, relationship, phone ->
                // The dialog only confirms with a name and a number, so the add cannot be refused.
                scope.launch { viewModel.addContact(name, relationship, phone) }
                announceAdded(name)
                showManual = false
            },
            onDismiss = { showManual = false }
        )
    }
}

@Composable
private fun ContactRow(contact: EmergencyContact, isSosCallee: Boolean, onDelete: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AppSurfaceVariant)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = contact.name, color = TextPrimary, fontSize = TextSize.label, fontWeight = FontWeight.Bold)
                if (contact.relationship.isNotBlank()) {
                    Text(
                        text = contact.relationship.uppercase(),
                        color = WarningAmber,
                        fontSize = TextSize.MINIMUM_CAREGIVER,
                        fontWeight = FontWeight.Black
                    )
                }
                Text(
                    text = contact.phoneNumber,
                    color = PrimaryBlueLight,
                    fontSize = TextSize.caregiverFloor,
                    fontWeight = FontWeight.Bold
                )
                if (isSosCallee) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.emergency_contact_sos_badge),
                        color = SuccessGreen,
                        fontSize = TextSize.MINIMUM_CAREGIVER,
                        fontWeight = FontWeight.Black
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.cd_delete), tint = DangerRed)
            }
        }
    }
}
