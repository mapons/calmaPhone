package org.calmaphone.app.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.HideSystemBarsInDialog
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.DangerRedLight
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import org.calmaphone.app.core.update.AppUpdateManager
import org.calmaphone.app.core.update.OtaUpdateScheduler
import org.calmaphone.app.core.update.UpdateInfo
import kotlinx.coroutines.launch

@Composable
fun AdminUpdatesSubmenu(
    isDeviceOwner: Boolean,
    isQrProvisioned: Boolean,
    appUpdateManager: AppUpdateManager
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isChecking by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<UpdateInfo?>(null) }
    var updateChecked by remember { mutableStateOf(false) }
    var checkError by remember { mutableStateOf<String?>(null) }

    var isDownloading by remember { mutableStateOf(false) }
    var isInstalling by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadError by remember { mutableStateOf<String?>(null) }

    val currentVersionName = remember { appUpdateManager.getCurrentVersionName() }
    val currentVersionCode = remember { appUpdateManager.getCurrentVersionCode() }

    var showUrlDialog by remember { mutableStateOf(false) }
    var configuredUrl by remember { mutableStateOf(appUpdateManager.getOtaManifestUrl()) }

    val settingsStore = remember { SettingsStore(context, dataStore = context.dataStore) }
    val autoCheckEnabled by settingsStore.flow(SettingsCatalog.AUTO_CHECK_UPDATES).collectAsState(initial = true)
    val requireUnmetered by settingsStore.flow(SettingsCatalog.OTA_REQUIRE_UNMETERED).collectAsState(initial = true)
    val requireCharging by settingsStore.flow(SettingsCatalog.OTA_REQUIRE_CHARGING).collectAsState(initial = true)

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .scrollIndicatorColumn(scrollState)
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(AppSurface)
                .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = null,
                        tint = PrimaryBlueLight,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.admin_submenu_updates),
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.updates_installed_version, currentVersionName, currentVersionCode),
                            color = PrimaryBlueLight,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (isDeviceOwner) stringResource(R.string.updates_mode_do) else stringResource(R.string.updates_mode_standard),
                            color = if (isDeviceOwner) SuccessGreen else WarningAmber,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (isDeviceOwner) {
                            Text(
                                text = if (isQrProvisioned) {
                                    stringResource(R.string.updates_origin_qr)
                                } else {
                                    stringResource(R.string.updates_origin_adb)
                                },
                                color = if (isQrProvisioned) SuccessGreen else WarningAmber,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.admin_menu_updates_desc),
                    color = TextSecondary,
                    fontSize = 13.sp
                )

                if (!isDeviceOwner) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF3E2723))
                            .border(1.5.dp, WarningAmber, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.updates_do_required),
                            color = WarningAmber,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else {
                    Elevated3DButton(
                        onClick = {
                            scope.launch {
                                isChecking = true
                                checkError = null
                                downloadError = null
                                updateResult = null
                                updateChecked = false
                                val res = appUpdateManager.checkUpdate(force = true)
                                if (res.isSuccess) {
                                    updateResult = res.getOrNull()
                                    updateChecked = true
                                } else {
                                    checkError = res.exceptionOrNull()?.message ?: context.getString(R.string.updates_error)
                                    updateChecked = true
                                }
                                isChecking = false
                            }
                        },
                        style = Button3DStyle.Primary,
                        height = 50.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CloudDownload, null, tint = Color.White, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(if (isChecking) R.string.updates_server_checking else R.string.updates_check_now),
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }

                if (checkError != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF3E1A1A))
                            .border(1.5.dp, DangerRedLight, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = checkError ?: "",
                            color = DangerRedLight,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (updateChecked && checkError == null) {
                    val info = updateResult
                    if (info != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF0F351E))
                                .border(1.5.dp, SuccessGreen, RoundedCornerShape(14.dp))
                                .padding(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.CheckCircle, null, tint = SuccessGreen, modifier = Modifier.size(24.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.updates_new_version_banner, info.versionName, info.versionCode),
                                        color = SuccessGreen,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 15.sp
                                    )
                                }

                                if (info.releaseNotes.isNotBlank()) {
                                    Text(
                                        text = stringResource(R.string.updates_whats_new, info.releaseNotes),
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }

                                if (isDownloading || isInstalling) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = if (isInstalling) stringResource(R.string.settings_updates_installing_silent) else stringResource(R.string.settings_updates_downloading_apk),
                                                color = if (isInstalling) WarningAmber else SuccessGreen,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "${(downloadProgress * 100).toInt()}%",
                                                color = SuccessGreen,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                        }

                                        LinearProgressIndicator(
                                            progress = { downloadProgress },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(10.dp)
                                                .clip(RoundedCornerShape(5.dp)),
                                            color = SuccessGreen,
                                            trackColor = AppSurfaceVariant
                                        )
                                    }
                                } else {
                                    if (downloadError != null) {
                                        Text(
                                            text = "${stringResource(R.string.updates_error)}: $downloadError",
                                            color = DangerRedLight,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }

                                    Elevated3DButton(
                                        onClick = {
                                            scope.launch {
                                                isDownloading = true
                                                isInstalling = false
                                                downloadError = null
                                                downloadProgress = 0f
                                                try {
                                                    val res = appUpdateManager.downloadAndInstallApk(info) { progress ->
                                                        downloadProgress = progress
                                                        if (progress >= 1f) {
                                                            isInstalling = true
                                                        }
                                                    }
                                                    if (res.isFailure) {
                                                        downloadError = res.exceptionOrNull()?.message
                                                            ?: context.getString(R.string.updates_error)
                                                    }
                                                } catch (e: Exception) {
                                                    downloadError = e.message ?: context.getString(R.string.updates_error)
                                                } finally {
                                                    // U-20: clear unconditionally. The flags were only cleared on the
                                                    // failure branch, so a "successful" commit -- which used to be
                                                    // reported the moment the session was accepted, not when the
                                                    // install finished -- left the caregiver on a progress bar that
                                                    // never resolved, with no way to tell an installed update from a
                                                    // rejected one. A real success now kills this process anyway.
                                                    isDownloading = false
                                                    isInstalling = false
                                                }
                                            }
                                        },
                                        style = Button3DStyle.Success,
                                        height = 48.dp,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = stringResource(if (downloadError != null) R.string.updates_retry_button else R.string.updates_download_now),
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Black
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(AppSurfaceVariant)
                                .padding(12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.updates_system_up_to_date, currentVersionName),
                                color = SuccessGreen,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        if (isDeviceOwner) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppSurface)
                    .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                    .padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.updates_server_url_title),
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.updates_server_url_desc),
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    Text(
                        text = configuredUrl,
                        color = PrimaryBlueLight,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Elevated3DButton(
                        onClick = { showUrlDialog = true },
                        style = Button3DStyle.Surface,
                        height = 44.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.updates_server_url_configure),
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }
        }

        // T-163 / OTA-07: Background Updates configuration card
        if (isDeviceOwner) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppSurface)
                    .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                    .padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.updates_auto_check_title),
                                color = TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.updates_auto_check_desc),
                                color = TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                        Switch(
                            checked = autoCheckEnabled,
                            onCheckedChange = { enabled ->
                                scope.launch {
                                    settingsStore.set(SettingsCatalog.AUTO_CHECK_UPDATES, enabled)
                                    if (enabled) {
                                        OtaUpdateScheduler.schedulePeriodic(context, forceReschedule = true)
                                    } else {
                                        OtaUpdateScheduler.cancel(context)
                                    }
                                }
                            }
                        )
                    }

                    if (autoCheckEnabled) {
                        HorizontalDivider(color = Color(0x22FFFFFF), thickness = 1.dp)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.updates_require_unmetered_title),
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = stringResource(R.string.updates_require_unmetered_desc),
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            Switch(
                                checked = requireUnmetered,
                                onCheckedChange = { unmetered ->
                                    scope.launch {
                                        settingsStore.set(SettingsCatalog.OTA_REQUIRE_UNMETERED, unmetered)
                                        OtaUpdateScheduler.schedulePeriodic(context, forceReschedule = true)
                                    }
                                }
                            )
                        }

                        HorizontalDivider(color = Color(0x22FFFFFF), thickness = 1.dp)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.updates_require_charging_title),
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = stringResource(R.string.updates_require_charging_desc),
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            Switch(
                                checked = requireCharging,
                                onCheckedChange = { charging ->
                                    scope.launch {
                                        settingsStore.set(SettingsCatalog.OTA_REQUIRE_CHARGING, charging)
                                        OtaUpdateScheduler.schedulePeriodic(context, forceReschedule = true)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showUrlDialog) {
        var urlInput by remember { mutableStateOf(configuredUrl) }
        var urlError by remember { mutableStateOf<String?>(null) }
        val httpsErrorMsg = stringResource(R.string.updates_server_url_error_https)

        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            containerColor = AppSurface,
            title = {
                Text(
                    text = stringResource(R.string.updates_server_url_dialog_title),
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                HideSystemBarsInDialog()
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.updates_server_url_dialog_desc),
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = {
                            urlInput = it
                            urlError = null
                        },
                        label = { Text("URL", color = TextSecondary) },
                        singleLine = false,
                        maxLines = 3,
                        isError = urlError != null,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedBorderColor = PrimaryBlueLight,
                            unfocusedBorderColor = Color(0x66FFFFFF),
                            focusedLabelColor = PrimaryBlueLight,
                            errorBorderColor = DangerRedLight
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (urlError != null) {
                        Text(
                            text = urlError ?: "",
                            color = DangerRedLight,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Elevated3DButton(
                        onClick = {
                            urlInput = ""
                            urlError = null
                        },
                        style = Button3DStyle.Surface,
                        height = 38.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.updates_server_url_reset_default),
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            },
            confirmButton = {
                Elevated3DButton(
                    onClick = {
                        val trimmed = urlInput.trim()
                        if (trimmed.isNotBlank() && !trimmed.startsWith("https://", ignoreCase = true)) {
                            urlError = httpsErrorMsg
                            return@Elevated3DButton
                        }
                        scope.launch {
                            appUpdateManager.setOtaManifestUrl(trimmed)
                            configuredUrl = appUpdateManager.getOtaManifestUrl()
                            showUrlDialog = false
                        }
                    },
                    style = Button3DStyle.Primary,
                    height = 44.dp
                ) {
                    Text(
                        text = stringResource(R.string.action_save),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            },
            dismissButton = {
                Elevated3DButton(
                    onClick = { showUrlDialog = false },
                    style = Button3DStyle.Surface,
                    height = 44.dp
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        )
    }
}
