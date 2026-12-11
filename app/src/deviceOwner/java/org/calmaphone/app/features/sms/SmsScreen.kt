package org.calmaphone.app.features.sms

import android.content.Context
import org.calmaphone.app.core.designsystem.HideSystemBarsInDialog
import androidx.activity.compose.BackHandler
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SignalCellularOff
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.calmaphone.app.core.designsystem.contentColorFor3DStyle
import org.calmaphone.app.core.designsystem.VoiceWaveIndicator
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.policy.Distribution
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.scrollIndicator
import org.calmaphone.app.core.designsystem.seniorClickable
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.DangerRedDark
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.theme.WarningAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import org.calmaphone.app.core.data.model.SimpleSms
import org.calmaphone.app.core.util.SeniorClock
import java.util.Locale

@Composable
fun SmsScreen(
    onNavigateBack: () -> Unit,
    smsLoader: (suspend () -> List<SimpleSms>)? = null,
    simReadyChecker: ((Context) -> Boolean)? = null,
    ttsEnabled: Boolean = Distribution.TTS_ENABLED
) {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    // T-302: the manager is requested only when read-aloud exists in this build.
    val ttsManager = if (ttsEnabled) container.ttsManager else null

    var smsList by remember { mutableStateOf(container.smsRepository.getCachedInbox()) }
    var isLoading by remember { mutableStateOf(smsList.isEmpty()) }
    var selectedSms by remember { mutableStateOf<SimpleSms?>(null) }
    var listeningSms by remember { mutableStateOf<SimpleSms?>(null) }
    var isSimReady by remember { mutableStateOf(simReadyChecker?.invoke(context) ?: checkSimCardReady(context)) }

    // N-05: what counts as "new" is decided by the caregiver-visible read marker, not by the
    // provider's READ column.
    //
    // The list used to group on SimpleSms.isRead, which mirrors Telephony.Sms.READ. Only the
    // default SMS app may write that column, and this app is not one, so nothing could ever
    // clear it: messages stayed under "NEW" until the senior opened the system Messages app,
    // which on a kiosk device is never. MESSAGES_VIEWED_AT is the rule the Home feed already
    // uses, and this screen already stamps it on open -- so it is read BEFORE the stamp lands,
    // and the section empties on the next visit.
    val viewedAtOnOpen = remember { container.pinSecurityManager.messagesViewedAtNow() }

    LaunchedEffect(Unit) {
        isSimReady = simReadyChecker?.invoke(context) ?: checkSimCardReady(context)
        smsList = withContext(Dispatchers.IO) {
            smsLoader?.invoke() ?: container.smsRepository.getInbox()
        }
        isLoading = false
        container.pinSecurityManager.setMessagesViewedAt(System.currentTimeMillis())
    }

    BackHandler(enabled = listeningSms != null) {
        ttsManager?.stop()
        listeningSms = null
    }

    BackHandler(enabled = listeningSms == null && selectedSms != null) {
        ttsManager?.stop()
        selectedSms = null
    }

    BackHandler(enabled = listeningSms == null && selectedSms == null) {
        onNavigateBack()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.home_tile_messages),
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Black
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (!isSimReady) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(DangerRedDark)
                    .border(2.dp, DangerRed, RoundedCornerShape(18.dp))
                    .padding(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.SignalCellularOff,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    // S-14: the SIM is not ready, which Home calls "no SIM card". This said
                    // "No coverage", a different fault with a different fix.
                    Text(
                        text = stringResource(R.string.home_alert_no_sim_title),
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (selectedSms == null) {
            if (smsList.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // S-14: the spinner OR the empty message, never both: "No messages"
                        // under a spinner told the senior their messages were gone.
                        if (isLoading) {
                            CircularProgressIndicator(color = PrimaryBlueLight)
                        } else {
                            Text(
                                text = stringResource(R.string.no_messages),
                                color = TextSecondary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            } else {
                val listState = androidx.compose.foundation.lazy.rememberLazyListState()
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize().scrollIndicator(listState)
                ) {
                    val smsCard: @Composable (SimpleSms) -> Unit = { sms ->
                        // F-07: how long ago, in the device's language, rather than a fixed
                        // "d MMM, HH:mm". "hace 5 min" is what the reader wants to know; a
                        // timestamp asks them to work it out.
                        val formattedDate = SeniorClock.formatTimeAgo(context, sms.date).toString()
                        // N-05: the highlight follows the same rule as the section above it.
                        val isNew = !sms.isSentByMe && sms.date > viewedAtOnOpen

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(AppSurface)
                                .border(
                                    width = if (isNew) 2.5.dp else 1.5.dp,
                                    color = when {
                                        isNew -> WarningAmber
                                        sms.isSentByMe -> PrimaryBlueLight.copy(alpha = 0.5f)
                                        else -> Color(0x33FFFFFF)
                                    },
                                    shape = RoundedCornerShape(20.dp)
                                )
                                // F-07: the design system's gesture, like every other card in
                                // the app -- press feedback, haptics, the 300ms debounce that
                                // absorbs a tremor, and the drag tolerance that lets a finger
                                // slide off without the tap being lost.
                                .seniorClickable { selectedSms = sms }
                                .padding(16.dp)
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // T-213 R-07: without a weighted slot the sender grew under
                                    // the date and the two overlapped. The sender now ellipsizes
                                    // and the date keeps its one line.
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = if (sms.isSentByMe) Icons.AutoMirrored.Filled.CallMade else Icons.AutoMirrored.Filled.CallReceived,
                                            contentDescription = null,
                                            tint = if (sms.isSentByMe) PrimaryBlueLight else SuccessGreen,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            // S-22: a hardcoded arrow prefix was the only sign
                                            // of a sent message; it is now a translated "To …".
                                            text = if (sms.isSentByMe) stringResource(R.string.sms_sent_to, sms.senderName) else sms.senderName,
                                            color = TextPrimary,
                                            fontSize = 19.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = formattedDate,
                                        color = TextSecondary,
                                        fontSize = TextSize.status,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = sms.body,
                                    color = TextSecondary,
                                    fontSize = TextSize.label,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    val unread = smsList.filter { !it.isSentByMe && it.date > viewedAtOnOpen }
                    val older = smsList.filterNot { m -> unread.any { it.id == m.id } }

                    if (unread.isNotEmpty()) {
                        item(key = "section_unread") {
                            Text(
                                text = stringResource(R.string.sms_section_new, unread.size),
                                color = WarningAmber,
                                fontSize = TextSize.label,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.sp
                            )
                        }
                        items(unread, key = { "unread_" + it.id }) { sms -> smsCard(sms) }
                        item(key = "section_older") {
                            Text(
                                text = stringResource(R.string.sms_section_inbox),
                                color = TextSecondary,
                                fontSize = TextSize.label,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.sp,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                    items(older, key = { it.id }) { sms -> smsCard(sms) }
                }
            }
        } else {
        val sms = selectedSms!!
        val isSuspiciousSms = remember(sms) {
            val isKnownContact = sms.senderName.isNotBlank() && sms.senderName != sms.address
            org.calmaphone.app.core.policy.SmsSecurityFilter.isSuspiciousMessage(
                isKnownContact = isKnownContact,
                body = sms.body
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (isSuspiciousSms) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(WarningAmber.copy(alpha = 0.18f))
                        .border(2.dp, WarningAmber, RoundedCornerShape(18.dp))
                        .padding(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = WarningAmber,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.sms_suspicious_link_warning),
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(AppSurfaceVariant)
                    .padding(20.dp)
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.from_sender, sms.senderName),
                        color = PrimaryBlueLight,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = sms.body,
                        color = TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 32.sp
                    )
                }
            }

            // T-302: no listen button when text-to-speech is off.
            if (ttsEnabled) {
                Elevated3DButton(
                    onClick = {
                        listeningSms = sms
                    },
                    style = Button3DStyle.Primary,
                    height = 70.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.listen_message).uppercase(),
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }
    }
    }

    listeningSms?.takeIf { ttsEnabled }?.let { sms ->
        SmsListenDialog(
            sms = sms,
            onDismiss = { listeningSms = null }
        )
    }
}

/**
 * Dedicated listening dialog allowing senior users to hear messages aloud,
 * stop or replay the speech, and dismiss cleanly.
 */
@Composable
private fun SmsListenDialog(
    sms: SimpleSms,
    onDismiss: () -> Unit
) {
    val ttsManager = LocalAppContainer.current.ttsManager
    val isSpeaking by ttsManager.isSpeakingFlow.collectAsState()

    LaunchedEffect(sms) {
        ttsManager.speakAlert(sms.senderName, sms.body)
    }

    DisposableEffect(Unit) {
        onDispose {
            ttsManager.stop()
        }
    }

    Dialog(
        onDismissRequest = {
            ttsManager.stop()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        HideSystemBarsInDialog()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AppBackground.copy(alpha = 0.96f))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(32.dp))
                    .background(AppSurface)
                    .border(3.dp, WarningAmber, RoundedCornerShape(32.dp))
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                VoiceWaveIndicator(
                    isSpeaking = isSpeaking,
                    barCount = 7
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = stringResource(R.string.from_sender, sms.senderName),
                    color = PrimaryBlueLight,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(12.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(AppSurfaceVariant)
                        .padding(18.dp)
                ) {
                    Text(
                        text = "\"${sms.body}\"",
                        color = TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 30.sp
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Toggle speech: Stop when playing, listen again when stopped
                if (isSpeaking) {
                    Elevated3DButton(
                        onClick = {
                            ttsManager.stop()
                        },
                        style = Button3DStyle.Danger,
                        height = 70.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.stop_speech).uppercase(),
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                } else {
                    Elevated3DButton(
                        onClick = {
                            ttsManager.speakAlert(sms.senderName, sms.body)
                        },
                        style = Button3DStyle.Primary,
                        height = 70.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.listen_again).uppercase(),
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Close button
                Elevated3DButton(
                    onClick = {
                        ttsManager.stop()
                        onDismiss()
                    },
                    style = Button3DStyle.Surface,
                    height = 64.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = null,
                        tint = contentColorFor3DStyle(Button3DStyle.Surface),
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.close_action).uppercase(),
                        color = contentColorFor3DStyle(Button3DStyle.Surface),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

private fun checkSimCardReady(context: Context): Boolean {
    return try {
        val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val simState = telephonyManager?.simState ?: TelephonyManager.SIM_STATE_UNKNOWN
        simState == TelephonyManager.SIM_STATE_READY
    } catch (e: Exception) {
        false
    }
}
