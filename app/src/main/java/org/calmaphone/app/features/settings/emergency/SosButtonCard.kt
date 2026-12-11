package org.calmaphone.app.features.settings.emergency

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.calmaphone.app.R
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.theme.WarningAmber
import org.calmaphone.app.features.settings.components.AdminSwitchRow
import org.calmaphone.app.features.settings.viewmodel.AdminEmergencyViewModel
import kotlinx.coroutines.launch

/**
 * The caregiver's SOS switch, and the line that says whom SOS would call.
 *
 * With the switch on and at least one contact, the line reads "Calls <name>". With the switch on
 * and nobody to call it warns, because the Home button would not exist; the contact list below is
 * where the caregiver fixes that.
 */
@Composable
fun SosButtonCard(viewModel: AdminEmergencyViewModel) {
    val scope = rememberCoroutineScope()
    val enabled by viewModel.sosEnabled.collectAsState()
    val callee by viewModel.sosCallee.collectAsState()

    EmergencyCard(highlight = if (enabled && callee != null) SuccessGreen.copy(alpha = 0.5f) else null) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AdminSwitchRow(
                title = stringResource(R.string.emergency_sos_toggle_title),
                description = stringResource(R.string.emergency_sos_toggle_desc),
                checked = enabled,
                onCheckedChange = { scope.launch { viewModel.setSosEnabled(it) } },
                icon = Icons.Default.Call,
                iconTint = DangerRed,
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SuccessGreen)
            )
            if (enabled) {
                val target = callee
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (target == null) {
                        Icon(Icons.Default.Warning, null, tint = WarningAmber, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = if (target != null) {
                            stringResource(R.string.emergency_sos_calls, target.name)
                        } else {
                            stringResource(R.string.emergency_sos_needs_contact)
                        },
                        color = if (target != null) SuccessGreen else WarningAmber,
                        fontSize = TextSize.caregiverFloor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
