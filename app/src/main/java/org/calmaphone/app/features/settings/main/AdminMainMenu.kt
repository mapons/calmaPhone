package org.calmaphone.app.features.settings.main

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
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.policy.Distribution
import org.calmaphone.app.core.policy.SystemStateProbe
import org.calmaphone.app.core.settings.SettingsHealth
import org.calmaphone.app.core.system.SystemSettingsNavigator
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.DangerRedLight
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import org.calmaphone.app.features.settings.AdminSubmenu
import org.calmaphone.app.features.settings.SilenceRiskWarningCard
import org.calmaphone.app.features.settings.emergency.AdminEmergencyTexts
import org.calmaphone.app.features.settings.media.AdminCameraPhotosTexts
import org.calmaphone.app.features.settings.messaging.AdminMessagingTexts
import org.calmaphone.app.features.settings.phone.AdminPhoneTexts
import org.calmaphone.app.features.settings.rememberPermissionQuality
import org.calmaphone.app.features.settings.rememberSetupStatus
import org.calmaphone.app.features.settings.statusText
import org.calmaphone.app.core.licensing.TrialExpiryWarning
import org.calmaphone.app.core.licensing.model.EntitlementState

/**
 * Main admin menu and navigation hub (T-314): the health banner, then three sections organised by
 * caregiver task. Every setting lives in exactly one submenu. Sensors and Updates exist only in
 * Device Owner mode; the Premium card only when [premiumEnabled] (build switch, T-300).
 */
