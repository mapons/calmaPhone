package org.calmaphone.app.features.wizard

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.di.DefaultAppContainer
import org.calmaphone.app.features.licensing.ui.PremiumTrialNoticeScreen
import org.calmaphone.app.core.policy.DeviceCapabilities
import org.calmaphone.app.core.policy.Distribution
import org.calmaphone.app.core.policy.ObservedState
import org.calmaphone.app.core.policy.SetupRequirements
import org.calmaphone.app.core.policy.SystemStateProbe
import org.calmaphone.app.core.telephony.CalmaInCallService
import org.calmaphone.app.features.settings.PermissionsScreen

/**
 * Evaluates if the initial setup wizard has pending mandatory configuration.
 */
fun isFirstConfigNeeded(context: Context, isDeviceOwner: Boolean): Boolean {
    val container = (context.applicationContext as? AppContainerProvider)?.container
        ?: DefaultAppContainer(context)
    val stateManager = container.featureStateManager
    val missingFeatureMap = mutableMapOf<String, List<String>>()
    for (feat in stateManager.catalog.features.values) {
        val fs = stateManager.getFeatureState(feat.id)
        if (fs.isEnabled && fs.missingPermissions.isNotEmpty()) {
            missingFeatureMap[feat.id] = fs.missingPermissions
        }
    }
    return !SetupRequirements.evaluate(
        state = ObservedState(
            corePermissionsGranted = if (isDeviceOwner) true else SystemStateProbe.areCorePermissionsGranted(context),
            isDefaultDialer = CalmaInCallService.isDefaultDialer(context),
            isDefaultHome = SystemStateProbe.isDefaultHome(context),
            isDndGranted = if (isDeviceOwner) true else container.volumeLockManager.isDndAccessGranted(),
            isOverlayGranted = if (isDeviceOwner) true else SystemStateProbe.isOverlayGranted(context),
            isDeviceAdmin = if (isDeviceOwner) true else container.screenLockHelper.isDeviceAdminActive(),
            missingFeaturePermissions = missingFeatureMap
        ),
        capabilities = DeviceCapabilities.of(isDeviceOwner),
        missingFeaturePermissions = missingFeatureMap
    ).allRequiredGranted
}

/**
 * First Configuration Wizard presenting permissions and capabilities with checkbox controls.
 *
 * M-06: opens with the Premium notice, since a provisioned device (QR/ADB) never sees the
 * Play Store setup wizard and this is its only setup screen. A non-provisioned device reaches
 * this wizard on its second boot, after the setup wizard already showed the notice, so the
 * notice is skipped there. With Premium switched off ([premiumEnabled] false, T-301) there is no
 * trial to announce and the notice is never shown.
 */
@Composable
fun FirstConfigWizardScreen(
    isDeviceOwner: Boolean,
    onFinish: () -> Unit,
    premiumEnabled: Boolean = Distribution.PREMIUM_ENABLED
) {
    var noticeAcknowledged by rememberSaveable { mutableStateOf(!isDeviceOwner || !premiumEnabled) }

    if (!noticeAcknowledged) {
        PremiumTrialNoticeScreen(onContinue = { noticeAcknowledged = true })
        return
    }

    PermissionsScreen(
        onNavigateBack = onFinish,
        isWizardMode = true,
        onWizardFinish = onFinish
    )
}
