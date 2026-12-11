package org.calmaphone.app.features.dialer

import android.content.Context
import org.calmaphone.app.core.designsystem.showSeniorBanner
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import org.calmaphone.app.core.util.catchSuspendNonCancellation
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.calmaphone.app.core.data.ContactModel
import org.calmaphone.app.core.data.ContactsLoadResult
import org.calmaphone.app.core.designsystem.SeniorContactDetailSheet
import org.calmaphone.app.core.designsystem.SeniorContactList
import org.calmaphone.app.core.designsystem.contactInitial
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.R
import org.calmaphone.app.core.data.CallHistoryEntry
import org.calmaphone.app.core.data.CallType
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.ContactTile3D
import org.calmaphone.app.core.designsystem.contentColorFor3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.HideSystemBarsInDialog
import org.calmaphone.app.core.designsystem.Keypad3D
import org.calmaphone.app.core.designsystem.SeniorDialog
import org.calmaphone.app.core.designsystem.scrollIndicator
import org.calmaphone.app.core.telephony.CallFilterEvaluator
import org.calmaphone.app.core.telephony.CallHelper
import org.calmaphone.app.core.telephony.DialIntentParser
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant

import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.Radius
import org.calmaphone.app.core.theme.Spacing
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.theme.TouchTarget
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Phone app views: Contacts (default), Keypad, or Call History. */
private enum class PhoneView { CONTACTS, KEYPAD, HISTORY }

/**
 * The senior's phone app: contacts, call history and (when the caregiver allows it) the keypad.
 *
 * @param initialNumber a number ANOTHER APP asked to dial (a `tel:` link, `ACTION_DIAL`, the call
 *   button), relayed by MainActivity; empty to just open the phone app. Untrusted input: it is
 *   never dialled without the senior confirming it (T-120).
 * @param placeCall what actually dials. Only replaced by tests, which record the calls instead.
 */
