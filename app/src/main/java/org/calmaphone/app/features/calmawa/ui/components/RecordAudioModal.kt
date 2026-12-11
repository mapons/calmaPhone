package org.calmaphone.app.features.calmawa.ui.components

import android.Manifest
import org.calmaphone.app.core.designsystem.HideSystemBarsInDialog
import android.content.pm.PackageManager
import org.calmaphone.app.core.designsystem.SeniorBannerStyle
import org.calmaphone.app.core.designsystem.showSeniorBanner
import android.app.Activity
import androidx.core.app.ActivityCompat
import org.calmaphone.app.core.di.LocalAppContainer
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.contentColorFor3DStyle
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.theme.WarningAmber
import java.io.File

@Composable
fun RecordAudioModal(
    contactName: String,
    isRecording: Boolean,
    recordingDurationSeconds: Int,
    amplitudes: List<Float>,
    recordedFile: File?,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onCancelRecording: () -> Unit,
    onSendAudio: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    // S-11: a finished recording is only thrown away after the senior confirms it.
    var confirmDiscard by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

    if (confirmDiscard) {
        org.calmaphone.app.core.designsystem.SeniorDialog(
            title = stringResource(R.string.calma_wa_discard_title),
            message = stringResource(R.string.calma_wa_discard_message),
            confirmLabel = stringResource(R.string.calma_wa_discard_confirm),
            confirmStyle = Button3DStyle.Danger,
            dismissLabel = stringResource(R.string.calma_wa_discard_keep),
            onConfirm = {
                confirmDiscard = false
                onCancelRecording()
            },
            onDismiss = { confirmDiscard = false }
        )
    }

    val featureStateManager = LocalAppContainer.current.featureStateManager
    val scope = rememberCoroutineScope()
    var isPermanentDenialDetected by remember { mutableStateOf(false) }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val isMicPermanentlyDenied: Boolean = run {
        if (hasMicPermission) return@run false
        if (isPermanentDenialDetected) return@run true
        val manager = featureStateManager
        val activity = context as? Activity
        val markedDenied = manager.isPermissionPermanentlyDenied("perm_record_audio")
        val requested = manager.isPermissionRequested("perm_record_audio")
        markedDenied || (requested && activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO))
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            onStartRecording()
        } else {
            val activity = context as? Activity
            val rationale = activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
            if (!rationale) {
                isPermanentDenialDetected = true
            }
            scope.launch {
                featureStateManager.markPermissionRequested("perm_record_audio")
                if (!rationale) {
                    featureStateManager.markPermissionPermanentlyDenied("perm_record_audio", true)
                }
            }
            if (rationale) {
                context.showSeniorBanner(
                    messageRes = R.string.calma_wa_permission_mic_required,
                    style = SeniorBannerStyle.Warning
                )
            }
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    Dialog(
        onDismissRequest = {
            if (isRecording) onCancelRecording()
            onDismiss()
        },
        // S-11: a tap outside the card no longer throws the recording away. The card covers 92 %
        // of the width, so the dimmed area -- including the VOLVER bar the senior has learned to
        // use -- was an easy, silent way to lose a finished voice message.
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        HideSystemBarsInDialog()
        Card(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(28.dp))
                .border(2.dp, Color(0x33FFFFFF), RoundedCornerShape(28.dp)),
            colors = CardDefaults.cardColors(containerColor = AppSurface),
            shape = RoundedCornerShape(28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header with contact name
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.calma_wa_btn_record_audio),
                            color = TextSecondary,
                            fontSize = TextSize.label,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = contactName,
                            color = TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1
                        )
                    }

                    Elevated3DButton(
                        onClick = {
                            if (isRecording) onCancelRecording()
                            onDismiss()
                        },
                        style = Button3DStyle.Surface,
                        height = 48.dp,
                        shape = RoundedCornerShape(12.dp),
                        // T-303: the height is the button's own (a minimum); the modifier sets only the width.
                        // T-317: 48dp leaves 20dp of content width after the button's 14dp side padding,
                        // so the 20dp icon draws at full size and the touch target meets the 48dp minimum.
                        modifier = Modifier.width(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.close_action),
                            tint = contentColorFor3DStyle(Button3DStyle.Surface),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Recording State Area
                if (isRecording) {
                    val minutes = recordingDurationSeconds / 60
                    val seconds = recordingDurationSeconds % 60
                    val timeFormatted = "%02d:%02d".format(minutes, seconds)

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .scale(pulseScale)
                                .clip(CircleShape)
                                .background(DangerRed)
                        )
                        Text(
                            text = stringResource(R.string.calma_wa_recording).uppercase(),
                            color = DangerRed,
                            fontSize = TextSize.label,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            text = timeFormatted,
                            color = TextPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black
                        )
                    }

                    AudioWaveformVisualizer(
                        amplitudes = amplitudes,
                        waveColor = DangerRed,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    // T-219: stacked, full width, the main action first. Side by side, CANCELAR got
                    // the narrower half and broke mid-word ("CANCELA / R") at MIUI's font size.
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Elevated3DButton(
                            onClick = onStopRecording,
                            style = Button3DStyle.Surface,
                            height = 58.dp,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Stop, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.calma_wa_btn_stop).uppercase(),
                                    color = contentColorFor3DStyle(Button3DStyle.Surface),
                                    fontSize = TextSize.label,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }

                        Elevated3DButton(
                            onClick = onCancelRecording,
                            style = Button3DStyle.Danger,
                            height = 58.dp,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.cancel).uppercase(),
                                color = Color.White,
                                fontSize = TextSize.label,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else if (recordedFile != null && recordedFile.exists() && recordedFile.length() > 0) {
                    // Audio captured and ready to send
                    val minutes = recordingDurationSeconds / 60
                    val seconds = recordingDurationSeconds % 60
                    val timeFormatted = "%02d:%02d".format(minutes, seconds)

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(SuccessGreen)
                            )
                            Text(
                                text = stringResource(R.string.calma_wa_recorded).uppercase(),
                                color = SuccessGreen,
                                fontSize = TextSize.label,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = timeFormatted,
                                color = TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        AudioWaveformVisualizer(
                            amplitudes = amplitudes,
                            waveColor = SuccessGreen,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                    }

                    // T-219: stacked like the recording controls above.
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Elevated3DButton(
                            onClick = onSendAudio,
                            style = Button3DStyle.Success,
                            height = 58.dp,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.calma_wa_btn_send).uppercase(),
                                    color = Color.White,
                                    fontSize = TextSize.label,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }

                        Elevated3DButton(
                            onClick = { confirmDiscard = true },
                            style = Button3DStyle.Surface,
                            height = 58.dp,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.cancel).uppercase(),
                                color = contentColorFor3DStyle(Button3DStyle.Surface),
                                fontSize = TextSize.label,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else if (isMicPermanentlyDenied) {
                    // T-146 / PM-07: Permanent denial state - big icon + ask family + single VOLVER
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            tint = DangerRed,
                            modifier = Modifier.size(56.dp)
                        )
                        Text(
                            text = stringResource(R.string.permission_missing_ask_family),
                            color = TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Elevated3DButton(
                            onClick = onDismiss,
                            style = Button3DStyle.Surface,
                            height = 64.dp,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                                tint = TextPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.back_to_home).uppercase(),
                                color = TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else {
                    // Initial idle state: Big Microphone button to record
                    Text(
                        text = stringResource(R.string.record_audio_tap_to_start),
                        color = TextSecondary,
                        fontSize = TextSize.label,
                        textAlign = TextAlign.Center
                    )

                    Elevated3DButton(
                        onClick = {
                            val hasPermission = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPermission) {
                                onStartRecording()
                            } else {
                                val activity = context as? Activity
                                val markedDenied = featureStateManager.isPermissionPermanentlyDenied("perm_record_audio")
                                val requested = featureStateManager.isPermissionRequested("perm_record_audio")
                                val permanentlyDeniedNow = markedDenied || (requested && activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO))
                                if (permanentlyDeniedNow) {
                                    isPermanentDenialDetected = true
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        },
                        style = Button3DStyle.Primary,
                        height = 72.dp,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.calma_wa_btn_record_audio).uppercase(),
                                color = Color.White,
                                fontSize = TextSize.label,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }
            }
        }
    }
}
