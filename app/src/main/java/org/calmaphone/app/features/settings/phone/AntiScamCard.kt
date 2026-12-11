package org.calmaphone.app.features.settings.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.data.AppDrawerItem
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.policy.Distribution
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import org.calmaphone.app.features.settings.components.AdminSwitchRow
import org.calmaphone.app.features.settings.viewmodel.AdminPhoneViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Caregiver configuration card for CalmaPhone's 3-layer Anti-Scam Shield:
 * 1. Unknown-caller warning banner + optional family secret word.
 * 2. Anti-vishing app guard blocking financial & caregiver-selected apps during calls.
 * 3. Anti-smishing SMS link filter (shown on `deviceOwner` builds where SMS is shipped).
 */
@Composable
fun AntiScamCard(viewModel: AdminPhoneViewModel) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()

    val antiScamWarningEnabled by viewModel.antiScamWarningEnabled.collectAsState()
    val savedSecretWord by viewModel.secretFamilyWord.collectAsState()
    val guardedPackages by viewModel.sensitiveAppsCallGuard.collectAsState()
    val smsAntiSmishingEnabled by viewModel.smsAntiSmishingEnabled.collectAsState()

    var secretWordDraft by remember(savedSecretWord) { mutableStateOf(savedSecretWord) }
    var showGuardedAppsDialog by remember { mutableStateOf(false) }

    val switchColors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SuccessGreen)

    PhoneCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = WarningAmber,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = stringResource(R.string.anti_scam_card_title),
                        color = TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = stringResource(R.string.anti_scam_card_desc),
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            AdminSwitchRow(
                title = stringResource(R.string.anti_scam_warning_toggle_title),
                description = stringResource(R.string.anti_scam_warning_toggle_desc),
                checked = antiScamWarningEnabled,
                onCheckedChange = { scope.launch { viewModel.setAntiScamWarningEnabled(it) } },
                icon = Icons.Default.Warning,
                colors = switchColors
            )

            // Optional family secret word shown on unknown-caller call screen
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AppSurfaceVariant)
                    .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.anti_scam_secret_word_title),
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.anti_scam_secret_word_desc),
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                OutlinedTextField(
                    value = secretWordDraft,
                    onValueChange = { secretWordDraft = it.take(40) },
                    placeholder = { Text(stringResource(R.string.anti_scam_secret_word_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Elevated3DButton(
                    onClick = { scope.launch { viewModel.setSecretFamilyWord(secretWordDraft) } },
                    style = Button3DStyle.Primary,
                    height = 46.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.anti_scam_secret_word_save),
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Extra apps blocked during active calls
            Elevated3DButton(
                onClick = { showGuardedAppsDialog = true },
                style = Button3DStyle.Surface,
                height = 50.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = PrimaryBlueLight,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.anti_scam_guarded_apps_button, guardedPackages.size),
                    fontWeight = FontWeight.Bold
                )
            }

            // Anti-smishing SMS filter (Device Owner flavor only)
            if (Distribution.SMS_FEATURE_SUPPORTED) {
                AdminSwitchRow(
                    title = stringResource(R.string.anti_scam_sms_toggle_title),
                    description = stringResource(R.string.anti_scam_sms_toggle_desc),
                    checked = smsAntiSmishingEnabled,
                    onCheckedChange = { scope.launch { viewModel.setSmsAntiSmishingEnabled(it) } },
                    icon = Icons.Default.Sms,
                    colors = switchColors
                )
            }
        }
    }

    if (showGuardedAppsDialog) {
        var installedApps by remember { mutableStateOf<List<AppDrawerItem>>(emptyList()) }
        var selection by remember(guardedPackages) { mutableStateOf(guardedPackages) }

        LaunchedEffect(Unit) {
            installedApps = withContext(Dispatchers.IO) {
                container.installedAppsRepository.getInstalledApps()
                    .distinctBy { it.packageName }
                    .sortedBy { it.label.lowercase() }
            }
        }

        AlertDialog(
            onDismissRequest = { showGuardedAppsDialog = false },
            containerColor = AppSurface,
            title = {
                Text(
                    text = stringResource(R.string.anti_scam_guarded_apps_dialog_title),
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.anti_scam_guarded_apps_dialog_desc),
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(installedApps, key = { it.packageName }) { appItem ->
                            val checked = appItem.packageName in selection
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selection = if (checked) {
                                            selection - appItem.packageName
                                        } else {
                                            selection + appItem.packageName
                                        }
                                    }
                                    .padding(vertical = 4.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selection = if (isChecked) {
                                            selection + appItem.packageName
                                        } else {
                                            selection - appItem.packageName
                                        }
                                    }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Text(
                                        text = appItem.label,
                                        color = TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = appItem.packageName,
                                        color = TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch { viewModel.setSensitiveAppsCallGuard(selection) }
                        showGuardedAppsDialog = false
                    }
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showGuardedAppsDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
