package org.calmaphone.app.features.settings.main

import org.calmaphone.app.core.licensing.TrialExpiryLevel
import org.calmaphone.app.core.policy.DeviceCapabilities
import org.calmaphone.app.core.policy.PermissionQualityReport
import org.calmaphone.app.core.policy.Requirement
import org.calmaphone.app.core.policy.SetupRequirementItem
import org.calmaphone.app.core.policy.SetupStatus
import org.calmaphone.app.core.settings.SettingsHealth
import org.calmaphone.app.core.settings.SettingsResetRecord
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * T-307: the health banner count comes from one pure model, with no double counting.
 */
class AdminHealthModelTest {

    private fun status(
        missing: List<Requirement> = emptyList(),
        missingItems: List<SetupRequirementItem> = emptyList()
    ) = SetupStatus(missing, DeviceCapabilities.of(isDeviceOwner = false), missingItems)

    private fun quality(partialPhotos: Boolean = false, revoked: List<String> = emptyList()) =
        PermissionQualityReport(partialPhotos = partialPhotos, revoked = revoked)

    @Test
    fun nothingWrong_hasNoWarnings() {
        assertThat(AdminHealthModel.evaluate(AdminHealthInputs(setupStatus = status()))).isEmpty()
    }

    @Test
    fun lostHomeRole_countsOnce() {
        val warnings = AdminHealthModel.evaluate(
            AdminHealthInputs(
                setupStatus = status(missing = listOf(Requirement.DEFAULT_HOME)),
                hasLostHomeRole = true
            )
        )

        assertThat(warnings).containsExactly(AdminHealthWarning.HOME_ROLE)
    }

    @Test
    fun deviceAdminMissing_countsOnceAndIsNotAPermissionsWarning() {
        val warnings = AdminHealthModel.evaluate(
            AdminHealthInputs(setupStatus = status(missing = listOf(Requirement.DEVICE_ADMIN)))
        )

        assertThat(warnings).containsExactly(AdminHealthWarning.DEVICE_ADMIN)
    }

    @Test
    fun qualityAndMissingPermissions_countOnce() {
        val warnings = AdminHealthModel.evaluate(
            AdminHealthInputs(
                setupStatus = status(missing = listOf(Requirement.CORE_PERMISSIONS, Requirement.OVERLAY)),
                permissionQuality = quality(partialPhotos = true, revoked = listOf("android.permission.CAMERA"))
            )
        )

        assertThat(warnings).containsExactly(AdminHealthWarning.PERMISSIONS)
    }

    @Test
    fun missingFeaturePermissions_countAsPermissions() {
        val item = SetupRequirementItem(id = "feature_x", titleRes = 0)

        assertThat(AdminHealthModel.hasMissingPermissions(status(missingItems = listOf(item)))).isTrue()
    }

    @Test
    fun onlyPartialPhotos_isStillOnePermissionsWarning() {
        val warnings = AdminHealthModel.evaluate(
            AdminHealthInputs(setupStatus = status(), permissionQuality = quality(partialPhotos = true))
        )

        assertThat(warnings).containsExactly(AdminHealthWarning.PERMISSIONS)
    }

    @Test
    fun trialWarning_neverCountedWhenPremiumIsOff() {
        val inputs = AdminHealthInputs(
            setupStatus = status(),
            trialExpiryLevel = TrialExpiryLevel.EXPIRED,
            premiumEnabled = false
        )

        assertThat(AdminHealthModel.evaluate(inputs)).isEmpty()
        assertThat(AdminHealthModel.evaluate(inputs.copy(premiumEnabled = true)))
            .containsExactly(AdminHealthWarning.TRIAL)
    }

    @Test
    fun settingsResetAndStorageProblem_countSeparately() {
        val warnings = AdminHealthModel.evaluate(
            AdminHealthInputs(
                setupStatus = status(),
                settingsHealth = SettingsHealth(
                    reset = SettingsResetRecord(count = 1, lastResetAtMs = 1L),
                    readsFailing = true
                )
            )
        )

        assertThat(warnings).containsExactly(
            AdminHealthWarning.SETTINGS_RESET,
            AdminHealthWarning.SETTINGS_STORAGE
        )
    }

    @Test
    fun everyNeverUnreachableWarning_isCountedOnce() {
        val warnings = AdminHealthModel.evaluate(
            AdminHealthInputs(
                setupStatus = status(
                    missing = listOf(Requirement.DEFAULT_HOME, Requirement.DEVICE_ADMIN, Requirement.DND_ACCESS)
                ),
                hasLostHomeRole = true,
                hasSilenceRisk = true,
                isPinningHealthWarning = true,
                isCalmaWaDegraded = true,
                isSetupIncompleteWarning = true
            )
        )

        assertThat(warnings).containsExactly(
            AdminHealthWarning.HOME_ROLE,
            AdminHealthWarning.DEVICE_ADMIN,
            AdminHealthWarning.PERMISSIONS,
            AdminHealthWarning.SILENCE_RISK,
            AdminHealthWarning.PINNING_INACTIVE,
            AdminHealthWarning.SETUP_INCOMPLETE,
            AdminHealthWarning.CALMA_WA_DEGRADED
        )
    }

    @Test
    fun healthWarnings_includeNeitherDefaultPinNorRecentProblems() {
        val names = AdminHealthWarning.entries.map { it.name }

        assertThat(names.none { it.contains("PIN_") || it.contains("PROBLEM") || it.contains("CRASH") }).isTrue()
    }
}
