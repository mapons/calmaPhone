package org.calmaphone.app.features.contacts

import org.calmaphone.app.core.designsystem.SeniorBannerDuration
import org.calmaphone.app.core.designsystem.SeniorBannerStyle
import org.calmaphone.app.core.designsystem.showSeniorBanner
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.data.ContactModel
import org.calmaphone.app.core.data.ContactsLoadResult
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.SeniorContactDetailSheet
import org.calmaphone.app.core.designsystem.SeniorContactList
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.telephony.CallHelper
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.features.contacts.ui.AddContactDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Senior Unified Contacts App Screen (S-05, AR-02, T-201).
 *
 * Displays a high-contrast list of contacts with large avatars using the unified [SeniorContactList].
 * Selecting a contact presents the standard [SeniorContactDetailSheet] with:
 * 1. Traditional Phone Call (always at top).
 * 2. WhatsApp options (video call, voice call, chat message) if WhatsApp / CalmaWA is enabled.
 */
@Composable
fun ContactsAppScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val contactsRepo = container.contactsRepository

    var contactsLoadResult by remember {
        mutableStateOf<ContactsLoadResult>(contactsRepo.initialContactsLoadResult())
    }
    val contacts = contactsLoadResult.contactsOrEmpty
    var selectedContact by remember { mutableStateOf<ContactModel?>(null) }

    val featureStates by container.featureStateManager.featureStatesFlow.collectAsState()
    val calmaWaState = featureStates["feature_calma_wa"]
    val isCalmaWaEnabled = calmaWaState?.isEnabled ?: true
    val isCalmaWaPremiumLocked = calmaWaState?.isPremiumLocked == true
    val isCalmaWaDegraded = calmaWaState?.isDegraded == true
    val isCalmaWaVideoCallsEnabled by container.pinSecurityManager.isCalmaWaVideoCallsEnabled.collectAsState(initial = true)
    val isAddContactEnabled by container.pinSecurityManager.isAddContactEnabled.collectAsState(
        initial = remember { container.pinSecurityManager.isAddContactEnabledNow() }
    )

    // Shares the WhatsApp integration with the Calma WA app rather than reimplementing it (F-01).
    val calmaWaViewModel: org.calmaphone.app.features.calmawa.ui.CalmaWaViewModel =
        androidx.lifecycle.viewmodel.compose.viewModel(
            factory = org.calmaphone.app.features.calmawa.ui.CalmaWaViewModel.Factory
        )
    var showAddContactDialog by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        contactsLoadResult = contactsRepo.loadContacts()
    }

    // If a contact is selected in the detail view, back button returns to the list
    BackHandler(enabled = selectedContact != null) {
        selectedContact = null
    }

    // If on the contacts list, back button returns to the launcher
    BackHandler(enabled = selectedContact == null) {
        onNavigateBack()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        if (selectedContact != null) {
            SeniorContactDetailSheet(
                contact = selectedContact!!,
                isCalmaWaEnabled = isCalmaWaEnabled,
                isCalmaWaPremiumLocked = isCalmaWaPremiumLocked,
                isCalmaWaDegraded = isCalmaWaDegraded,
                isCalmaWaVideoCallsEnabled = isCalmaWaVideoCallsEnabled,
                onCallPhone = {
                    CallHelper.placeCall(context, selectedContact!!.phoneNumber)
                },
                onWhatsAppCall = {
                    val contact = selectedContact!!
                    if (isCalmaWaPremiumLocked || isCalmaWaDegraded) {
                        calmaWaViewModel.openChatWithNumber(context, contact.phoneNumber)
                    } else {
                        val waContact = calmaWaViewModel.getContactById(contact.id)
                        if (waContact != null) {
                            calmaWaViewModel.openChat(context, waContact)
                        } else {
                            calmaWaViewModel.openChatWithNumber(context, contact.phoneNumber)
                        }
                    }
                },
                onWhatsAppVideo = {
                    val contact = selectedContact!!
                    val waContact = calmaWaViewModel.getContactById(contact.id)
                    if (waContact != null) {
                        calmaWaViewModel.launchVideoCall(context, waContact)
                    } else {
                        calmaWaViewModel.openChatWithNumber(context, contact.phoneNumber)
                    }
                }
            )
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.home_tile_contacts),
                            color = TextPrimary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            text = stringResource(R.string.contacts_available_count, contacts.size),
                            color = TextSecondary,
                            fontSize = TextSize.label
                        )
                    }
                    if (isAddContactEnabled) {
                        Elevated3DButton(
                            style = Button3DStyle.Success,
                            onClick = { showAddContactDialog = true },
                            height = 48.dp
                        ) {
                            Icon(
                                imageVector = Icons.Default.PersonAdd,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.contacts_add_action),
                                color = Color.White,
                                fontSize = TextSize.label,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }

                // Unified Senior Contact List (S-05, AR-02, S-14, T-201)
                val emptyMsg = stringResource(R.string.no_contacts_found)
                val errorMsg = if (contactsLoadResult is ContactsLoadResult.Error) {
                    val err = contactsLoadResult as ContactsLoadResult.Error
                    if (err.isPermissionMissing) {
                        stringResource(R.string.permission_missing_ask_family)
                    } else {
                        stringResource(R.string.contacts_error_loading)
                    }
                } else null

                SeniorContactList(
                    items = contacts,
                    onItemClick = { contact -> selectedContact = contact },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    isLoading = contactsLoadResult is ContactsLoadResult.Loading,
                    errorMessage = errorMsg,
                    emptyMessage = emptyMsg
                )
            }
        }

        if (showAddContactDialog) {
            AddContactDialog(
                allowMarkingFavorite = true,
                onDismiss = { showAddContactDialog = false },
                onSaveContact = { newName, newNumber, isStarred ->
                    coroutineScope.launch(Dispatchers.IO) {
                        val saved = contactsRepo.addContact(newName, newNumber, isStarred)
                        val updated = contactsRepo.loadContacts(forceRefresh = true)
                        withContext(Dispatchers.Main) {
                            contactsLoadResult = updated
                            showAddContactDialog = false
                            context.showSeniorBanner(
                                messageRes = if (saved) R.string.contact_saved_success else R.string.contact_save_error,
                                style = if (saved) SeniorBannerStyle.Success else SeniorBannerStyle.Error,
                                durationMillis = SeniorBannerDuration.LONG
                            )
                        }
                    }
                }
            )
        }
    }
}
