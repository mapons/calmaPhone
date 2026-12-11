package org.calmaphone.app.core.designsystem.permissions

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.R
import org.calmaphone.app.core.admin.KioskGate
import org.calmaphone.app.core.policy.features.FeatureStateManager
import org.calmaphone.app.core.policy.features.model.PermissionDefinition
import org.calmaphone.app.core.policy.features.model.PermissionType
import org.calmaphone.app.core.policy.features.model.SpecialAccessType
import org.calmaphone.app.core.sensors.ScreenLockHelper
import org.calmaphone.app.core.system.SystemSettingsNavigator
import org.calmaphone.app.core.telephony.CallScreeningHelper
import org.calmaphone.app.core.telephony.CalmaInCallService
import kotlinx.coroutines.launch

/**
 * State and controller for unified permission requesting and cascading activation flows.
 */
class PermissionActivationState(
    val isCascading: Boolean,
    val currentRequestedPermId: String?,
    val pendingOemPerm: PermissionDefinition?,
    val isAwaitingOemConfirmation: Boolean,
    val requestPermission: (PermissionDefinition) -> Unit,
    val requestAllMissing: () -> Unit,
    val onDismissOemDialog: () -> Unit,
    val onConfirmOemDialog: () -> Unit
)

/**
 * Single activation engine providing:
 * - Batched runtime permission requests (one platform dialog batch).
 * - Sequential cascade for roles and special access settings.
 * - Permanent denial detection and redirection to App Info settings.
 * - PM-10 race prevention: drives progression from result callbacks; ON_RESUME acts only
 *   as a re-sync or return from external non-result settings.
 */
