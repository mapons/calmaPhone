package org.calmaphone.app.features.calmawa.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.calmaphone.app.features.calmawa.ui.components.RecordAudioModal
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.features.calmawa.model.WhatsAppContact
import org.calmaphone.app.features.calmawa.ui.components.AudioWaveformVisualizer

@Composable
fun CalmaWaContactDetailScreen(
    contactId: String,
    viewModel: CalmaWaViewModel,
    modifier: Modifier = Modifier,
    onNavigateBack: (() -> Unit)? = null,
    isVideoCallsOverride: Boolean? = null,
    isAudioCallsOverride: Boolean? = null,
    contactOverride: WhatsAppContact? = null
) {
    val context = LocalContext.current
    val pinManager = LocalAppContainer.current.pinSecurityManager
    val isVideoCallsState by pinManager.isCalmaWaVideoCallsEnabled.collectAsStateWithLifecycle(initialValue = true)
    val isAudioCallsState by pinManager.isCalmaWaAudioCallsEnabled.collectAsStateWithLifecycle(initialValue = false)
    val isVideoCallsEnabled = isVideoCallsOverride ?: isVideoCallsState
    val isAudioCallsEnabled = isAudioCallsOverride ?: isAudioCallsState

    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val contact = contactOverride ?: remember(contactId, contacts) {
        viewModel.getContactById(contactId)
    }

    LaunchedEffect(contact) {
        if (contact != null) {
            viewModel.onContactOpened(contact)
        }
    }

    var showAudioModal by remember { mutableStateOf(false) }

    val isRecording by viewModel.isRecording.collectAsStateWithLifecycle()
    val recordingDuration by viewModel.recordingDurationSeconds.collectAsStateWithLifecycle()
    val amplitudes by viewModel.amplitudes.collectAsStateWithLifecycle()
    val recordedFile by viewModel.recordedAudioFile.collectAsStateWithLifecycle()
    val hasActiveCall by viewModel.hasActiveCall.collectAsStateWithLifecycle()
    val isConnectingCall by viewModel.isConnectingCall.collectAsStateWithLifecycle()

    BackHandler {
        if (showAudioModal) {
            viewModel.cancelRecording()
            showAudioModal = false
        } else if (isConnectingCall != null) {
            viewModel.clearConnectingCall()
        } else {
            onNavigateBack?.invoke()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                if (isRecording) {
                    viewModel.cancelRecording()
                    showAudioModal = false
                }
            } else if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.clearConnectingCall()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // T-220: a phone call takes the senior out of the recorder too, but without pausing this
    // screen: Calma's call screen is drawn over it in the same activity. The recording went on
    // under the call and came back as a long message of silence, ready to send. Aborted like
    // leaving the app.
    val telephony = LocalAppContainer.current.telephonyCallManager
    val phoneCallState by telephony.callStateFlow.collectAsStateWithLifecycle()
    val nativePhoneCall by telephony.nativeCallActive.collectAsStateWithLifecycle()
    val inPhoneCall = phoneCallState != null || nativePhoneCall
    LaunchedEffect(inPhoneCall) {
        if (inPhoneCall && isRecording) {
            viewModel.cancelRecording()
            showAudioModal = false
        }
    }

    val scrollState = rememberScrollState()

    if (contact == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(AppBackground),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.calma_wa_contact_not_found),
                color = TextSecondary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }
        return
    }

    if (isConnectingCall != null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(AppBackground)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(110.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF232D36)),
                    contentAlignment = Alignment.Center
                ) {
                    if (contact.photoUri != null) {
                        AsyncImage(
                            model = contact.photoUri,
                            contentDescription = contact.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Text(
                            text = contact.name.take(1).uppercase(),
                            color = Color.White,
                            fontSize = 44.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }

                Text(
                    text = contact.name,
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = SuccessGreen,
                        strokeWidth = 3.dp
                    )
                    Text(
                        text = if (isConnectingCall == "video") {
                            stringResource(R.string.calma_wa_connecting_videocall)
                        } else {
                            stringResource(R.string.calma_wa_connecting_call)
                        },
                        color = SuccessGreen,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // S-12: no CANCEL of its own. The shared VOLVER bar dispatches Back, and this
                // screen's BackHandler already clears the connecting state: one way out.
            }
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppBackground)
            .scrollIndicatorColumn(scrollState, contentPaddingEnd = 0.dp)
            .verticalScroll(scrollState)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Contact Header Card (Photo, Name, Phone)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(AppSurfaceVariant)
                .border(1.5.dp, Color(0x22FFFFFF), RoundedCornerShape(24.dp))
                .padding(vertical = 16.dp, horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(92.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF232D36))
                    .border(3.dp, SuccessGreen, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (contact.photoUri != null) {
                    AsyncImage(
                        model = contact.photoUri,
                        contentDescription = contact.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(54.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = contact.name,
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = contact.phoneNumber.ifBlank { "+${contact.phoneE164}" },
                color = SuccessGreen,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }

        // Active WhatsApp Call Banner / Immediate Hangup
        if (hasActiveCall) {
            Elevated3DButton(
                onClick = { viewModel.hangUpCall() },
                style = Button3DStyle.Danger,
                height = 70.dp,
                shape = RoundedCornerShape(18.dp),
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
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.call_hangup).uppercase(),
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.5.sp
                    )
                }
            }
        }

        // Action 1 — Open WhatsApp Chat
        Elevated3DButton(
            onClick = { viewModel.openChat(context, contact) },
            style = Button3DStyle.Success,
            height = 70.dp,
            shape = RoundedCornerShape(18.dp),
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
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.calma_wa_btn_chat).uppercase(),
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp
                )
            }
        }

        // Action 2 — WhatsApp Voice Note (Opens dedicated modal)
        Elevated3DButton(
            onClick = { showAudioModal = true },
            style = Button3DStyle.Primary,
            height = 70.dp,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.calma_wa_btn_record_audio).uppercase(),
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp
                )
            }
        }

        // Separation before WhatsApp call buttons
        if (isVideoCallsEnabled || isAudioCallsEnabled) {
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .height(1.5.dp)
                    .background(Color(0x33FFFFFF))
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        // Action 3 — WhatsApp Video Call (Configurable, default ON)
        if (isVideoCallsEnabled) {
            Elevated3DButton(
                onClick = { viewModel.launchVideoCall(context, contact) },
                style = Button3DStyle.Primary,
                height = 70.dp,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Videocam,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.calma_wa_btn_videocall).uppercase(),
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.5.sp
                    )
                }
            }
        }

        // Action 4 — WhatsApp Voice Audio Call (Configurable, default OFF)
        if (isAudioCallsEnabled) {
            Elevated3DButton(
                onClick = { viewModel.launchAudioCall(context, contact) },
                style = Button3DStyle.Primary,
                height = 70.dp,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Call,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.calma_wa_btn_voicecall).uppercase(),
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.5.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }

    if (showAudioModal) {
        RecordAudioModal(
            contactName = contact.name,
            isRecording = isRecording,
            recordingDurationSeconds = recordingDuration,
            amplitudes = amplitudes,
            recordedFile = recordedFile,
            onStartRecording = { viewModel.startRecording() },
            onStopRecording = { viewModel.stopRecording() },
            onCancelRecording = { viewModel.cancelRecording() },
            onSendAudio = {
                viewModel.sendRecordedAudio(context, contact)
                showAudioModal = false
            },
            onDismiss = {
                viewModel.cancelRecording()
                showAudioModal = false
            }
        )
    }
}
