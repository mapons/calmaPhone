package org.calmaphone.app.features.settings.main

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
import androidx.compose.material.icons.filled.Warning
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
import org.calmaphone.app.core.licensing.TrialExpiryLevel
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.DangerRedLight
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber

/**
 * MZ-03: Trial expiry notice in the caregiver Admin health section.
 */
@Composable
fun TrialExpiryWarningCard(
    expiryLevel: TrialExpiryLevel,
    remainingDays: Int,
    onNavigateToPremium: () -> Unit
) {
    if (expiryLevel == TrialExpiryLevel.NONE) return

    val isUrgent = expiryLevel == TrialExpiryLevel.ONE_DAY ||
        expiryLevel == TrialExpiryLevel.EXPIRED
    val borderTint = if (isUrgent) DangerRed else WarningAmber
    val bgTint = if (isUrgent) Color(0xFF3E1F1F) else Color(0xFF3E2723)
    val iconTint = if (isUrgent) DangerRedLight else WarningAmber

    val descText = when (expiryLevel) {
        TrialExpiryLevel.ONE_DAY -> stringResource(R.string.trial_warning_desc_1)
        TrialExpiryLevel.SEVEN_DAYS -> stringResource(R.string.trial_warning_desc_7, remainingDays)
        TrialExpiryLevel.THIRTY_DAYS -> stringResource(R.string.trial_warning_desc_30, remainingDays)
        TrialExpiryLevel.EXPIRED -> stringResource(R.string.trial_warning_desc_expired)
        TrialExpiryLevel.NONE -> ""
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bgTint)
            .border(2.dp, borderTint, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, tint = iconTint, modifier = Modifier.size(30.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = stringResource(R.string.trial_warning_title),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = descText,
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
            Elevated3DButton(
                onClick = onNavigateToPremium,
                style = if (isUrgent) Button3DStyle.Danger else Button3DStyle.Primary,
                height = 50.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.admin_submenu_premium),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}
