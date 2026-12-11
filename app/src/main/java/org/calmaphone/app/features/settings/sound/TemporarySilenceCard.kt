package org.calmaphone.app.features.settings.sound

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
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import org.calmaphone.app.features.settings.viewmodel.AdminSoundViewModel
import kotlinx.coroutines.launch

/**
 * The Home-screen temporary silence switch, and the way out of a silence in progress.
 */
@Composable
fun TemporarySilenceCard(
    viewModel: AdminSoundViewModel,
    onRequestActivationFlow: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val remainingMinutesNullable by viewModel.temporarySilenceRemainingMinutes.collectAsState(initial = 0)
    val remainingMinutes = remainingMinutesNullable ?: 0
    val isTempSilenceButtonEnabled by viewModel.isTemporarySilenceButtonEnabled.collectAsState(initial = false)

    // 2. Temporary Silence Button (requires perm_dnd_access)
    val dndGranted = viewModel.isDndAccessGranted()
    val isSilenceDegraded = isTempSilenceButtonEnabled && !dndGranted

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                when {
                    isSilenceDegraded -> Color(0xFF382A0F)
                    remainingMinutes > 0 -> Color(0xFF382A0F)
                    else -> AppSurface
                }
            )
            .border(
                1.5.dp,
                when {
                    isSilenceDegraded -> WarningAmber
                    remainingMinutes > 0 -> WarningAmber
                    isTempSilenceButtonEnabled -> SuccessGreen.copy(alpha = 0.6f)
                    else -> Color(0x33FFFFFF)
                },
                RoundedCornerShape(18.dp)
            )
            .padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = when {
                            isSilenceDegraded -> Icons.Default.Warning
                            remainingMinutes > 0 -> Icons.AutoMirrored.Filled.VolumeOff
                            else -> Icons.Default.Timer
                        },
                        contentDescription = null,
                        tint = when {
                            isSilenceDegraded -> WarningAmber
                            remainingMinutes > 0 -> WarningAmber
                            isTempSilenceButtonEnabled -> SuccessGreen
                            else -> PrimaryBlueLight
                        },
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.sound_temp_silence_card_title),
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = when {
                                isSilenceDegraded -> stringResource(R.string.settings_sound_temp_silence_degraded)
                                remainingMinutes > 0 -> stringResource(R.string.sound_temp_silence_active, remainingMinutes)
                                isTempSilenceButtonEnabled -> stringResource(R.string.settings_sound_temp_silence_on)
                                else -> stringResource(R.string.settings_sound_temp_silence_off)
                            },
                            color = if (isSilenceDegraded || remainingMinutes > 0) WarningAmber else TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (isSilenceDegraded) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
                Switch(
                    checked = isTempSilenceButtonEnabled,
                    onCheckedChange = { checked ->
                        if (checked && !dndGranted) {
                            onRequestActivationFlow("feature_sound_control")
                        } else {
                            scope.launch {
                                viewModel.setTemporarySilenceButtonEnabled(checked)
                            }
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = if (isSilenceDegraded) WarningAmber else SuccessGreen,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = AppSurfaceVariant
                    )
                )
            }

            if (remainingMinutes > 0) {
                Elevated3DButton(
                    onClick = { viewModel.cancelTemporarySilence() },
                    style = Button3DStyle.Success,
                    height = 48.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.sound_restore_now_action),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }
    }
}