@Composable
fun rememberPermissionActivationEngine(
    permissions: List<PermissionDefinition>,
    featureId: String? = null,
    onAllResolved: () -> Unit = {}
): PermissionActivationState {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val stateManager = container.featureStateManager
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var refreshKey by remember { mutableIntStateOf(0) }
    var isCascading by remember { mutableStateOf(false) }
    var currentRequestedPermId by remember { mutableStateOf<String?>(null) }
    var awaitingResumeAfterSettingsPermId by remember { mutableStateOf<String?>(null) }
    var pendingOemPerm by remember { mutableStateOf<PermissionDefinition?>(null) }
    var isAwaitingOemConfirmation by remember { mutableStateOf(false) }

    fun getMissing(): List<PermissionDefinition> {
        return if (featureId != null) {
            stateManager.getMissingPermissions(featureId)
        } else {
            permissions.filter { !stateManager.isPermissionGranted(it.id) }
        }
    }

    lateinit var requestNextInCascade: () -> Unit
    lateinit var executePermissionAction: (PermissionDefinition) -> Unit

    // Runtime permissions launcher callback
    val runtimePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val activity = context as? Activity
        results.forEach { (manifestPerm, isGranted) ->
            if (!isGranted) {
                val shouldShow = activity?.let {
                    ActivityCompat.shouldShowRequestPermissionRationale(it, manifestPerm)
                } ?: true
                if (!shouldShow) {
                    scope.launch {
                        stateManager.markPermissionPermanentlyDeniedByManifest(manifestPerm, true)
                    }
                }
            } else {
                scope.launch {
                    stateManager.markPermissionPermanentlyDeniedByManifest(manifestPerm, false)
                }
            }
        }

        stateManager.refreshSystemPermissions()
        refreshKey++

        if (isCascading) {
            val stillMissing = getMissing()
            if (stillMissing.isEmpty()) {
                isCascading = false
                currentRequestedPermId = null
                onAllResolved()
            } else {
                val stillMissingRuntime = stillMissing.filter { it.type == PermissionType.RUNTIME }
                if (stillMissingRuntime.isNotEmpty()) {
                    // User denied one or more runtime permissions in the prompt: stop cascade safely
                    isCascading = false
                    currentRequestedPermId = null
                } else {
                    // All runtime permissions were granted! Advance to next permission
                    requestNextInCascade()
                }
            }
        }
    }

    var lastRequestedRoleId by remember { mutableStateOf<String?>(null) }

    // Launcher for roles
    val roleActivityLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        stateManager.refreshSystemPermissions()
        refreshKey++

        lastRequestedRoleId?.let { roleId ->
            if (!stateManager.isPermissionGranted(roleId)) {
                scope.launch {
                    stateManager.markPermissionPermanentlyDenied(roleId, true)
                    refreshKey++
                }
                SystemSettingsNavigator.openDefaultAppsSettings(context)
                val instructionRes = if (roleId == "perm_call_screening") {
                    R.string.select_call_screening_instructions
                } else {
                    R.string.select_default_dialer_instructions
                }
                Toast.makeText(
                    context,
                    context.getString(instructionRes),
                    Toast.LENGTH_LONG
                ).show()
            }
            lastRequestedRoleId = null
        }

        if (isCascading) {
            val stillMissing = getMissing()
            val wasGranted = currentRequestedPermId != null && !stillMissing.any { it.id == currentRequestedPermId }
            if (wasGranted && stillMissing.isNotEmpty()) {
                requestNextInCascade()
            } else {
                isCascading = false
                currentRequestedPermId = null
                if (stillMissing.isEmpty()) onAllResolved()
            }
        }
    }

    // ON_RESUME observer: only handles external settings that don't return an activity result
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                stateManager.refreshSystemPermissions()
                refreshKey++

                // PM-10 FIX: Only evaluate and advance if we were specifically awaiting return from an external settings screen
                val awaitingPerm = awaitingResumeAfterSettingsPermId
                if (isCascading && awaitingPerm != null) {
                    awaitingResumeAfterSettingsPermId = null
                    val isNowGranted = stateManager.isPermissionGranted(awaitingPerm)
                    if (isNowGranted) {
                        val stillMissing = getMissing()
                        if (stillMissing.isEmpty()) {
                            isCascading = false
                            currentRequestedPermId = null
                            onAllResolved()
                        } else {
                            requestNextInCascade()
                        }
                    } else {
                        // User backed out without granting
                        isCascading = false
                        currentRequestedPermId = null
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    executePermissionAction = { perm ->
        scope.launch {
            stateManager.markPermissionRequested(perm.id)
        }
        when (perm.type) {
            PermissionType.RUNTIME -> {
                val manifestPerm = perm.resolveManifestPermission(Build.VERSION.SDK_INT)
                if (manifestPerm != null) {
                    (context as? Activity)?.let { KioskGate.releaseForSystemScreen(it) }
                    val activity = context as? Activity
                    val hasBeenRequested = stateManager.isPermissionRequested(perm.id)
                    val isMarkedDenied = stateManager.isPermissionPermanentlyDenied(perm.id)
                    val shouldShow = activity?.let {
                        ActivityCompat.shouldShowRequestPermissionRationale(it, manifestPerm)
                    } ?: true

                    if (isMarkedDenied || (hasBeenRequested && !shouldShow)) {
                        scope.launch {
                            stateManager.markPermissionPermanentlyDenied(perm.id, true)
                        }
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = "package:${context.packageName}".toUri()
                            if (context !is Activity) flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        try {
                            context.startActivity(intent)
                        } catch (e: Exception) {
                            Log.w("ActivationEngine", "Failed to start details settings", e)
                            Toast.makeText(context, context.getString(R.string.security_open_settings_failed), Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        try {
                            runtimePermissionsLauncher.launch(arrayOf(manifestPerm))
                        } catch (e: Exception) {
                            Log.e("ActivationEngine", "Failed to launch runtime permission", e)
                        }
                    }
                }
            }

            PermissionType.ROLE -> {
                (context as? Activity)?.let { KioskGate.releaseForSystemScreen(it) }
                val isCallScreening = perm.roleName == "android.app.role.CALL_SCREENING" || perm.id == "perm_call_screening"
                val instructionRes = if (isCallScreening) {
                    R.string.select_call_screening_instructions
                } else {
                    R.string.select_default_dialer_instructions
                }
                if (stateManager.isPermissionPermanentlyDenied(perm.id)) {
                    SystemSettingsNavigator.openDefaultAppsSettings(context)
                    Toast.makeText(context, context.getString(instructionRes), Toast.LENGTH_LONG).show()
                } else {
                    lastRequestedRoleId = perm.id
                    val intent = if (isCallScreening) {
                        CallScreeningHelper.createRequestRoleIntent(context)
                    } else {
                        CalmaInCallService.createDefaultDialerIntent(context)
                    }
                    if (intent != null) {
                        try {
                            roleActivityLauncher.launch(intent)
                        } catch (e: Exception) {
                            Log.e("ActivationEngine", "Failed to launch role intent", e)
                            scope.launch {
                                stateManager.markPermissionPermanentlyDenied(perm.id, true)
                                refreshKey++
                            }
                            SystemSettingsNavigator.openDefaultAppsSettings(context)
                            Toast.makeText(context, context.getString(instructionRes), Toast.LENGTH_LONG).show()
                        }
                    } else {
                        if (!isCallScreening) {
                            try {
                                CalmaInCallService.requestDefaultDialer(context)
                            } catch (e: Exception) {
                                Log.e("ActivationEngine", "Failed to request default dialer", e)
                                scope.launch {
                                    stateManager.markPermissionPermanentlyDenied(perm.id, true)
                                    refreshKey++
                                }
                                SystemSettingsNavigator.openDefaultAppsSettings(context)
                            }
                        } else {
                            scope.launch {
                                stateManager.markPermissionPermanentlyDenied(perm.id, true)
                                refreshKey++
                            }
                            SystemSettingsNavigator.openDefaultAppsSettings(context)
                            Toast.makeText(context, context.getString(instructionRes), Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }

            PermissionType.SPECIAL_ACCESS -> {
                (context as? Activity)?.let { KioskGate.releaseForSystemScreen(it) }
                if (isCascading) {
                    awaitingResumeAfterSettingsPermId = perm.id
                }
                when (perm.specialType) {
                    SpecialAccessType.NOTIFICATION_POLICY -> {
                        SystemSettingsNavigator.openDndAccess(context)
                    }
                    SpecialAccessType.SYSTEM_ALERT_WINDOW -> {
                        SystemSettingsNavigator.openOverlaySettings(context)
                    }
                    SpecialAccessType.DEVICE_ADMIN -> {
                        container.screenLockHelper.requestDeviceAdminPrompt(context)
                    }
                    SpecialAccessType.NOTIFICATION_LISTENER -> {
                        SystemSettingsNavigator.openNotificationAccess(context)
                    }
                    SpecialAccessType.BATTERY_OPTIMIZATION -> {
                        SystemSettingsNavigator.openBatteryOptimizationSettings(context)
                    }
                    SpecialAccessType.FULL_SCREEN_INTENT -> {
                        SystemSettingsNavigator.openFullScreenIntentSettings(context)
                    }
                    SpecialAccessType.NONE -> {}
                }
            }

            PermissionType.VENDOR_OEM -> {
                isCascading = false
                pendingOemPerm = perm
                isAwaitingOemConfirmation = false
            }
        }
    }

    requestNextInCascade = {
        val missing = getMissing()
        if (missing.isEmpty()) {
            isCascading = false
            currentRequestedPermId = null
            onAllResolved()
        } else {
            // 1. Group ALL missing RUNTIME permissions into a single batch request
            val missingRuntime = missing.filter { it.type == PermissionType.RUNTIME }
            if (missingRuntime.isNotEmpty()) {
                val toRequest = mutableListOf<String>()
                val activity = context as? Activity
                for (perm in missingRuntime) {
                    val manifest = perm.resolveManifestPermission(Build.VERSION.SDK_INT) ?: continue
                    val hasBeenRequested = stateManager.isPermissionRequested(perm.id)
                    val isMarkedDenied = stateManager.isPermissionPermanentlyDenied(perm.id)
                    val shouldShow = activity?.let {
                        ActivityCompat.shouldShowRequestPermissionRationale(it, manifest)
                    } ?: true

                    if (isMarkedDenied || (hasBeenRequested && !shouldShow)) {
                        scope.launch {
                            stateManager.markPermissionPermanentlyDenied(perm.id, true)
                        }
                    } else {
                        scope.launch {
                            stateManager.markPermissionRequested(perm.id)
                        }
                        toRequest.add(manifest)
                    }
                }

                if (toRequest.isNotEmpty()) {
                    currentRequestedPermId = "GROUPED_RUNTIME"
                    (context as? Activity)?.let { KioskGate.releaseForSystemScreen(it) }
                    runtimePermissionsLauncher.launch(toRequest.distinct().toTypedArray())
                } else {
                    // All missing runtime permissions are permanently denied; route to App info
                    isCascading = false
                    currentRequestedPermId = null
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = "package:${context.packageName}".toUri()
                        if (context !is Activity) flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    try {
                        context.startActivity(intent)
                    } catch (e: Exception) {
                        Log.w("ActivationEngine", "Failed to start details settings", e)
                        Toast.makeText(context, context.getString(R.string.security_open_settings_failed), Toast.LENGTH_SHORT).show()
                    }
                }
            } else {
                // 2. Advance to the next non-runtime permission (Role or Special Access)
                val nextPerm = missing.firstOrNull { it.type != PermissionType.RUNTIME } ?: missing.first()
                currentRequestedPermId = nextPerm.id
                executePermissionAction(nextPerm)
            }
        }
    }

    val requestAllMissing: () -> Unit = {
        val missing = getMissing()
        if (missing.isNotEmpty()) {
            isCascading = true
            requestNextInCascade()
        } else {
            onAllResolved()
        }
    }

    return PermissionActivationState(
        isCascading = isCascading,
        currentRequestedPermId = currentRequestedPermId,
        pendingOemPerm = pendingOemPerm,
        isAwaitingOemConfirmation = isAwaitingOemConfirmation,
        requestPermission = executePermissionAction,
        requestAllMissing = requestAllMissing,
        onDismissOemDialog = { pendingOemPerm = null },
        onConfirmOemDialog = {
            pendingOemPerm?.let { perm ->
                scope.launch {
                    stateManager.acknowledgeOemPermission(perm.id)
                    pendingOemPerm = null
                    stateManager.refreshSystemPermissions()
                    refreshKey++
                }
            }
        }
    )
}