@Composable
fun DialerScreen(
    initialNumber: String? = null,
    onInitialNumberHandled: () -> Unit = {},
    openInHistory: Boolean = false,
    onHistoryHandled: () -> Unit = {},
    onNavigateBack: (() -> Unit)? = null,
    placeCall: (Context, String) -> Boolean = CallHelper::placeCall
) {
    val context = LocalContext.current
    val container = LocalAppContainer.current

    val isKeypadDialEnabled by container.pinSecurityManager.isKeypadDialEnabled.collectAsState(
        initial = remember { container.pinSecurityManager.isKeypadDialEnabledNow() }
    )

    var currentView by remember { mutableStateOf(PhoneView.CONTACTS) }

    BackHandler {
        if (currentView != PhoneView.CONTACTS) {
            currentView = PhoneView.CONTACTS
        } else {
            onNavigateBack?.invoke()
        }
    }

    // If keypad is disabled by administrator while active, revert to contacts
    LaunchedEffect(isKeypadDialEnabled) {
        if (!isKeypadDialEnabled && currentView == PhoneView.KEYPAD) {
            currentView = PhoneView.CONTACTS
        }
    }

    // Call history and pending missed calls badge
    val pendingActivityRepo = container.pendingActivityRepository
    val pendingCounts by pendingActivityRepo.pendingCounts.collectAsStateWithLifecycle()
    val pendingMissedCalls = pendingCounts.missedCalls
    var callHistory by remember { mutableStateOf<List<CallHistoryEntry>>(emptyList()) }

    LaunchedEffect(currentView) {
        // S-09: loaded whatever the view. CALL on an empty keypad redials the last number from
        // this list, which used to stay empty unless History had been opened first.
        val callLogRepo = container.callLogRepository
        callHistory = withContext(Dispatchers.IO) {
            callLogRepo.getCallHistory()
        }
        if (currentView == PhoneView.HISTORY) {
            container.pinSecurityManager.setCallHistoryViewedAt(System.currentTimeMillis())
        }
    }

    LaunchedEffect(openInHistory) {
        if (openInHistory) {
            currentView = PhoneView.HISTORY
            onHistoryHandled()
        }
    }

    var enteredNumber by remember { mutableStateOf("") }
    var pendingDialNumber by remember { mutableStateOf<String?>(null) }

    // T-120: the question on screen about a number another app sent, if any.
    var externalDial by remember { mutableStateOf<ExternalDialOutcome?>(null) }

    LaunchedEffect(initialNumber) {
        if (initialNumber != null) {
            pendingDialNumber = initialNumber
            onInitialNumberHandled()
        }
    }

    fun performCall(number: String) {
        if (number.isBlank()) return
        placeCall(context, number)
    }

    // T-120 (SEC-01): a number from another app is never dialled from here.
    //
    // It used to be: with the keypad off -- the default -- the number went straight to
    // performCall. Any installed app could therefore place a call to any number, premium-rate
    // ones included, without holding CALL_PHONE; a single tap on a tel: link in a browser or a
    // chat called at once; and the caregiver's keypad-off and favourites-only choices were walked
    // past. Now the number is sanitized first, then either put on the keypad (keypad on: the
    // senior's own CALL press dials it, which is the platform's ACTION_DIAL contract) or shown in
    // a full-screen confirmation (keypad off), and favourites-only is honoured.
    //
    // pendingDialNumber is cleared only at the end: clearing it restarts this effect, which would
    // cancel the contact lookup halfway.
    LaunchedEffect(pendingDialNumber, isKeypadDialEnabled) {
        val request = pendingDialNumber ?: return@LaunchedEffect
        val outcome = externalDialOutcome(
            request = request,
            keypadDialEnabled = isKeypadDialEnabled,
            onlyFavorites = { container.pinSecurityManager.isOnlyFavoritesEnabled.first() },
            findContact = { number ->
                withContext(Dispatchers.IO) {
                    catchSuspendNonCancellation("DialerScreen", "Failed to find contact for external dial") {
                        container.contactsRepository.getContactByNumber(number)
                    }
                }
            },
            isEmergencyNumber = { number -> CallFilterEvaluator.isEmergencyNumber(context, number) }
        )
        when (outcome) {
            ExternalDialOutcome.OpenOnly -> {
                if (isKeypadDialEnabled) currentView = PhoneView.KEYPAD
            }
            is ExternalDialOutcome.Prefill -> {
                enteredNumber = outcome.number
                currentView = PhoneView.KEYPAD
            }
            is ExternalDialOutcome.Confirm, ExternalDialOutcome.Blocked -> externalDial = outcome
        }
        pendingDialNumber = null
    }

    when (val prompt = externalDial) {
        is ExternalDialOutcome.Confirm -> ExternalDialConfirmDialog(
            number = prompt.number,
            contactName = prompt.contactName,
            onCall = {
                externalDial = null
                performCall(prompt.number)
            },
            onCancel = { externalDial = null }
        )
        ExternalDialOutcome.Blocked -> ExternalDialBlockedDialog(onDismiss = { externalDial = null })
        else -> Unit
    }

    val onlyFavorites by container.pinSecurityManager.isOnlyFavoritesEnabled.collectAsState(
        initial = remember { container.pinSecurityManager.isOnlyFavoritesEnabledNow() }
    )
    // U-08: loads off the main thread. Seeding the state directly from getContacts() ran a
    // blocking ContentProvider query over the whole phone table INSIDE composition, on the first
    // frame of the dialer, and again on every refresh -- the same pattern the call log next to it
    // already avoids with Dispatchers.IO.
    //
    // It does start from the cache the app warmed at boot, which is a plain map read and never
    // touches the provider: this is the screen a senior opens to call someone, and starting empty
    // guaranteed a blank list until an IO hop came back.
    var contactsLoadResult by remember {
        mutableStateOf<ContactsLoadResult>(container.contactsRepository.initialContactsLoadResult())
    }
    val allContacts = contactsLoadResult.contactsOrEmpty
    var selectedContact by remember { mutableStateOf<ContactModel?>(null) }

    val contacts = if (onlyFavorites) allContacts.filter { it.isStarred } else allContacts

    /**
     * F-06: finding a name in a long list, without typing.
     *
     * The phone app had no way to reach a contact except scrolling the whole list. On a phone
     * with two hundred contacts that is a scroll a senior with an unsteady hand will not finish,
     * and this is the screen they open to call someone.
     *
     * A search field would be the obvious answer and is the wrong one here: it needs a keyboard,
     * spelling, and a correction when the spelling is wrong. Letters do not. Only initials that
     * actually occur are offered, so every button leads somewhere -- an A-Z strip with dead
     * letters teaches the user that pressing things does nothing.
     */
    var selectedInitial by remember { mutableStateOf<String?>(null) }
    val initials = remember(contacts) {
        contacts.mapNotNull { contactInitial(it.name) }.distinct().sorted()
    }
    // A letter that stops existing (a contact deleted, favourites switched on) must not leave the
    // list filtered to nothing with no way back.
    LaunchedEffect(initials) {
        if (selectedInitial != null && selectedInitial !in initials) selectedInitial = null
    }
    val shownContacts = remember(contacts, selectedInitial) {
        val letter = selectedInitial
        if (letter == null) contacts else contacts.filter { contactInitial(it.name) == letter }
    }

    suspend fun refreshContacts() {
        contactsLoadResult = container.contactsRepository.loadContacts()
    }

    LaunchedEffect(Unit) {
        refreshContacts()
    }

    val onDigitClick: (String) -> Unit = { digit ->
        if (enteredNumber.length < 32) {
            enteredNumber += digit
        }
    }
    val onDeleteClick: () -> Unit = {
        if (enteredNumber.isNotEmpty()) {
            enteredNumber = enteredNumber.dropLast(1)
        }
    }
    val onKeypadCallClick: () -> Unit = {
        if (enteredNumber.isNotBlank()) {
            performCall(enteredNumber)
        } else {
            val lastNumber = callHistory.firstOrNull { it.number.isNotBlank() }?.number
            if (!lastNumber.isNullOrBlank()) {
                enteredNumber = lastNumber
            } else {
                context.showSeniorBanner(R.string.enter_phone_number_prompt)
            }
        }
    }

    if (selectedContact != null) {
        BackHandler {
            selectedContact = null
        }
        val featureStates by container.featureStateManager.featureStatesFlow.collectAsState()
        val calmaWaState = featureStates["feature_calma_wa"]
        val isCalmaWaEnabled = calmaWaState?.isEnabled ?: true
        val isCalmaWaPremiumLocked = calmaWaState?.isPremiumLocked == true
        val isCalmaWaDegraded = calmaWaState?.isDegraded == true
        val isCalmaWaVideoCallsEnabled by container.pinSecurityManager.isCalmaWaVideoCallsEnabled.collectAsState(initial = true)
        val calmaWaViewModel: org.calmaphone.app.features.calmawa.ui.CalmaWaViewModel =
            androidx.lifecycle.viewmodel.compose.viewModel(
                factory = org.calmaphone.app.features.calmawa.ui.CalmaWaViewModel.Factory
            )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AppBackground)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            SeniorContactDetailSheet(
                contact = selectedContact!!,
                isCalmaWaEnabled = isCalmaWaEnabled,
                isCalmaWaPremiumLocked = isCalmaWaPremiumLocked,
                isCalmaWaDegraded = isCalmaWaDegraded,
                isCalmaWaVideoCallsEnabled = isCalmaWaVideoCallsEnabled,
                onCallPhone = {
                    val num = selectedContact!!.phoneNumber
                    selectedContact = null
                    performCall(num)
                },
                onWhatsAppCall = {
                    val contact = selectedContact!!
                    selectedContact = null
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
                    selectedContact = null
                    val waContact = calmaWaViewModel.getContactById(contact.id)
                    if (waContact != null) {
                        calmaWaViewModel.launchVideoCall(context, waContact)
                    } else {
                        calmaWaViewModel.openChatWithNumber(context, contact.phoneNumber)
                    }
                }
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // F-06: the title and the view selector are two rows, not one.
        //
        // Sharing a row forced the two buttons down to 126dp wide with an 11sp label to leave
        // room for the heading. Given a row of their own they can be full width and readable,
        // which is what they should have been on the screen a senior uses to call someone.
        Text(
            text = stringResource(R.string.home_tile_phone),
            color = TextPrimary,
            fontSize = TextSize.title,
            fontWeight = FontWeight.Black,
            modifier = Modifier.padding(vertical = 4.dp)
        )

        // S-09: fixed tabs with fixed labels. The two buttons used to swap their own labels
        // ("HISTORY" became "CONTACTS" once pressed), were 48 dp with 15 sp text, and Contacts had
        // no button of its own. Each view now has one tab that always says the same thing.
        // T-303: the tabs share one height; a label that wraps grows all three together.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp)
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PhoneTab(
                selected = currentView == PhoneView.CONTACTS,
                icon = Icons.Default.People,
                label = stringResource(R.string.tab_contacts),
                onClick = { currentView = PhoneView.CONTACTS },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                PhoneTab(
                    selected = currentView == PhoneView.HISTORY,
                    icon = Icons.Default.History,
                    label = stringResource(R.string.tab_history),
                    onClick = { currentView = PhoneView.HISTORY },
                    modifier = Modifier.fillMaxSize()
                )
                if (pendingMissedCalls > 0 && currentView != PhoneView.HISTORY) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 6.dp, y = (-6).dp)
                            .size(30.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(Color(0xFFDC2626)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (pendingMissedCalls > 99) "99+" else pendingMissedCalls.toString(),
                            color = Color.White,
                            fontSize = TextSize.label,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }
            if (isKeypadDialEnabled) {
                PhoneTab(
                    selected = currentView == PhoneView.KEYPAD,
                    icon = Icons.Default.Dialpad,
                    label = stringResource(R.string.tab_keypad),
                    onClick = { currentView = PhoneView.KEYPAD },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Content: History, Contacts, or Keypad
        if (currentView == PhoneView.HISTORY) {
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            Box(modifier = Modifier.weight(1f)) {
                if (callHistory.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.no_call_history),
                            color = TextSecondary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .scrollIndicator(listState)
                    ) {
                        items(callHistory, key = { it.id }) { entry ->
                            CallHistoryRow(
                                entry = entry,
                                onCall = { performCall(entry.number) }
                            )
                        }
                    }
                }
            }
        } else if (currentView == PhoneView.CONTACTS) {
            val canReadContacts = androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.READ_CONTACTS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED

            if (!canReadContacts) {
                // T-140 (PM-01): when contacts permission is missing, show keypad as fallback
                // alongside the ask-family message so senior is never left with zero outgoing-call path.
                KeypadContent(
                    enteredNumber = enteredNumber,
                    onDigitClick = onDigitClick,
                    onDeleteClick = onDeleteClick,
                    onCallClick = onKeypadCallClick,
                    modifier = Modifier.weight(1f),
                    headerContent = {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(AppSurfaceVariant.copy(alpha = 0.6f))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.permission_missing_ask_family),
                                color = TextSecondary,
                                fontSize = TextSize.label,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                )
            } else {
                Box(modifier = Modifier.weight(1f)) {
                    val emptyMsg = stringResource(
                        if (onlyFavorites) R.string.no_favorite_contacts
                        else R.string.no_contacts_found
                    )
                    val errorMsg = if (contactsLoadResult is ContactsLoadResult.Error) {
                        val err = contactsLoadResult as ContactsLoadResult.Error
                        if (err.isPermissionMissing) {
                            stringResource(R.string.permission_missing_ask_family)
                        } else {
                            stringResource(R.string.contacts_error_loading)
                        }
                    } else null

                    SeniorContactList(
                        items = shownContacts,
                        onItemClick = { contact ->
                            selectedContact = contact
                        },
                        modifier = Modifier.fillMaxSize(),
                        isLoading = contactsLoadResult is ContactsLoadResult.Loading,
                        errorMessage = errorMsg,
                        emptyMessage = emptyMsg,
                        initials = initials,
                        selectedInitial = selectedInitial,
                        onInitialSelect = { letter ->
                            selectedInitial = if (selectedInitial == letter) null else letter
                        },
                        actionSlot = { contact ->
                            Elevated3DButton(
                                onClick = { performCall(contact.phoneNumber) },
                                style = Button3DStyle.Success,
                                height = TouchTarget.comfortable,
                                shape = RoundedCornerShape(Radius.button),
                                modifier = Modifier.width(76.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Call,
                                    contentDescription = stringResource(R.string.contact_call_action, contact.name),
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    )
                }
            }
        } else {
            // Keypad View
            KeypadContent(
                enteredNumber = enteredNumber,
                onDigitClick = onDigitClick,
                onDeleteClick = onDeleteClick,
                onCallClick = onKeypadCallClick,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun KeypadContent(
    enteredNumber: String,
    onDigitClick: (String) -> Unit,
    onDeleteClick: () -> Unit,
    onCallClick: () -> Unit,
    modifier: Modifier = Modifier,
    headerContent: (@Composable () -> Unit)? = null
) {
    val scrollState = rememberScrollState()
    Column(
        modifier = modifier.verticalScroll(scrollState),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (headerContent != null) {
                headerContent()
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppSurfaceVariant)
                    .border(2.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (enteredNumber.isEmpty()) stringResource(R.string.dialer_hint) else enteredNumber,
                    color = if (enteredNumber.isEmpty()) TextSecondary.copy(alpha = 0.5f) else TextPrimary,
                    fontSize = if (enteredNumber.length > 16) 20.sp else if (enteredNumber.length > 10) 24.sp else 32.sp,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Keypad3D(
            // S-18: the familiar tone on each digit.
            playTones = true,
            onDigitClick = onDigitClick,
            onDeleteClick = onDeleteClick,
            onCallClick = onCallClick,
            showCallButton = true
        )
    }
}

/** T-120: what the phone app does with a number another app asked it to dial. */
internal sealed interface ExternalDialOutcome {

    /** No number came with the request (`ACTION_DIAL` without data, the call button). */
    data object OpenOnly : ExternalDialOutcome

    /** Keypad on: the number is put on it, and only the senior's own CALL press dials it. */
    data class Prefill(val number: String) : ExternalDialOutcome

    /** Keypad off: nothing is dialled until the senior presses CALL in the confirmation. */
    data class Confirm(val number: String, val contactName: String?) : ExternalDialOutcome

    /** Not a plain phone number, or not one the caregiver lets this phone call. */
    data object Blocked : ExternalDialOutcome
}

/**
 * T-120 (SEC-01): decides what an external dial request becomes. No outcome dials by itself.
 *
 * - The request is reduced by [DialIntentParser.sanitizeExternalNumber]; a string that is not a
 *   plain phone number (an MMI code, letters, control characters) is [ExternalDialOutcome.Blocked].
 * - With the keypad on the senior may dial any number, so the number is only put on the keypad.
 * - With the keypad off the senior can only call from the contact list, and with favourites-only
 *   only from the starred part of it. A number outside the favourites is blocked then; emergency
 *   numbers are the exception, because a phone must always be able to reach them. Everything that
 *   passes is shown in a confirmation, with the contact's name when the number belongs to one.
 *
 * The lookups are lambdas so they only run when the answer depends on them: the favourites flag
 * and the contacts provider are not consulted when the keypad is on or the number was rejected.
 */
internal suspend fun externalDialOutcome(
    request: String,
    keypadDialEnabled: Boolean,
    onlyFavorites: suspend () -> Boolean,
    findContact: suspend (String) -> ContactModel?,
    isEmergencyNumber: (String) -> Boolean
): ExternalDialOutcome {
    if (request.isBlank()) return ExternalDialOutcome.OpenOnly
    val number = DialIntentParser.sanitizeExternalNumber(request) ?: return ExternalDialOutcome.Blocked
    if (keypadDialEnabled) return ExternalDialOutcome.Prefill(number)

    val contact = findContact(number)
    if (onlyFavorites() && contact?.isStarred != true && !isEmergencyNumber(number)) {
        return ExternalDialOutcome.Blocked
    }
    return ExternalDialOutcome.Confirm(number, contact?.name)
}

/**
 * T-120 (SEC-01): the question asked before dialling a number another app sent.
 *
 * Full screen and in giant type on purpose: it is the only thing standing between a link in a
 * browser or a chat and a call, possibly to a premium-rate number, so it must be impossible to
 * misread. The contact's name is shown when the number belongs to one, and the number itself --
 * exactly what will be dialled -- is always shown.
 *
 * Built from SeniorDialog's parts rather than SeniorDialog itself: that one is sized for a short
 * question, at the platform's dialog width with a title-sized heading, and this needs the screen.
 * Back cancels, like the CANCEL button.
 */
@Composable
private fun ExternalDialConfirmDialog(
    number: String,
    contactName: String?,
    onCall: () -> Unit,
    onCancel: () -> Unit
) {
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false
        )
    ) {
        HideSystemBarsInDialog()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(AppBackground)
                .padding(Spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.external_dial_confirm_title),
                color = TextPrimary,
                fontSize = TextSize.title,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center
            )

            // Whatever does not fit is clipped here, never the buttons below.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (contactName != null) {
                    Text(
                        text = contactName,
                        color = TextPrimary,
                        fontSize = TextSize.hero,
                        lineHeight = TextSize.hero * 1.2f,
                        fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(Spacing.md))
                    Text(
                        text = number,
                        color = TextSecondary,
                        fontSize = TextSize.display,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                } else {
                    Text(
                        text = number,
                        color = TextPrimary,
                        fontSize = TextSize.hero,
                        lineHeight = TextSize.hero * 1.2f,
                        fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Elevated3DButton(
                onClick = onCall,
                style = Button3DStyle.Success,
                height = TouchTarget.hero,
                shape = RoundedCornerShape(Radius.button),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Call,
                    contentDescription = null,
                    tint = contentColorFor3DStyle(Button3DStyle.Success),
                    modifier = Modifier.size(32.dp)
                )
                Spacer(modifier = Modifier.width(Spacing.md))
                Text(
                    text = stringResource(R.string.external_dial_confirm_call),
                    color = contentColorFor3DStyle(Button3DStyle.Success),
                    fontSize = TextSize.subtitle,
                    fontWeight = FontWeight.Black
                )
            }

            Spacer(modifier = Modifier.height(Spacing.md))

            Elevated3DButton(
                onClick = onCancel,
                style = Button3DStyle.Surface,
                height = TouchTarget.large,
                shape = RoundedCornerShape(Radius.button),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = contentColorFor3DStyle(Button3DStyle.Surface),
                    fontSize = TextSize.label,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * T-120: said when another app asked for a call this phone does not allow -- a string that is not
 * a plain phone number, a number outside the favourites while only favourites may be called, or
 * any number while the caregiver has the phone app switched off. Nothing is dialled.
 *
 * Said rather than silently dropped: the senior just tapped something that looked like a phone
 * number, and a tap that does nothing teaches them the phone is broken.
 */
@Composable
fun ExternalDialBlockedDialog(onDismiss: () -> Unit) {
    SeniorDialog(
        title = stringResource(R.string.external_dial_blocked_title),
        message = stringResource(R.string.external_dial_blocked_message),
        confirmLabel = stringResource(R.string.common_understood),
        onConfirm = onDismiss,
        onDismiss = onDismiss
    )
}

@Composable
private fun CallHistoryRow(
    entry: CallHistoryEntry,
    onCall: () -> Unit
) {
    val (icon, tint) = when (entry.type) {
        CallType.MISSED -> Icons.AutoMirrored.Filled.CallMissed to DangerRed
        CallType.INCOMING -> Icons.AutoMirrored.Filled.CallReceived to SuccessGreen
        CallType.OUTGOING -> Icons.AutoMirrored.Filled.CallMade to PrimaryBlueLight
    }

    Elevated3DButton(
        onClick = onCall,
        style = Button3DStyle.Surface,
        height = 64.dp,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = icon,
            contentDescription = when (entry.type) {
                CallType.MISSED -> stringResource(R.string.call_type_missed)
                CallType.INCOMING -> stringResource(R.string.call_type_incoming)
                CallType.OUTGOING -> stringResource(R.string.call_type_outgoing)
            },
            tint = tint,
            modifier = Modifier.size(26.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = entry.contactName,
            color = TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            // T-213 R-06: the 3D button centers text by default, so names jumped horizontally
            // from row to row depending on the timestamp's width. Anchor them to the start.
            textAlign = androidx.compose.ui.text.style.TextAlign.Start,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        // Home and the lock screen follow the caregiver's 24-hour setting; the history did not.
        val is24Hour by LocalAppContainer.current.pinSecurityManager.is24HourFormat.collectAsState(initial = true)
        Text(
            text = formatCallTimestamp(entry.timestamp, is24Hour),
            color = TextSecondary,
            fontSize = 18.sp,
            maxLines = 1
        )
    }
}

private fun formatCallTimestamp(timestamp: Long, is24Hour: Boolean): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = timestamp }
    val isToday = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    val locale = Locale.getDefault()
    // The locale's own arrangement of the fields, honouring the caregiver's 24-hour preference
    // (the same rule SeniorClock applies on Home), instead of a fixed "HH:mm".
    val pattern = if (isToday) {
        org.calmaphone.app.core.util.SeniorClock.bestTimePattern(is24Hour, locale)
    } else {
        android.text.format.DateFormat.getBestDateTimePattern(locale, if (is24Hour) "dMMMHm" else "dMMMhma")
    }
    return SimpleDateFormat(pattern, locale).format(Date(timestamp))
}


/** S-09: one tab of the Phone screen; its label never changes. */
@Composable
private fun PhoneTab(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Elevated3DButton(
        onClick = onClick,
        style = if (selected) Button3DStyle.Primary else Button3DStyle.Surface,
        height = TouchTarget.large,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else TextPrimary,
                modifier = Modifier.size(24.dp)
            )
            Text(
                text = label,
                color = if (selected) Color.White else TextPrimary,
                fontSize = TextSize.label,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                textAlign = TextAlign.Center,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}
