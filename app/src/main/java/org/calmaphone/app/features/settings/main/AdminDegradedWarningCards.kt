package org.calmaphone.app.features.settings.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import org.calmaphone.app.core.policy.features.health.CalmaWaDegradeReason
import org.calmaphone.app.core.theme.WarningAmber

/**
 * Calma WA runs in its degraded form (plain WhatsApp shortcut): say why and how to repair it.
 */
@Composable
fun CalmaWaDegradedWarningCard(
    reason: String?,
    onOpenWhatsApp: () -> Unit,
    onFixListener: () -> Unit
) {
    val description = when (reason) {
        CalmaWaDegradeReason.WHATSAPP_NOT_INSTALLED.name ->
            stringResource(R.string.calma_wa_degraded_not_installed)
        CalmaWaDegradeReason.MIMES_NOT_EXPOSED.name ->
            stringResource(R.string.calma_wa_degraded_mimes_missing)
        CalmaWaDegradeReason.NOTIFICATION_LISTENER_DISCONNECTED.name ->
            stringResource(R.string.calma_wa_degraded_listener_disconnected)
        else ->
            stringResource(R.string.calma_wa_degraded_mimes_missing)
    }

    val isListenerIssue = reason == CalmaWaDegradeReason.NOTIFICATION_LISTENER_DISCONNECTED.name

    val actionLabel = if (isListenerIssue) {
        stringResource(R.string.calma_wa_degraded_action_fix_listener)
    } else {
        stringResource(R.string.calma_wa_degraded_action_install)
    }

    val onAction = if (isListenerIssue) onFixListener else onOpenWhatsApp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF382A0F))
            .border(2.dp, WarningAmber, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, tint = WarningAmber, modifier = Modifier.size(30.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.calma_wa_degraded_title),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = description,
                        color = Color(0xFFD7CCC8),
                        fontSize = 13.sp,
                        lineHeight = 17.sp
                    )
                }
            }

            Elevated3DButton(
                onClick = onAction,
                style = Button3DStyle.Warning,
                height = 42.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(actionLabel, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
