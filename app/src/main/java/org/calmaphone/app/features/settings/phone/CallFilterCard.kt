package org.calmaphone.app.features.settings.phone

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.admin.KioskGate
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.system.SystemSettingsNavigator
import org.calmaphone.app.core.telephony.CallFilterMode
import org.calmaphone.app.core.telephony.CallFilterOperationalState
import org.calmaphone.app.core.telephony.CallScreeningHelper
import org.calmaphone.app.core.telephony.CalmaInCallService
import org.calmaphone.app.core.telephony.InactiveReason
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import org.calmaphone.app.features.settings.viewmodel.AdminPhoneViewModel
import kotlinx.coroutines.launch

/**
 * Which incoming calls are allowed through: all, contacts only, or favourites only.
 */
@Composable
fun CallFilterCard(viewModel: AdminPhoneViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // -------------------------------------------------------------
    // CARD 4: Incoming Call Filter (All, Contacts, Favorites)
    // -------------------------------------------------------------
    val currentCallFilterMode by viewModel.callFilterMode.collectAsState()
    val operationalState by viewModel.callFilterOperationalState.collectAsState()

    var roleRequestAutoDenied by remember { mutableStateOf(false) }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshCallFilterOperationalState()
        val held = CallScreeningHelper.isCallScreeningRoleHeld(context)
        if (!held) {
            roleRequestAutoDenied = true
            SystemSettingsNavigator.openDefaultAppsSettings(context)
            android.widget.Toast.makeText(
                context,
                context.getString(R.string.select_call_screening_instructions),
                android.widget.Toast.LENGTH_LONG
            ).show()
        } else {
            roleRequestAutoDenied = false
        }
    }

    val requestScreeningRole: () -> Unit = {
        (context as? android.app.Activity)?.let {
            KioskGate.releaseForSystemScreen(it)
        }
        if (roleRequestAutoDenied) {
            SystemSettingsNavigator.openDefaultAppsSettings(context)
            android.widget.Toast.makeText(
                context,
                context.getString(R.string.select_call_screening_instructions),
                android.widget.Toast.LENGTH_LONG
            ).show()
        } else {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val intent = CallScreeningHelper.createRequestRoleIntent(context)
                if (intent != null) {
                    try {
                        roleLauncher.launch(intent)
                    } catch (e: Exception) {
                        android.util.Log.e("CallFilterCard", "Failed to launch screening role intent", e)
                        roleRequestAutoDenied = true
                        SystemSettingsNavigator.openDefaultAppsSettings(context)
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.select_call_screening_instructions),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                } else {
                    roleRequestAutoDenied = true
                    SystemSettingsNavigator.openDefaultAppsSettings(context)
                    android.widget.Toast.makeText(
                        context,
                        context.getString(R.string.select_call_screening_instructions),
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            } else {
                CalmaInCallService.requestDefaultDialer(context)
            }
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
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.FilterAlt,
                    contentDescription = null,
                    tint = PrimaryBlueLight,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = stringResource(R.string.call_filter_title),
                        color = TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = stringResource(R.string.call_filter_desc),
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            // Real Operational State Banner
            when (val state = operationalState) {
                is CallFilterOperationalState.ActiveDialer -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SuccessGreen.copy(alpha = 0.12f))
                            .border(1.dp, SuccessGreen, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = SuccessGreen,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.call_filter_status_active_dialer_title),
                                    color = SuccessGreen,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(R.string.call_filter_status_active_dialer_desc),
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }

                is CallFilterOperationalState.ActiveScreening -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SuccessGreen.copy(alpha = 0.12f))
                            .border(1.dp, SuccessGreen, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = SuccessGreen,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.call_filter_status_active_screening_title),
                                    color = SuccessGreen,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(R.string.call_filter_status_active_screening_desc),
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                                if (state.displacedApps.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.call_filter_displaced_apps_note,
                                            state.displacedApps.joinToString(", ")
                                        ),
                                        color = WarningAmber,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }

                is CallFilterOperationalState.Inactive -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(WarningAmber.copy(alpha = 0.12f))
                            .border(1.5.dp, WarningAmber, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = WarningAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.call_filter_status_inactive_title),
                                    color = WarningAmber,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = if (state.reason == InactiveReason.NEEDS_CALL_SCREENING_ROLE) {
                                    stringResource(R.string.call_filter_inactive_needs_screening_role)
                                } else {
                                    stringResource(R.string.call_filter_inactive_needs_dialer_role)
                                },
                                color = TextPrimary,
                                fontSize = 12.sp
                            )
                            Elevated3DButton(
                                onClick = requestScreeningRole,
                                style = Button3DStyle.Primary,
                                // T-303: a minimum height, not a fixed one, so a wrapped label grows the button.
                                height = 42.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (state.canRequestRole) {
                                        stringResource(R.string.call_filter_action_enable_screening)
                                    } else {
                                        stringResource(R.string.call_filter_action_set_default_dialer)
                                    },
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                is CallFilterOperationalState.Disabled -> {
                    // Filter is OFF: all calls allowed
                }
            }

            val filterOptions = listOf(
                Triple(CallFilterMode.ALL, stringResource(R.string.call_filter_all), stringResource(R.string.call_filter_all_desc)),
                Triple(CallFilterMode.CONTACTS_ONLY, stringResource(R.string.call_filter_contacts), stringResource(R.string.call_filter_contacts_desc)),
                Triple(CallFilterMode.FAVORITES_ONLY, stringResource(R.string.call_filter_favorites), stringResource(R.string.call_filter_favorites_desc))
            )

            filterOptions.forEach { (mode, title, desc) ->
                val isSelected = currentCallFilterMode == mode
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) Color(0x224A90E2) else AppSurfaceVariant)
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) SuccessGreen else Color(0x22FFFFFF),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable {
                            scope.launch {
                                viewModel.setCallFilterMode(mode)
                                if (mode != CallFilterMode.ALL) {
                                    val isDialer = CalmaInCallService.isDefaultDialer(context)
                                    val isScreening = CallScreeningHelper.isCallScreeningRoleHeld(context)
                                    if (!isDialer && !isScreening) {
                                        requestScreeningRole()
                                    }
                                }
                            }
                        }
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                color = if (isSelected) SuccessGreen else TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = desc,
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        RadioButton(
                            selected = isSelected,
                            onClick = {
                                scope.launch {
                                    viewModel.setCallFilterMode(mode)
                                    if (mode != CallFilterMode.ALL) {
                                        val isDialer = CalmaInCallService.isDefaultDialer(context)
                                        val isScreening = CallScreeningHelper.isCallScreeningRoleHeld(context)
                                        if (!isDialer && !isScreening) {
                                            requestScreeningRole()
                                        }
                                    }
                                }
                            },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = SuccessGreen,
                                unselectedColor = TextSecondary
                            )
                        )
                    }
                }
            }
        }
    }
}