@Composable
fun AdminMainMenu(
    allPermissionsGranted: Boolean,
    isDeviceOwner: Boolean,
    onNavigateToSubmenu: (AdminSubmenu) -> Unit,
    onNavigateToPermissions: () -> Unit,
    premiumEnabled: Boolean = Distribution.PREMIUM_ENABLED
) {
    val scrollState = rememberScrollState()
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val volumeLockManager = container.volumeLockManager
    val screenLockHelper = container.screenLockHelper
    val kioskCoordinator = container.kioskCoordinator
    val homeRoleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        if (!SystemStateProbe.isDefaultHome(context)) {
            SystemSettingsNavigator.openChooseHomeApp(context)
        }
    }

    val setupSnapshot by rememberSetupStatus()
    val permissionQuality by rememberPermissionQuality()

    val soundState by volumeLockManager.soundState.collectAsState()
    LaunchedEffect(setupSnapshot) {
        volumeLockManager.refreshSoundState()
    }

    val hasLostHomeRole = !setupSnapshot.state.isDefaultHome
    val needsDeviceAdmin = setupSnapshot.status.isMissing(org.calmaphone.app.core.policy.Requirement.DEVICE_ADMIN)
    val silenceWarning = org.calmaphone.app.core.policy.AudioRecovery.warningForCaregiver(
        soundState,
        setupSnapshot.state.isDndGranted,
        isDeviceOwner
    )
    val hasSilenceRisk = silenceWarning != null
    val isPinningHealthWarning = remember(kioskCoordinator, isDeviceOwner) {
        kioskCoordinator.isPinningHealthWarning(context)
    }

    val settingsStore = container.settingsStore
    val settingsHealth by settingsStore.health.collectAsState(initial = SettingsHealth())

    val featureStatesMap by container.featureStateManager.featureStatesFlow.collectAsState()
    val calmaWaState = featureStatesMap["feature_calma_wa"]
    val isCalmaWaDegraded = calmaWaState?.isEnabled == true && calmaWaState.isDegraded

    val entitlementState by container.entitlementManager.state.collectAsState(initial = EntitlementState.Unknown)
    val trialExpiryLevel = remember(entitlementState) {
        TrialExpiryWarning.computeLevel(entitlementState)
    }
    val trialRemainingDays = (entitlementState as? EntitlementState.Trial)?.remainingDays ?: 0

    val isSetupIncompleteWarning = remember(context) {
        org.calmaphone.app.core.admin.ProvisioningStateHelper.isSetupIncompleteWarning(context)
    }

    val warnings = AdminHealthModel.evaluate(
        AdminHealthInputs(
            setupStatus = setupSnapshot.status,
            hasLostHomeRole = hasLostHomeRole,
            permissionQuality = permissionQuality,
            hasSilenceRisk = hasSilenceRisk,
            isPinningHealthWarning = isPinningHealthWarning,
            settingsHealth = settingsHealth,
            isCalmaWaDegraded = isCalmaWaDegraded,
            isSetupIncompleteWarning = isSetupIncompleteWarning,
            trialExpiryLevel = trialExpiryLevel,
            premiumEnabled = premiumEnabled
        )
    )
    val warningCount = warnings.size

    var isHealthExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .scrollIndicatorColumn(scrollState)
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Consolidated Health and Status Banner
        AdminHealthBanner(
            warningCount = warningCount,
            isExpanded = isHealthExpanded,
            onToggleExpand = { isHealthExpanded = !isHealthExpanded }
        )

        // Collapsible detail cards
        if (warningCount > 0 && isHealthExpanded) {
            HomeRoleWarningCard(
                hasLostHomeRole = hasLostHomeRole,
                onRequestHomeRole = {
                    SystemSettingsNavigator.prepareForSystemScreen(context)
                    try {
                        homeRoleLauncher.launch(SystemSettingsNavigator.getSetDefaultHomeAppIntent(context))
                    } catch (e: Exception) {
                        SystemSettingsNavigator.openChooseHomeApp(context)
                    }
                }
            )

            SettingsHealthWarningCards(
                health = settingsHealth,
                onAcknowledgeReset = { settingsStore.acknowledgeSettingsReset() },
                onAcknowledgeWriteFailure = { settingsStore.acknowledgeWriteFailure() }
            )

            DeviceAdminWarningCard(
                needsDeviceAdmin = needsDeviceAdmin,
                onRequestDeviceAdmin = { screenLockHelper.requestDeviceAdminPrompt(context) }
            )

            PermissionsAttentionCard(
                hasMissingPermissions = AdminHealthModel.hasMissingPermissions(setupSnapshot.status),
                quality = permissionQuality,
                onOpenPermissions = onNavigateToPermissions
            )

            SilenceRiskWarningCard(
                soundState = soundState,
                dndGranted = setupSnapshot.state.isDndGranted,
                isDeviceOwner = isDeviceOwner,
                onOpenDndSettings = {
                    (context as? android.app.Activity)?.let { org.calmaphone.app.core.admin.KioskGate.releaseForSystemScreen(it) }
                    volumeLockManager.openDndSettings(context)
                }
            )

            if (isPinningHealthWarning) {
                ScreenPinningWarningCard(
                    onReArmPinning = {
                        (context as? android.app.Activity)?.let { activity ->
                            kioskCoordinator.reArmScreenPinningIfNeeded(activity)
                        }
                    }
                )
            }

            if (isSetupIncompleteWarning) {
                SetupIncompleteWarningCard()
            }

            if (isCalmaWaDegraded) {
                CalmaWaDegradedWarningCard(
                    reason = calmaWaState.degradedReason,
                    onOpenWhatsApp = {
                        try {
                            org.calmaphone.app.features.calmawa.ui.CalmaWaViewModel.openWhatsAppChatsTab(context)
                        } catch (e: Exception) {
                            android.util.Log.w("AdminMainMenu", "Failed to open WhatsApp chats tab", e)
                        }
                    },
                    onFixListener = onNavigateToPermissions
                )
            }

            if (AdminHealthWarning.TRIAL in warnings) {
                TrialExpiryWarningCard(
                    expiryLevel = trialExpiryLevel,
                    remainingDays = trialRemainingDays,
                    onNavigateToPremium = { onNavigateToSubmenu(AdminSubmenu.PREMIUM) }
                )
            }
        }

        // =============================================================
        // SECTION 1: THE SENIOR'S PHONE (one card per caregiver task)
        // =============================================================
        AdminSectionHeader(title = stringResource(R.string.admin_section_senior_phone))

        AdminMenuCard(
            title = stringResource(AdminPhoneTexts.TITLE_RES),
            subtitle = stringResource(R.string.admin_menu_phone_desc),
            icon = Icons.Default.Call,
            iconTint = SuccessGreen,
            onClick = { onNavigateToSubmenu(AdminSubmenu.PHONE) }
        )

        AdminMenuCard(
            title = stringResource(AdminEmergencyTexts.TITLE_RES),
            subtitle = stringResource(R.string.admin_menu_emergency_desc),
            icon = Icons.Default.Emergency,
            iconTint = DangerRedLight,
            onClick = { onNavigateToSubmenu(AdminSubmenu.EMERGENCY) }
        )

        AdminMenuCard(
            title = stringResource(AdminMessagingTexts.TITLE_RES),
            subtitle = stringResource(R.string.admin_menu_messaging_desc),
            icon = Icons.AutoMirrored.Filled.Chat,
            iconTint = SuccessGreen,
            onClick = { onNavigateToSubmenu(AdminSubmenu.MESSAGING) }
        )

        AdminMenuCard(
            title = stringResource(AdminCameraPhotosTexts.TITLE_RES),
            subtitle = stringResource(R.string.admin_menu_camera_photos_desc),
            icon = Icons.Default.PhotoCamera,
            iconTint = PrimaryBlueLight,
            onClick = { onNavigateToSubmenu(AdminSubmenu.CAMERA_PHOTOS) }
        )

        AdminMenuCard(
            title = stringResource(R.string.admin_submenu_apps),
            subtitle = stringResource(R.string.admin_menu_apps_desc),
            icon = Icons.Default.Apps,
            iconTint = PrimaryBlueLight,
            onClick = { onNavigateToSubmenu(AdminSubmenu.APPS) }
        )

        // =============================================================
        // SECTION 2: HOW IT LOOKS AND SOUNDS
        // =============================================================
        AdminSectionHeader(title = stringResource(R.string.admin_section_look_and_sound))

        AdminMenuCard(
            title = stringResource(R.string.admin_submenu_sound),
            subtitle = stringResource(R.string.admin_menu_sound_desc),
            icon = Icons.AutoMirrored.Filled.VolumeUp,
            iconTint = PrimaryBlueLight,
            onClick = { onNavigateToSubmenu(AdminSubmenu.SOUND) }
        )

        AdminMenuCard(
            title = stringResource(R.string.admin_submenu_display),
            subtitle = stringResource(R.string.admin_menu_display_desc),
            icon = Icons.Default.DisplaySettings,
            iconTint = WarningAmber,
            onClick = { onNavigateToSubmenu(AdminSubmenu.DISPLAY) }
        )

        // =============================================================
        // SECTION 3: PROTECTION AND SYSTEM
        // =============================================================
        AdminSectionHeader(title = stringResource(R.string.admin_section_protection_system))

        // The notification filter has no card of its own: it is a child of this screen.
        AdminMenuCard(
            title = stringResource(R.string.admin_submenu_security),
            subtitle = stringResource(R.string.admin_menu_security_desc),
            icon = Icons.Default.Security,
            iconTint = DangerRedLight,
            onClick = { onNavigateToSubmenu(AdminSubmenu.SECURITY) }
        )

        AdminMenuCard(
            title = stringResource(R.string.admin_card_permissions),
            subtitle = if (allPermissionsGranted) stringResource(R.string.admin_card_permissions_ok) else stringResource(R.string.admin_card_permissions_missing),
            icon = Icons.Default.VerifiedUser,
            iconTint = if (allPermissionsGranted) SuccessGreen else WarningAmber,
            onClick = onNavigateToPermissions
        )

        if (isDeviceOwner) {
            AdminMenuCard(
                title = stringResource(R.string.admin_submenu_sensors),
                subtitle = stringResource(R.string.admin_menu_sensors_desc),
                icon = Icons.Default.Sensors,
                iconTint = PrimaryBlueLight,
                onClick = { onNavigateToSubmenu(AdminSubmenu.SENSORS) }
            )
        }

        if (isDeviceOwner && Distribution.SELF_UPDATE_SUPPORTED) {
            AdminMenuCard(
                title = stringResource(R.string.admin_submenu_updates),
                subtitle = stringResource(R.string.admin_menu_updates_desc),
                icon = Icons.Default.SystemUpdate,
                iconTint = Color(0xFF9E86FF),
                onClick = { onNavigateToSubmenu(AdminSubmenu.UPDATES) }
            )
        }

        // T-300: Premium is off in v1; the card exists only when the build switch is on.
        if (premiumEnabled) {
            AdminMenuCard(
                title = stringResource(R.string.admin_submenu_premium),
                subtitle = statusText(entitlementState),
                icon = Icons.Default.WorkspacePremium,
                iconTint = when (entitlementState) {
                    is EntitlementState.Premium -> SuccessGreen
                    EntitlementState.Expired -> WarningAmber
                    else -> Color(0xFFFBBF24)
                },
                onClick = { onNavigateToSubmenu(AdminSubmenu.PREMIUM) }
            )
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}
