package org.calmaphone.app.features.settings

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import org.calmaphone.app.core.contracts.IDevicePolicyController
import org.calmaphone.app.core.contracts.IPinSecurityManager
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.policy.SystemStateProbe
import org.calmaphone.app.features.activation.IntegratedAppActivationFlow
import org.calmaphone.app.features.settings.security.CleanUninstallPinDialog
import org.calmaphone.app.features.settings.security.ClearDeviceOwnerPinDialog
import org.calmaphone.app.features.settings.security.DeviceOwnerActionsCard
import org.calmaphone.app.features.settings.security.FactoryResetFinalConfirmDialog
import org.calmaphone.app.features.settings.security.FactoryResetPinDialog
import org.calmaphone.app.features.settings.security.KioskContainmentCard
import org.calmaphone.app.features.settings.security.MaintenanceModePinDialog
import org.calmaphone.app.features.settings.security.NotificationFilterEntryRow
import org.calmaphone.app.features.settings.security.PinManagementCard
import org.calmaphone.app.features.settings.security.PowerMenuEnabledDialog
import org.calmaphone.app.features.settings.security.RebootConfirmationDialog
import org.calmaphone.app.features.settings.security.RebootFailedDialog
import org.calmaphone.app.features.settings.security.ScreenLockCard
import org.calmaphone.app.features.settings.security.ShutdownConfirmationDialog
import org.calmaphone.app.features.settings.security.ShutdownFailedDialog
import org.calmaphone.app.features.settings.security.WipeFailedDialog
import org.calmaphone.app.features.settings.viewmodel.AdminSecurityViewModel
import kotlinx.coroutines.launch

/**
 * The caregiver's security screen.
 *
 * Decomposed into focused section cards under features.settings.security.* to stay under
 * the compiler method limit and keep the screen maintainable.
 */
