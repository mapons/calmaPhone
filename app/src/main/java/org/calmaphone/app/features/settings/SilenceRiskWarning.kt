package org.calmaphone.app.features.settings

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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import org.calmaphone.app.core.policy.AudioRecovery
import org.calmaphone.app.core.policy.SilenceWarning
import org.calmaphone.app.core.policy.SoundState
import org.calmaphone.app.core.theme.DangerRedLight
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber

/**
 * Warning card alerting caregivers if the phone is permanently muted or risks becoming unrecoverable.
 */
@Composable
fun SilenceRiskWarningCard(
    soundState: SoundState,
    dndGranted: Boolean,
    isDeviceOwner: Boolean,
    onOpenDndSettings: () -> Unit
) {
    val warning = AudioRecovery.warningForCaregiver(soundState, dndGranted, isDeviceOwner) ?: return

    val isUrgent = warning == SilenceWarning.MUTED_NO_RECOVERY
    val color = if (isUrgent) DangerRedLight else WarningAmber
    val title = if (isUrgent) {
        if (dndGranted) {
            stringResource(R.string.silence_risk_system_dnd)
        } else {
            stringResource(R.string.silence_risk_urgent)
        }
    } else {
        stringResource(R.string.silence_risk_preventive)
    }
    val buttonText = if (isUrgent && dndGranted) {
        stringResource(R.string.action_open_dnd_settings)
    } else {
        stringResource(R.string.permission_dnd)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF3E2723))
            .border(2.dp, color, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.AutoMirrored.Filled.VolumeOff,
                    null,
                    tint = color,
                    modifier = Modifier.size(30.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Elevated3DButton(
                onClick = onOpenDndSettings,
                style = if (isUrgent) Button3DStyle.Danger else Button3DStyle.Primary,
                height = 50.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    buttonText.uppercase(),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}
