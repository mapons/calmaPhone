package org.calmaphone.app.features.settings.sound

import android.content.Context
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
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import org.calmaphone.app.core.policy.Distribution
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.PrimaryBlue
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import org.calmaphone.app.features.settings.viewmodel.AdminSoundViewModel
import kotlinx.coroutines.launch

/**
 * Ringtone, notification tone, vibration and the read-aloud switch.
 */
@Composable
fun RingtonesAndVibrationCard(
    viewModel: AdminSoundViewModel,
    onPickRingtone: () -> Unit,
    onPickNotificationTone: () -> Unit,
    ttsEnabled: Boolean = Distribution.TTS_ENABLED
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val savedRingtoneUri by viewModel.ringtoneUri.collectAsState(initial = null)
    val savedNotifToneUri by viewModel.notificationToneUri.collectAsState(initial = null)
    val vibrateOnNotifications by viewModel.vibrateOnNotifications.collectAsState(initial = true)
    val ttsAutoRead by viewModel.isTtsAutoReadEnabled.collectAsState(initial = false)
    val buttonClickSounds by viewModel.isButtonClickSoundEnabled.collectAsState(initial = true)

    fun getRingtoneTitle(uriStr: String?, type: Int): String {
        return try {
            val uri = uriStr?.let { Uri.parse(it) } ?: RingtoneManager.getActualDefaultRingtoneUri(context, type)
            if (uri != null) {
                val ringtone = RingtoneManager.getRingtone(context, uri)
                ringtone?.getTitle(context) ?: context.getString(R.string.settings_default_ringtone)
            } else {
                context.getString(R.string.settings_default_ringtone)
            }
        } catch (e: Exception) {
            android.util.Log.d("RingtonesAndVibration", "Could not resolve ringtone title", e)
            context.getString(R.string.settings_default_ringtone)
        }
    }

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
                text = stringResource(R.string.sound_ringtones_title),
                color = TextPrimary,
                fontWeight = FontWeight.Black
            )

            // Ringtone Picker
            val ringtoneName = remember(savedRingtoneUri) {
                getRingtoneTitle(savedRingtoneUri, RingtoneManager.TYPE_RINGTONE)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.MusicNote, null, tint = PrimaryBlueLight, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(stringResource(R.string.sound_ringtone_title), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(ringtoneName, color = PrimaryBlueLight, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Elevated3DButton(
                    onClick = { onPickRingtone() },
                    style = Button3DStyle.Surface,
                    height = 42.dp,
                    modifier = Modifier.width(112.dp)
                ) {
                    Text(stringResource(R.string.sound_change_action), color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Notification sound selector
            val notifToneName = remember(savedNotifToneUri) {
                getRingtoneTitle(savedNotifToneUri, RingtoneManager.TYPE_NOTIFICATION)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.NotificationsActive, null, tint = WarningAmber, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(stringResource(R.string.sound_notif_sound_title), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(notifToneName, color = WarningAmber, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Elevated3DButton(
                    onClick = { onPickNotificationTone() },
                    style = Button3DStyle.Surface,
                    height = 42.dp,
                    modifier = Modifier.width(112.dp)
                ) {
                    Text(stringResource(R.string.sound_change_action), color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Vibration toggle for calls and notifications
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Vibration, null, tint = TextPrimary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(stringResource(R.string.sound_vibrate_calls_title), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.sound_vibrate_calls_desc), color = TextSecondary, fontSize = 13.sp)
                    }
                }
                Switch(
                    checked = vibrateOnNotifications,
                    onCheckedChange = { checked ->
                        scope.launch {
                            viewModel.setVibrateOnNotifications(checked)
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = PrimaryBlue,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = AppSurfaceVariant
                    )
                )
            }

            // Text-to-speech SMS reading toggle (T-302: hidden while TTS is off in this build)
            if (ttsEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = TextPrimary, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(stringResource(R.string.sound_read_sms_title), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.sound_read_sms_desc), color = TextSecondary, fontSize = 13.sp)
                        }
                    }
                    Switch(
                        checked = ttsAutoRead,
                        onCheckedChange = { checked ->
                            scope.launch {
                                viewModel.setTtsAutoReadEnabled(checked)
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = PrimaryBlue,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = AppSurfaceVariant
                        )
                    )
                }
            }

            // Button click sounds toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.TouchApp, null, tint = TextPrimary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(stringResource(R.string.sound_button_clicks_title), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.sound_button_clicks_desc), color = TextSecondary, fontSize = 13.sp)
                    }
                }
                Switch(
                    checked = buttonClickSounds,
                    onCheckedChange = { checked ->
                        scope.launch {
                            viewModel.setButtonClickSoundEnabled(checked)
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = PrimaryBlue,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = AppSurfaceVariant
                    )
                )
            }
        }
    }
}
