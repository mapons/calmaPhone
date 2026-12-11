package org.calmaphone.app.features.calmawa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import org.calmaphone.app.core.designsystem.SeniorContactList
import org.calmaphone.app.core.designsystem.seniorClickable
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize

@Composable
fun CalmaWaContactListScreen(
    viewModel: CalmaWaViewModel,
    onContactSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateBack: (() -> Unit)? = null,
    /**
     * T-213 R-03: a Home WhatsApp alert names its sender; when that name matches exactly one
     * contact here, their chat opens directly. No match (a group, an unsaved number) stays on
     * this list, which is the correct fallback. Consumed once, so Back from the chat lands here.
     */
    autoOpenSenderName: String? = null
) {
    val context = LocalContext.current
    val contacts by viewModel.contacts.collectAsState()
    var autoOpenPending by rememberSaveable(autoOpenSenderName) {
        mutableStateOf(!autoOpenSenderName.isNullOrBlank())
    }
    LaunchedEffect(contacts, autoOpenPending) {
        if (!autoOpenPending || contacts.isEmpty()) return@LaunchedEffect
        val wanted = autoOpenSenderName?.trim() ?: return@LaunchedEffect
        val match = contacts.singleOrNull { it.name.trim().equals(wanted, ignoreCase = true) }
        autoOpenPending = false
        if (match != null) onContactSelected(match.contactId)
    }
    val isOnlyFavorites by viewModel.isOnlyFavoritesEnabled.collectAsState()
    val hasActiveCall by viewModel.hasActiveCall.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    if (onNavigateBack != null) {
        BackHandler {
            onNavigateBack()
        }
    }

    val filteredContacts = remember(contacts, searchQuery) {
        if (searchQuery.isBlank()) {
            contacts
        } else {
            contacts.filter {
                it.name.contains(searchQuery, ignoreCase = true) ||
                it.phoneNumber.contains(searchQuery)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.loadContacts(forceRefresh = true)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        // App Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(SuccessGreen),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Chat,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_tile_whatsapp),
                    color = TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = stringResource(R.string.calma_wa_subtitle),
                    color = TextSecondary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Option: Open WhatsApp (Chats tab)
        Elevated3DButton(
            onClick = { viewModel.openWhatsAppChatsTab(context) },
            style = Button3DStyle.Success,
            height = 56.dp,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Chat,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.calma_wa_btn_open_whatsapp).uppercase(),
                    color = Color.White,
                    fontSize = TextSize.label,
                    fontWeight = FontWeight.Black
                )
            }
        }

        // Active WhatsApp Call Banner / Immediate Hangup
        if (hasActiveCall) {
            Spacer(modifier = Modifier.height(10.dp))
            Elevated3DButton(
                onClick = { viewModel.hangUpCall() },
                style = Button3DStyle.Danger,
                height = 56.dp,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CallEnd,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.call_hangup).uppercase(),
                        color = Color.White,
                        fontSize = TextSize.label,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Search bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp),
            placeholder = {
                Text(
                    text = stringResource(R.string.search_contacts_hint),
                    color = TextSecondary,
                    fontSize = TextSize.label
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = PrimaryBlueLight,
                    modifier = Modifier.size(26.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .seniorClickable { searchQuery = "" },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = stringResource(R.string.cd_clear),
                            tint = TextSecondary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = AppSurfaceVariant,
                unfocusedContainerColor = AppSurfaceVariant,
                focusedBorderColor = SuccessGreen,
                unfocusedBorderColor = Color(0x33FFFFFF),
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            )
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Contact List using unified SeniorContactList (S-05, AR-02, S-14, T-201)
        val canReadContacts = androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.READ_CONTACTS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

        val emptyMessage = if (isOnlyFavorites && searchQuery.isBlank()) {
            stringResource(R.string.calma_wa_no_favorites)
        } else {
            stringResource(R.string.no_whatsapp_contacts)
        }
        val errorMessage = if (!canReadContacts) {
            stringResource(R.string.permission_missing_ask_family)
        } else null

        SeniorContactList(
            items = filteredContacts,
            onItemClick = { contact -> onContactSelected(contact.contactId) },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            errorMessage = errorMessage,
            emptyMessage = emptyMessage,
            listState = listState,
            actionSlot = { contact ->
                if (contact.unreadCount > 0) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(DangerRed)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (contact.unreadCount > 99) "99+" else "${contact.unreadCount}",
                            color = Color.White,
                            fontSize = TextSize.label,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }
        )
    }
}