@Composable
fun AdminSecuritySubmenu(
    onNavigateToAppDrawer: () -> Unit,
    kioskManager: IDevicePolicyController,
    pinManager: IPinSecurityManager,
    viewModel: AdminSecurityViewModel? = null,
    onRequestActivationFlow: ((String) -> Unit)? = null,
    onNavigateToNotificationFilter: () -> Unit = {}
) {
    val context = LocalContext.current
    val effectiveViewModel = viewModel ?: viewModel(
        factory = AdminSecurityViewModel.provideFactory(
            application = context.applicationContext as Application,
            kioskManagerOverride = kioskManager,
            pinManagerOverride = pinManager
        )
    )
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val scrollState = rememberScrollState()

    val isDeviceOwner = effectiveViewModel.kioskManager.isDeviceOwner()
    val isQrProvisioned by effectiveViewModel.isQrProvisioned.collectAsState()

    val isLockscreenEnabled by effectiveViewModel.isLockscreenEnabled.collectAsState()

    val lifecycleOwner = LocalLifecycleOwner.current
    var hasAndroidLock by remember { mutableStateOf(SystemStateProbe.hasSystemLockScreen(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAndroidLock = SystemStateProbe.hasSystemLockScreen(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val lockState = effectiveViewModel.evaluateLockState(
        hasAndroidLock = hasAndroidLock,
        preference = isLockscreenEnabled
    )

    var showRebootDialog by remember { mutableStateOf(false) }
    var showRebootFailedDialog by remember { mutableStateOf(false) }
    var showShutdownDialog by remember { mutableStateOf(false) }
    var showPowerMenuEnabledDialog by remember { mutableStateOf(false) }
    var showShutdownFailedDialog by remember { mutableStateOf(false) }
    var showWipePinDialog by remember { mutableStateOf(false) }
    var showWipeFinalConfirmDialog by remember { mutableStateOf(false) }
    var showClearDoPinDialog by remember { mutableStateOf(false) }
    var showUninstallPinDialog by remember { mutableStateOf(false) }
    var showMaintenancePinDialog by remember { mutableStateOf(false) }
    val wipeError by effectiveViewModel.wipeError.collectAsState()
    val isMaintenanceModeActive by effectiveViewModel.isMaintenanceModeActiveFlow.collectAsState()
    var pendingFeatureActivationDialog by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .scrollIndicatorColumn(scrollState)
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScreenLockCard(
            lockState = lockState,
            hasAndroidLock = hasAndroidLock,
            onSelectPadlock = { padlock ->
                scope.launch { effectiveViewModel.setLockscreenEnabled(padlock) }
            }
        )

        PinManagementCard(viewModel = effectiveViewModel)

        KioskContainmentCard(
            isDeviceOwner = isDeviceOwner,
            viewModel = effectiveViewModel,
            onNavigateToAppDrawer = onNavigateToAppDrawer,
            onRequestActivationFlow = { featureId ->
                if (onRequestActivationFlow != null) onRequestActivationFlow(featureId)
                else pendingFeatureActivationDialog = featureId
            }
        )

        NotificationFilterEntryRow(onClick = onNavigateToNotificationFilter)

        DeviceOwnerActionsCard(
            isDeviceOwner = isDeviceOwner,
            isQrProvisioned = isQrProvisioned,
            isMaintenanceModeActive = isMaintenanceModeActive,
            maintenanceExpiresAt = effectiveViewModel.maintenanceModeExpiresAt,
            onReboot = { showRebootDialog = true },
            onShutdown = { showShutdownDialog = true },
            onFactoryReset = { showWipePinDialog = true },
            onClearDeviceOwner = { showClearDoPinDialog = true },
            onUninstall = { showUninstallPinDialog = true },
            onEnterMaintenanceMode = { showMaintenancePinDialog = true },
            onExitMaintenanceMode = {
                (context as? android.app.Activity)?.let { effectiveViewModel.exitMaintenanceMode(it) }
            }
        )
    }

    if (showRebootDialog) {
        RebootConfirmationDialog(
            viewModel = effectiveViewModel,
            onDismiss = { showRebootDialog = false },
            onRebootFailed = { showRebootFailedDialog = true }
        )
    }

    if (showRebootFailedDialog) {
        RebootFailedDialog(onDismiss = { showRebootFailedDialog = false })
    }

    if (showShutdownDialog) {
        ShutdownConfirmationDialog(
            viewModel = effectiveViewModel,
            onDismiss = { showShutdownDialog = false },
            onPowerMenuEnabled = { showPowerMenuEnabledDialog = true },
            onShutdownFailed = { showShutdownFailedDialog = true }
        )
    }

    if (showPowerMenuEnabledDialog) {
        PowerMenuEnabledDialog(onDismiss = { showPowerMenuEnabledDialog = false })
    }

    if (showShutdownFailedDialog) {
        ShutdownFailedDialog(onDismiss = { showShutdownFailedDialog = false })
    }

    if (showWipePinDialog) {
        FactoryResetPinDialog(
            viewModel = effectiveViewModel,
            onDismiss = { showWipePinDialog = false },
            onPinVerified = { showWipeFinalConfirmDialog = true }
        )
    }

    if (showWipeFinalConfirmDialog) {
        FactoryResetFinalConfirmDialog(
            viewModel = effectiveViewModel,
            onDismiss = { showWipeFinalConfirmDialog = false }
        )
    }

    if (showClearDoPinDialog) {
        ClearDeviceOwnerPinDialog(
            viewModel = effectiveViewModel,
            onDismiss = { showClearDoPinDialog = false }
        )
    }

    if (showUninstallPinDialog) {
        CleanUninstallPinDialog(
            viewModel = effectiveViewModel,
            onDismiss = { showUninstallPinDialog = false }
        )
    }

    if (wipeError != null) {
        WipeFailedDialog(
            onDismiss = { effectiveViewModel.clearWipeError() }
        )
    }

    if (showMaintenancePinDialog) {
        MaintenanceModePinDialog(
            viewModel = effectiveViewModel,
            onDismiss = { showMaintenancePinDialog = false },
            onPinVerified = {
                (context as? android.app.Activity)?.let { activity ->
                    effectiveViewModel.enterMaintenanceMode(activity)
                }
            }
        )
    }

    if (pendingFeatureActivationDialog != null) {
        IntegratedAppActivationFlow(
            featureId = pendingFeatureActivationDialog!!,
            onDismiss = { pendingFeatureActivationDialog = null },
            onActivated = { pendingFeatureActivationDialog = null }
        )
    }
}
