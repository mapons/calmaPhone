package org.calmaphone.app.features.call

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import org.calmaphone.app.R
import androidx.compose.ui.res.stringResource
import org.calmaphone.app.core.designsystem.contentColorFor3DStyle
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.Keypad3D
import org.calmaphone.app.core.designsystem.Keypad3DDefaults
import org.calmaphone.app.core.telephony.CalmaInCallService
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.DangerRedDark
import org.calmaphone.app.core.theme.DangerRedLight
import org.calmaphone.app.core.theme.PrimaryBlueDark
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.telephony.model.ActiveCallState
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import kotlinx.coroutines.delay

@Composable
fun ActiveCallScreen(
    callState: ActiveCallState,
    userCanToggleHandsfree: Boolean = false,
    antiScamWarningEnabled: Boolean = true,
    secretFamilyWord: String = "",
    onAnswerCall: () -> Unit,
    onHangupCall: () -> Unit,
    /** S-19: calls the same number again from the error screen; null hides the button. */
    onRetryCall: ((String) -> Unit)? = null
) {
    // S-02: Back never ends a live call. An edge swipe, a palm or a stray tap on the transient
    // system Back used to hang up the call or decline a ringing one, with no confirmation; only
    // the on-screen buttons end or decline it now. The handler still claims the press, so the
    // kiosk floor below never sees it. On the error screen, where the call is already over,
    // Back closes that screen.
    BackHandler {
        if (callState is ActiveCallState.Error) onHangupCall()
    }

    var callDurationSeconds by remember { mutableIntStateOf(0) }
    // S-16: a keypad during the call, for automated lines ("press 1 for appointments").
    var showKeypad by remember { mutableStateOf(false) }
    // F-04: the real route, from Telecom, not a local guess. This was `remember { false }`, so
    // with "automatic hands-free" on the button offered to ENABLE the speaker while the speaker
    // was already live -- and pressing it turned the speaker off.
    val isSpeakerOn by CalmaInCallService.isSpeakerOn.collectAsState()

    // Call duration timer while call is active
    LaunchedEffect(callState?.identity) {
        if (callState is ActiveCallState.Ongoing) {
            callDurationSeconds = 0
            while (true) {
                delay(1000)
                callDurationSeconds++
            }
        }
    }

    // Auto-dismiss timeout for Call Error (6s) or Unanswered Dialing (45s)
    LaunchedEffect(callState?.identity) {
        when (callState) {
            is ActiveCallState.Error -> {
                // S-19: 30 s, not 6. Six seconds was too short to read the reason at a senior's
                // pace; the screen's own button and Back close it sooner.
                delay(30_000)
                onHangupCall()
            }
            is ActiveCallState.Dialing -> {
                delay(45000)
                onHangupCall()
            }
            else -> {}
        }
    }

    val pulseScale = remember { Animatable(1f) }
    LaunchedEffect(callState?.identity) {
        if (callState is ActiveCallState.Ringing || callState is ActiveCallState.Dialing) {
            pulseScale.animateTo(
                targetValue = 1.12f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 600),
                    repeatMode = RepeatMode.Reverse
                )
            )
        } else {
            pulseScale.snapTo(1f)
        }
    }

    val name = when (callState) {
        is ActiveCallState.Ringing -> callState.callerName
        is ActiveCallState.Dialing -> callState.contactName
        is ActiveCallState.Ongoing -> callState.contactName
        is ActiveCallState.Error -> callState.contactName
    }
    val number = when (callState) {
        is ActiveCallState.Ringing -> callState.callerNumber
        is ActiveCallState.Dialing -> callState.contactNumber
        is ActiveCallState.Ongoing -> callState.contactNumber
        is ActiveCallState.Error -> callState.contactNumber
    }
    val photoUri = when (callState) {
        is ActiveCallState.Ringing -> callState.photoUri
        is ActiveCallState.Dialing -> callState.photoUri
        is ActiveCallState.Ongoing -> callState.photoUri
        is ActiveCallState.Error -> callState.photoUri
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // T-316: the buttons below are never squeezed. The upper area (status header plus
            // photo, error card or in-call keypad) takes the space that is left and scrolls
            // when it does not fit, so HANG UP / ANSWER keep their full height on every screen
            // and font scale. The in-call keypad sits on a compact key height on a short area.
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val compactKeypad = showKeypad && maxHeight < COMPACT_KEYPAD_BELOW
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    // Header on top, the middle content centred in what is left below it.
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // 1. Call Status Header
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(top = if (compactKeypad) 8.dp else 28.dp)
                    ) {
                        when (callState) {
                            is ActiveCallState.Ringing -> {
                                Text(
                                    text = stringResource(R.string.call_ringing).uppercase(),
                                    color = SuccessGreen,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.sp
                                )
                            }
                            is ActiveCallState.Dialing -> {
                                Text(
                                    text = stringResource(R.string.call_dialing).uppercase(),
                                    color = PrimaryBlueLight,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.sp
                                )
                            }
                            is ActiveCallState.Ongoing -> {
                                val minutes = callDurationSeconds / 60
                                val seconds = callDurationSeconds % 60
                                val timeStr = String.format(java.util.Locale.ROOT, "%02d:%02d", minutes, seconds)

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(SuccessGreen)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${stringResource(R.string.call_ongoing).uppercase()} ($timeStr)",
                                        color = SuccessGreen,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            is ActiveCallState.Error -> {
                                Text(
                                    text = stringResource(R.string.call_error).uppercase(),
                                    color = DangerRedLight,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.sp
                                )
                            }
                        }
                    }

                    // 2. Contact Photo / Error Card, or the in-call keypad (S-16)
                    if (showKeypad && callState is ActiveCallState.Ongoing) {
                        Keypad3D(
                            onDigitClick = { digit -> digit.firstOrNull()?.let { CalmaInCallService.playDtmf(it) } },
                            onDeleteClick = {},
                            showDelete = false,
                            keyHeight = if (compactKeypad) {
                                Keypad3DDefaults.CompactKeyHeight
                            } else {
                                Keypad3DDefaults.KeyHeight
                            }
                        )
                    } else {
                        if (callState is ActiveCallState.Error) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(Color(0xFF2E0909))
                                    .border(2.dp, DangerRed, RoundedCornerShape(20.dp))
                                    .padding(20.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = stringResource(R.string.cd_error),
                                    tint = DangerRedLight,
                                    modifier = Modifier.size(72.dp)
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = name,
                                    color = Color.White,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Black,
                                    textAlign = TextAlign.Center
                                )
                                if (number.isNotBlank() && number != name) {
                                    Text(
                                        text = number,
                                        color = TextSecondary,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = callState.errorMessage,
                                    color = Color.White,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .scale(pulseScale.value)
                                        .size(170.dp)
                                        .shadow(16.dp, CircleShape)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(PrimaryBlueLight, PrimaryBlueDark)
                                            )
                                        )
                                        .border(4.dp, Color.White, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (photoUri != null) {
                                        AsyncImage(
                                            model = photoUri,
                                            contentDescription = name,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        val initial = name.trim().take(1).uppercase()
                                        if (initial.isNotEmpty()) {
                                            Text(
                                                text = initial,
                                                color = Color.White,
                                                fontSize = 72.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Person,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(90.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(24.dp))

                                Text(
                                    text = name,
                                    color = TextPrimary,
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.Black,
                                    textAlign = TextAlign.Center
                                )

                                if (number.isNotBlank() && number != name) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = number,
                                        color = TextSecondary,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                // Selective auto-answer 4-second countdown banner (trusted contacts only)
                                val autoAnswerRemaining = (callState as? ActiveCallState.Ringing)?.autoAnswerSecondsRemaining
                                if (autoAnswerRemaining != null) {
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(SuccessGreen.copy(alpha = 0.16f))
                                            .border(2.dp, SuccessGreen, RoundedCornerShape(16.dp))
                                            .padding(horizontal = 16.dp, vertical = 12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = null,
                                            tint = SuccessGreen,
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = stringResource(R.string.call_auto_answer_countdown, autoAnswerRemaining),
                                            color = TextPrimary,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                // Anti-scam warning banner for external/unknown incoming callers
                                val isUnknownIncoming = (callState is ActiveCallState.Ringing && callState.isUnknownCaller) ||
                                    (callState is ActiveCallState.Ongoing && callState.isUnknownCaller)
                                if (antiScamWarningEnabled && isUnknownIncoming) {
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(WarningAmber.copy(alpha = 0.18f))
                                            .border(2.dp, WarningAmber, RoundedCornerShape(16.dp))
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.Warning,
                                                contentDescription = null,
                                                tint = WarningAmber,
                                                modifier = Modifier.size(26.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(R.string.call_unknown_warning_title),
                                                color = TextPrimary,
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                        }
                                        Text(
                                            text = stringResource(R.string.call_unknown_warning_body),
                                            color = TextPrimary,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (secretFamilyWord.isNotBlank()) {
                                            Text(
                                                text = stringResource(R.string.call_unknown_secret_word, secretFamilyWord),
                                                color = TextPrimary,
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(0.dp))
                }
            }

            // 3. Giant Action Buttons
            when (callState) {
                is ActiveCallState.Ringing -> {
                    // F-04: ANSWER dominates, DECLINE is secondary and below it.
                    //
                    // They used to be identical 84dp buttons side by side, distinguished only by
                    // colour. For a senior with a tremor or cataracts that is a coin flip on the
                    // one interaction this product exists for, and the wrong half hangs up on
                    // their family. Answering is the common case and gets the full width; the
                    // separation also means a mis-aimed tap lands on nothing rather than on
                    // decline.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 30.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        // S-19: the 60 %-wide DECLINE sat against the left edge.
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Elevated3DButton(
                            onClick = onAnswerCall,
                            style = Button3DStyle.Success,
                            height = 96.dp,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Call,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Text(
                                text = stringResource(R.string.call_answer).uppercase(),
                                color = Color.White,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Black
                            )
                        }

                        Elevated3DButton(
                            onClick = onHangupCall,
                            style = Button3DStyle.Danger,
                            height = 64.dp,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth(0.6f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CallEnd,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.call_decline).uppercase(),
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }
                is ActiveCallState.Dialing, is ActiveCallState.Ongoing -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Speakerphone button
                        if (userCanToggleHandsfree) {
                            Elevated3DButton(
                                onClick = {
                                    // The new state is published back by onCallAudioStateChanged.
                                    CalmaInCallService.setSpeakerphone(!isSpeakerOn)
                                },
                                style = if (isSpeakerOn) Button3DStyle.Primary else Button3DStyle.Surface,
                                height = 60.dp,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = null,
                                    tint = if (isSpeakerOn) Color.White else PrimaryBlueLight,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(if (isSpeakerOn) R.string.call_speaker_active else R.string.call_speaker_enable).uppercase(),
                                    // C-01: Surface is a white button in the light theme, so the
                                    // speaker-off label was invisible and the control degraded to
                                    // a bare icon during a live call.
                                    color = if (isSpeakerOn) Color.White else contentColorFor3DStyle(Button3DStyle.Surface),
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (callState is ActiveCallState.Ongoing) {
                            Elevated3DButton(
                                onClick = { showKeypad = !showKeypad },
                                style = if (showKeypad) Button3DStyle.Primary else Button3DStyle.Surface,
                                height = 60.dp,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Dialpad,
                                    contentDescription = null,
                                    tint = if (showKeypad) Color.White else PrimaryBlueLight,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(if (showKeypad) R.string.call_keypad_hide else R.string.call_keypad_show),
                                    color = if (showKeypad) Color.White else contentColorFor3DStyle(Button3DStyle.Surface),
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // Giant Red Hang Up Button
                        Elevated3DButton(
                            onClick = onHangupCall,
                            style = Button3DStyle.Danger,
                            height = 80.dp,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.CallEnd,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.call_hangup).uppercase(),
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }
                is ActiveCallState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // S-19: after "busy" or "no coverage" the senior had to find the contact
                        // again; one press tries the same number.
                        if (onRetryCall != null && callState.contactNumber.isNotBlank()) {
                            Elevated3DButton(
                                onClick = { onRetryCall(callState.contactNumber) },
                                style = Button3DStyle.Success,
                                height = 80.dp,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Call,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(32.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = stringResource(R.string.call_retry),
                                    color = Color.White,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                        // Back to Home after the error; Surface, not the hang-up red, since the
                        // call is already over.
                        Elevated3DButton(
                            onClick = onHangupCall,
                            style = Button3DStyle.Surface,
                            height = 64.dp,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.call_return_home).uppercase(),
                                color = contentColorFor3DStyle(Button3DStyle.Surface),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * T-316: below this height of the upper call area the in-call keypad switches to compact keys. The
 * full keypad needs 302dp (four rows; it has no delete key since T-216) plus the status header
 * (about 60dp), and both grow with the font scale.
 */
private val COMPACT_KEYPAD_BELOW: Dp = 450.dp
