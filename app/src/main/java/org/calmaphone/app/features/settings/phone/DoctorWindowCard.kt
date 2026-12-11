package org.calmaphone.app.features.settings.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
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
import org.calmaphone.app.core.telephony.CallFilterMode
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import org.calmaphone.app.features.settings.viewmodel.AdminPhoneViewModel
import kotlinx.coroutines.launch

/**
 * Caregiver card for the temporary "Expecting a call (Doctor / Delivery)" 3-hour bypass window
 * over [org.calmaphone.app.core.telephony.CallFilterGate].
 */
@Composable
fun DoctorWindowCard(viewModel: AdminPhoneViewModel) {
    val scope = rememberCoroutineScope()
    val currentCallFilterMode by viewModel.callFilterMode.collectAsState()
    val callFilterBypassUntil by viewModel.callFilterBypassUntil.collectAsState()

    if (currentCallFilterMode == CallFilterMode.ALL) return

    val now = System.currentTimeMillis()
    val remainingMin = ((callFilterBypassUntil - now + 59_999L) / 60_000L).toInt()
    val isBypassActive = callFilterBypassUntil > now && remainingMin > 0

    PhoneCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (isBypassActive) WarningAmber.copy(alpha = 0.14f) else AppSurfaceVariant)
                .border(
                    width = 1.5.dp,
                    color = if (isBypassActive) WarningAmber else Color(0x22FFFFFF),
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = null,
                    tint = WarningAmber,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.call_filter_bypass_title),
                    color = if (isBypassActive) WarningAmber else TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = if (isBypassActive) {
                    stringResource(R.string.call_filter_bypass_active_status, remainingMin)
                } else {
                    stringResource(R.string.call_filter_bypass_desc)
                },
                color = TextSecondary,
                fontSize = 12.sp
            )
            if (isBypassActive) {
                Elevated3DButton(
                    onClick = { scope.launch { viewModel.setCallFilterBypassUntil(0L) } },
                    style = Button3DStyle.Surface,
                    height = 46.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.call_filter_bypass_cancel),
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Elevated3DButton(
                    onClick = {
                        scope.launch {
                            viewModel.setCallFilterBypassUntil(System.currentTimeMillis() + DOCTOR_WINDOW_MS)
                        }
                    },
                    style = Button3DStyle.Primary,
                    height = 46.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.call_filter_bypass_enable_3h),
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

private const val DOCTOR_WINDOW_MS = 3L * 60L * 60L * 1000L
