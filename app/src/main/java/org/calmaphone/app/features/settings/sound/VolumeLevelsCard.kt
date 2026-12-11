package org.calmaphone.app.features.settings.sound

import android.content.Context
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.PrimaryBlue
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.features.settings.viewmodel.AdminSoundViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The three fixed levels: ring, in-call voice and notifications.
 * It owns the AudioManager and the slider state.
 */
@Composable
fun VolumeLevelsCard(viewModel: AdminSoundViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    val savedRingVolNullable by viewModel.ringVolumeLevel.collectAsState(initial = null)
    val savedVoiceVolNullable by viewModel.voiceVolumeLevel.collectAsState(initial = null)
    val savedNotifVolNullable by viewModel.notifVolumeLevel.collectAsState(initial = null)
    val savedRingtoneUri by viewModel.ringtoneUri.collectAsState(initial = null)
    val savedNotifToneUri by viewModel.notificationToneUri.collectAsState(initial = null)

    val maxRing = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_RING).toFloat() }
    val maxVoice = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL).toFloat() }
    val maxNotif = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION).toFloat() }

    var ringVolume by remember { mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_RING).toFloat()) }
    var voiceVolume by remember { mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_VOICE_CALL).toFloat()) }
    var notifVolume by remember { mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_NOTIFICATION).toFloat()) }

    // Synchronize local state with DataStore emissions
    LaunchedEffect(savedRingVolNullable) {
        savedRingVolNullable?.let { ringVolume = it.toFloat().coerceIn(0f, maxRing) }
    }
    LaunchedEffect(savedVoiceVolNullable) {
        savedVoiceVolNullable?.let { voiceVolume = it.toFloat().coerceIn(1f, maxVoice) }
    }
    LaunchedEffect(savedNotifVolNullable) {
        savedNotifVolNullable?.let { notifVolume = it.toFloat().coerceIn(0f, maxNotif) }
    }

    // Helper to play short audio sample upon slider release. T-217 (R-06): called once the level
    // is saved and enforced. Started alongside, it raced the enforcement, which on phones that link
    // the ring and notification volumes put the ring back first: every sample sounded the same.
    fun playPreview(streamType: Int) {
        try {
            val uri = when (streamType) {
                AudioManager.STREAM_RING -> savedRingtoneUri?.let { Uri.parse(it) } ?: RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
                AudioManager.STREAM_NOTIFICATION -> savedNotifToneUri?.let { Uri.parse(it) } ?: RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_NOTIFICATION)
                else -> null
            }
            if (uri != null) {
                val ringtone = RingtoneManager.getRingtone(context, uri)
                ringtone?.let {
                    @Suppress("DEPRECATION")
                    it.streamType = streamType
                    it.play()
                    scope.launch {
                        delay(1200)
                        org.calmaphone.app.core.util.catchNonCancellation("VolumeLevelsCard", "Failed to stop preview ringtone") {
                            ringtone.stop()
                        }
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("AdminSoundSubmenu", "Error playing audio sample", e)
        }
    }

    // -------------------------------------------------------------
    // CARD: Volume Adjustment and Testing
    // -------------------------------------------------------------
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppSurface)
            .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                text = stringResource(R.string.sound_fixed_levels_title),
                color = TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Black
            )

            // 1. Ringtone / Ringer volume
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Phone, null, tint = PrimaryBlueLight, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.sound_ring_volume), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Box(contentAlignment = Alignment.Center) {
                    Slider(
                        value = ringVolume,
                        onValueChange = {
                            ringVolume = it
                            audioManager.setStreamVolume(AudioManager.STREAM_RING, it.toInt(), 0)
                            viewModel.updateConfiguredVolumes(ring = it.toInt())
                        },
                        onValueChangeFinished = {
                            scope.launch {
                                viewModel.setRingVolume(ringVolume.toInt())
                                playPreview(AudioManager.STREAM_RING)
                            }
                        },
                        valueRange = 0f..maxRing,
                        colors = SliderDefaults.colors(thumbColor = PrimaryBlueLight, activeTrackColor = PrimaryBlue)
                    )
                    Text(
                        text = "${((ringVolume / maxRing) * 100).toInt()}%",
                        color = PrimaryBlueLight,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            // 2. In-call voice volume
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.PhoneInTalk, null, tint = SuccessGreen, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.sound_voice_volume), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Box(contentAlignment = Alignment.Center) {
                    Slider(
                        value = voiceVolume,
                        onValueChange = {
                            voiceVolume = it
                            audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, it.toInt(), 0)
                            viewModel.updateConfiguredVolumes(voice = it.toInt())
                        },
                        onValueChangeFinished = {
                            scope.launch {
                                viewModel.setVoiceVolume(voiceVolume.toInt())
                                playPreview(AudioManager.STREAM_VOICE_CALL)
                            }
                        },
                        valueRange = 1f..maxVoice,
                        colors = SliderDefaults.colors(thumbColor = SuccessGreen, activeTrackColor = SuccessGreen)
                    )
                    Text(
                        text = "${((voiceVolume / maxVoice) * 100).toInt()}%",
                        color = SuccessGreen,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            // 3. Notification sound volume
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.NotificationsActive, null, tint = PrimaryBlueLight, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.sound_notif_volume), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Box(contentAlignment = Alignment.Center) {
                    Slider(
                        value = notifVolume,
                        onValueChange = {
                            notifVolume = it
                            audioManager.setStreamVolume(AudioManager.STREAM_NOTIFICATION, it.toInt(), 0)
                            viewModel.updateConfiguredVolumes(notif = it.toInt())
                        },
                        onValueChangeFinished = {
                            scope.launch {
                                viewModel.setNotifVolume(notifVolume.toInt())
                                playPreview(AudioManager.STREAM_NOTIFICATION)
                            }
                        },
                        valueRange = 0f..maxNotif,
                        colors = SliderDefaults.colors(thumbColor = PrimaryBlueLight, activeTrackColor = PrimaryBlue)
                    )
                    Text(
                        text = "${((notifVolume / maxNotif) * 100).toInt()}%",
                        color = PrimaryBlueLight,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }
    }
}
