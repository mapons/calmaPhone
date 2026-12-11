package org.calmaphone.app.features.settings.main

import org.calmaphone.app.core.licensing.TrialExpiryLevel
import org.calmaphone.app.core.policy.PermissionQualityReport
import org.calmaphone.app.core.policy.Requirement
import org.calmaphone.app.core.policy.SetupStatus
import org.calmaphone.app.core.settings.SettingsHealth

/**
 * One actionable warning in the admin health banner. Each value is one card and counts once.
 */
enum class AdminHealthWarning {
    HOME_ROLE,
    SETTINGS_RESET,
    SETTINGS_STORAGE,
    DEVICE_ADMIN,
    PERMISSIONS,
    SILENCE_RISK,
    PINNING_INACTIVE,
    SETUP_INCOMPLETE,
    CALMA_WA_DEGRADED,
    TRIAL
}

/**
 * Everything the admin health banner looks at, already observed.
 */
data class AdminHealthInputs(
    val setupStatus: SetupStatus,
    val hasLostHomeRole: Boolean = false,
    val permissionQuality: PermissionQualityReport = PermissionQualityReport(partialPhotos = false, revoked = emptyList()),
    val hasSilenceRisk: Boolean = false,
    val isPinningHealthWarning: Boolean = false,
    val settingsHealth: SettingsHealth = SettingsHealth(),
    val isCalmaWaDegraded: Boolean = false,
    val isSetupIncompleteWarning: Boolean = false,
    val trialExpiryLevel: TrialExpiryLevel = TrialExpiryLevel.NONE,
    /** False in a build without Premium (T-301): the trial clock does not run, so it never warns. */
    val premiumEnabled: Boolean = true
)

/**
 * The single place that turns the observed inputs into the list of warnings, and so into the
 * count the banner shows. Pure: no Android, no Compose.
 *
 * Rules that keep the count honest:
 * - the home role and device admin have their own warning and are not counted again as permissions;
 * - missing permissions and partial or expired grants are one warning, [AdminHealthWarning.PERMISSIONS];
 * - the admin PIN being the factory default and the crash history are not warnings at all.
 */
object AdminHealthModel {

    private val OWN_WARNING_REQUIREMENTS = setOf(Requirement.DEFAULT_HOME, Requirement.DEVICE_ADMIN)

    /** Whether something other than the home role and device admin is missing. */
    fun hasMissingPermissions(status: SetupStatus): Boolean =
        status.missing.any { it !in OWN_WARNING_REQUIREMENTS } || status.missingItems.isNotEmpty()

    fun evaluate(inputs: AdminHealthInputs): List<AdminHealthWarning> = buildList {
        if (inputs.hasLostHomeRole) add(AdminHealthWarning.HOME_ROLE)
        if (inputs.settingsHealth.reset != null) add(AdminHealthWarning.SETTINGS_RESET)
        if (inputs.settingsHealth.hasStorageProblem) add(AdminHealthWarning.SETTINGS_STORAGE)
        if (inputs.setupStatus.isMissing(Requirement.DEVICE_ADMIN)) add(AdminHealthWarning.DEVICE_ADMIN)
        if (hasMissingPermissions(inputs.setupStatus) || inputs.permissionQuality.hasWarnings) {
            add(AdminHealthWarning.PERMISSIONS)
        }
        if (inputs.hasSilenceRisk) add(AdminHealthWarning.SILENCE_RISK)
        if (inputs.isPinningHealthWarning) add(AdminHealthWarning.PINNING_INACTIVE)
        if (inputs.isSetupIncompleteWarning) add(AdminHealthWarning.SETUP_INCOMPLETE)
        if (inputs.isCalmaWaDegraded) add(AdminHealthWarning.CALMA_WA_DEGRADED)
        if (inputs.premiumEnabled && inputs.trialExpiryLevel != TrialExpiryLevel.NONE) {
            add(AdminHealthWarning.TRIAL)
        }
    }
}
