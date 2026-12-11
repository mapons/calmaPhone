package org.calmaphone.app.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.policy.DeviceCapabilities
import org.calmaphone.app.core.policy.ObservedState
import org.calmaphone.app.core.policy.SetupRequirements
import org.calmaphone.app.core.policy.SetupStatus
import org.calmaphone.app.core.policy.SystemStateProbe
import org.calmaphone.app.core.telephony.CalmaInCallService

/**
 * Device setup status, representing observed state and missing requirements.
 *
 * Exposes both [state] and [status] so UI screens can render individual
 * individual requirements (green/red cards), not just aggregate status.
 */
data class SetupSnapshot(
    val state: ObservedState,
    val status: SetupStatus
) {
    val capabilities: DeviceCapabilities get() = status.capabilities
    val allRequiredGranted: Boolean get() = status.allRequiredGranted
}

/**
 * Observes setup status and refreshes upon returning to foreground.
 *
 * Most permissions are granted in system settings outside the app: without refreshing
 * on resume, users returning from granting a permission would still see stale red status.
 * Previously each screen wrote its own ON_RESUME observer — five duplicate copies existed,
 * eliminating duplicate observers and multiple remember blocks across screens.
 *
 * Consolidated here into a single unified observer backed by [SetupRequirements], sharing
 * the same evaluation criteria for what is missing.
 */
@Composable
fun rememberSetupStatus(): State<SetupSnapshot> {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun observe(): SetupSnapshot {
        val stateManager = container.featureStateManager
        val isDO = container.devicePolicyController.isDeviceOwner()
        val capabilities = DeviceCapabilities.of(isDO)

        val missingFeatureMap = mutableMapOf<String, List<String>>()
        for (feat in stateManager.catalog.features.values) {
            val fs = stateManager.getFeatureState(feat.id)
            if (fs.isEnabled && fs.missingPermissions.isNotEmpty()) {
                missingFeatureMap[feat.id] = fs.missingPermissions
            }
        }

        val state = ObservedState(
            corePermissionsGranted = if (isDO) true else SystemStateProbe.areCorePermissionsGranted(context),
            isDefaultDialer = CalmaInCallService.isDefaultDialer(context),
            isDefaultHome = SystemStateProbe.isDefaultHome(context),
            isDndGranted = if (isDO) true else container.volumeLockManager.isDndAccessGranted(),
            isOverlayGranted = if (isDO) true else SystemStateProbe.isOverlayGranted(context),
            isDeviceAdmin = if (isDO) true else container.screenLockHelper.isDeviceAdminActive(),
            missingFeaturePermissions = missingFeatureMap
        )
        val status = SetupRequirements.evaluate(
            state = state,
            capabilities = capabilities,
            missingFeaturePermissions = missingFeatureMap
        )
        return SetupSnapshot(state, status)
    }

    val snapshot = remember { mutableStateOf(observe()) }

    // T-217 (R-03): feature permissions are re-read when an activation dialog closes, with no
    // resume, and on a resume this observer can run before the screen re-reads them. Following
    // the feature states keeps the "pending setup" summary from naming permissions just granted.
    val featureStates by container.featureStateManager.featureStatesFlow.collectAsState()
    LaunchedEffect(featureStates) { snapshot.value = observe() }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) snapshot.value = observe()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    return snapshot
}
