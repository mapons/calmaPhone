package org.calmaphone.app.features.settings.security

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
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
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.admin.KioskGate
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.policy.PinningPolicy
import org.calmaphone.app.core.policy.features.model.FeatureToggleResult
import org.calmaphone.app.core.telephony.SimSecurityHelper
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.features.settings.viewmodel.AdminSecurityViewModel
import kotlinx.coroutines.launch

/**
 * Screen pinning, conflict warnings, system access buttons, and SIM PIN advice.
 *
 * T-313: the external-apps switch lives only in Apps ("Apps del Usuario"); this card still READS
 * it to name it as a pinning conflict.
 */
@Composable
fun KioskContainmentCard(
    isDeviceOwner: Boolean,
    viewModel: AdminSecurityViewModel,
    onNavigateToAppDrawer: () -> Unit,
    onRequestActivationFlow: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val container = LocalAppContainer.current

    val isPinningEnabled by viewModel.isPinningEnabled.collectAsState()
    val isExternalAppsEnabled by viewModel.isExternalAppsEnabled.collectAsState()
    val isCalmaWaEnabled by viewModel.isCalmaWaEnabled.collectAsState()
    val isCalmaMapEnabled by viewModel.isCalmaMapEnabled.collectAsState()
    val isUserIdentityEnabled by viewModel.isUserIdentityEnabled.collectAsState()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!isDeviceOwner) {
            // K-01: pinning is unavailable while ANY feature that opens another app is on, not
            // just the app drawer. The card names them so the caregiver knows what to turn off,
            // instead of being told "not available" with no way forward.
            val pinningConflicts = PinningPolicy.conflicts(
                externalAppsEnabled = isExternalAppsEnabled,
                calmaWaEnabled = isCalmaWaEnabled,
                calmaMapEnabled = isCalmaMapEnabled,
                userIdentityEnabled = isUserIdentityEnabled
            )
            val conflictNames = pinningConflicts.map { conflict ->
                stringResource(
                    when (conflict) {
                        PinningPolicy.Conflict.EXTERNAL_APPS -> R.string.pinning_conflict_external_apps
                        PinningPolicy.Conflict.CALMA_WA -> R.string.pinning_conflict_calma_wa
                        PinningPolicy.Conflict.CALMA_MAP -> R.string.pinning_conflict_calma_map
                        PinningPolicy.Conflict.USER_IDENTITY -> R.string.pinning_conflict_user_identity
                    }
                )
            }
            val pinningBlocked = pinningConflicts.isNotEmpty()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppSurface)
                    .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = when {
                                pinningBlocked -> TextSecondary.copy(alpha = 0.5f)
                                isPinningEnabled -> SuccessGreen
                                else -> TextSecondary
                            },
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.security_screen_pinning_title),
                                color = if (pinningBlocked) TextSecondary else TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (pinningBlocked) {
                                    stringResource(
                                        R.string.security_screen_pinning_blocked_by,
                                        conflictNames.joinToString(", ")
                                    )
                                } else {
                                    stringResource(R.string.security_screen_pinning_desc)
                                },
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Switch(
                        checked = isPinningEnabled,
                        enabled = !pinningBlocked,
                        onCheckedChange = { activate ->
                            scope.launch {
                                if (activate) {
                                    val res = container.featureStateManager.requestToggleFeature("feature_pinned_mode", true)
                                    if (res !is FeatureToggleResult.Success) {
                                        onRequestActivationFlow("feature_pinned_mode")
                                    } else {
                                        (context as? Activity)?.let { activity ->
                                            container.lockTaskController.start(activity)
                                        }
                                    }
                                } else {
                                    container.featureStateManager.requestToggleFeature("feature_pinned_mode", false)
                                    (context as? Activity)?.let { activity ->
                                        container.lockTaskController.stop(activity)
                                    }
                                }
                            }
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SuccessGreen)
                    )
                }
            }
        }

        // Open Installed Apps and Android Settings: stacked full width so the labels never wrap.
        Elevated3DButton(
            onClick = onNavigateToAppDrawer,
            style = Button3DStyle.Surface,
            height = 54.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Apps, null, tint = PrimaryBlueLight, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.security_all_apps_button), color = TextPrimary, fontSize = TextSize.MINIMUM_CAREGIVER, fontWeight = FontWeight.Bold)
        }

        Elevated3DButton(
            onClick = {
                // Same hand-off as the Android-lock button: release the lock task first, or the
                // system screen cannot be shown over the kiosk.
                (context as? Activity)?.let { KioskGate.releaseForSystemScreen(it) }
                try {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK })
                } catch (e: Exception) {
                    android.util.Log.w("KioskContainmentCard", "Failed to open settings", e)
                    Toast.makeText(context, context.getString(R.string.security_open_settings_failed), Toast.LENGTH_SHORT).show()
                }
            },
            style = Button3DStyle.Surface,
            height = 54.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Settings, null, tint = PrimaryBlueLight, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.security_android_settings_button), color = TextPrimary, fontSize = TextSize.MINIMUM_CAREGIVER, fontWeight = FontWeight.Bold)
        }

        // 4. SIM PIN Advice
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(AppSurface)
                .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.sim_disable_pin_title), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.sim_disable_pin_desc), color = TextSecondary, fontSize = 13.sp)
                Elevated3DButton(
                    onClick = {
                        if (!SimSecurityHelper.openSimLockSettings(context)) {
                            Toast.makeText(context, context.getString(R.string.security_open_settings_failed), Toast.LENGTH_SHORT).show()
                        }
                    },
                    style = Button3DStyle.Surface,
                    height = 48.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.sim_disable_pin_action), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Black)
                }
            }
        }
    }
}
