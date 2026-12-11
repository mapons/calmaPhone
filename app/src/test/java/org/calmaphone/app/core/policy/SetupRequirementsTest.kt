package org.calmaphone.app.core.policy

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The logic for "what setup requirements are missing" is pure JVM: no Robolectric or device needed.
 * This is decoupled from observed UI state for reliable unit testing.
 */
class SetupRequirementsTest {

    private fun state(
        core: Boolean = true,
        dialer: Boolean = true,
        home: Boolean = true,
        dnd: Boolean = true,
        overlay: Boolean = true,
        admin: Boolean = true
    ) = ObservedState(core, dialer, home, dnd, overlay, admin)

    @Test
    fun testNothingPendingMeansDeviceIsConfigured() {
        val status = SetupRequirements.evaluate(state(), DeviceCapabilities.of(isDeviceOwner = false))

        assertThat(status.allRequiredGranted).isTrue()
        assertThat(status.missing).isEmpty()
    }

    @Test
    fun testStandardModeRequiresAllPermissions() {
        val status = SetupRequirements.evaluate(
            state(core = false, dnd = false, overlay = false, admin = false),
            DeviceCapabilities.of(isDeviceOwner = false),
            deviceAdminRequired = true
        )

        assertThat(status.missing).containsExactly(
            Requirement.CORE_PERMISSIONS,
            Requirement.DND_ACCESS,
            Requirement.OVERLAY,
            Requirement.DEVICE_ADMIN
        )
    }

    /**
     * T-214 (P-02, P-06): in the play build device admin is only uninstall protection, which Play
     * policy forbids, so setup neither requires it nor leaves it pending without a way to grant it.
     */
    @Test
    fun testPlayBuildDoesNotRequireDeviceAdmin() {
        val status = SetupRequirements.evaluate(
            state(admin = false),
            DeviceCapabilities.of(isDeviceOwner = false),
            deviceAdminRequired = false
        )

        assertThat(status.missing).doesNotContain(Requirement.DEVICE_ADMIN)
        assertThat(status.missingItems.map { it.id }).doesNotContain("perm_device_admin")
        assertThat(status.allRequiredGranted).isTrue()
    }

    @Test
    fun testFeatureThatNeedsDeviceAdminStillAsksForIt() {
        val status = SetupRequirements.evaluate(
            state(admin = false),
            DeviceCapabilities.of(isDeviceOwner = false),
            missingFeaturePermissions = mapOf("feature_pinned_mode" to listOf("perm_device_admin")),
            deviceAdminRequired = false
        )

        assertThat(status.missingItems.map { it.id }).contains("perm_device_admin")
    }

    @Test
    fun testDeviceOwnerModeDoesNotPromptForPermissionsGrantedByPolicies() {
        val status = SetupRequirements.evaluate(
            state(core = false, dnd = false, overlay = false, admin = false),
            DeviceCapabilities.of(isDeviceOwner = true)
        )

        assertThat(status.missing).isEmpty()
    }

    @Test
    fun testDefaultDialerRoleAlwaysRequiredEvenInDeviceOwner() {
        // No silent grant API exists: user or role manager must select it
        val status = SetupRequirements.evaluate(
            state(dialer = false),
            DeviceCapabilities.of(isDeviceOwner = true)
        )

        assertThat(status.missing).containsExactly(Requirement.DEFAULT_DIALER)
    }

    @Test
    fun testDefaultHomeRequiredWheneverWeDoNotActuallyResolveAsHome() {
        val standard = SetupRequirements.evaluate(
            state(home = false),
            DeviceCapabilities.of(isDeviceOwner = false)
        )
        assertThat(standard.missing).contains(Requirement.DEFAULT_HOME)

        // C-35: this used to assert the opposite -- that Device Owner implies the launcher role,
        // because addPersistentPreferredActivity sets it by policy. That call can fail silently,
        // and inferring the requirement as satisfied from Device Owner status alone reported a
        // half-provisioned device as fully set up, with no signal to the caregiver. The observed
        // state is the truth in both modes.
        val deviceOwner = SetupRequirements.evaluate(
            state(home = false),
            DeviceCapabilities.of(isDeviceOwner = true)
        )
        assertThat(deviceOwner.missing).contains(Requirement.DEFAULT_HOME)
    }

    @Test
    fun testDefaultHomeSatisfiedInBothModesWhenWeDoResolveAsHome() {
        for (isDeviceOwner in listOf(false, true)) {
            val result = SetupRequirements.evaluate(
                state(home = true),
                DeviceCapabilities.of(isDeviceOwner = isDeviceOwner)
            )
            assertThat(result.missing).doesNotContain(Requirement.DEFAULT_HOME)
        }
    }

    @Test
    fun testIsMissingRespondsPerSpecificRequirement() {
        val status = SetupRequirements.evaluate(
            state(overlay = false),
            DeviceCapabilities.of(isDeviceOwner = false)
        )

        assertThat(status.isMissing(Requirement.OVERLAY)).isTrue()
        assertThat(status.isMissing(Requirement.CORE_PERMISSIONS)).isFalse()
        assertThat(status.allRequiredGranted).isFalse()
    }

    @Test
    fun testWithoutDeviceOwnerNoPolicyCapabilitiesGranted() {
        val standard = DeviceCapabilities.of(isDeviceOwner = false)

        assertThat(standard.granted).isEmpty()
        assertThat(standard.supports(Capability.STATUS_BAR_BLOCK)).isFalse()
        assertThat(standard.supports(Capability.SILENT_KIOSK)).isFalse()
        assertThat(standard.isDeviceOwner).isFalse()
    }

    @Test
    fun testWithDeviceOwnerAllCapabilitiesGranted() {
        val deviceOwner = DeviceCapabilities.of(isDeviceOwner = true)

        assertThat(deviceOwner.granted).containsExactlyElementsIn(Capability.entries)
        assertThat(deviceOwner.isDeviceOwner).isTrue()
    }

    data class RequirementTestCase(
        val permId: String,
        val isMissingInStandard: Boolean,
        val isMissingInDeviceOwner: Boolean,
        val description: String
    )

    /**
     * T-308: the padlock exists only in Device Owner. Its setting defaults to on, so without this
     * exclusion every standard phone would be asked for permissions of a lock it never shows.
     */
    @Test
    fun testStandardModeNeverAsksForPadlockPermissions() {
        val padlockOnly = mapOf(LockScreenPolicy.FEATURE_ID to listOf("perm_xiaomi_lockscreen", "perm_system_overlay"))

        val standard = SetupRequirements.evaluate(
            state = state(),
            capabilities = DeviceCapabilities.of(isDeviceOwner = false),
            missingFeaturePermissions = padlockOnly
        )

        assertThat(standard.missingItems).isEmpty()
        assertThat(standard.allRequiredGranted).isTrue()
    }

    @Test
    fun testDeviceOwnerStillAsksForPadlockPermissionsItCannotGrant() {
        val padlockOnly = mapOf(LockScreenPolicy.FEATURE_ID to listOf("perm_xiaomi_lockscreen", "perm_system_overlay"))

        val deviceOwner = SetupRequirements.evaluate(
            state = state(),
            capabilities = DeviceCapabilities.of(isDeviceOwner = true),
            missingFeaturePermissions = padlockOnly
        )

        // Overlay is excluded in Device Owner as before; the MIUI lock-screen permission is not.
        val ids = deviceOwner.missingItems.map { it.id }
        assertThat(ids).containsExactly("perm_xiaomi_lockscreen")
        assertThat(deviceOwner.missingItems.single().featureId).isEqualTo(LockScreenPolicy.FEATURE_ID)
    }

    /** The exclusion is per feature: a permission another feature needs is still asked for. */
    @Test
    fun testStandardModeKeepsSharedPermissionWhenAnotherFeatureNeedsIt() {
        val shared = mapOf(
            LockScreenPolicy.FEATURE_ID to listOf("perm_xiaomi_lockscreen"),
            "feature_incall_dialer" to listOf("perm_xiaomi_lockscreen")
        )

        val standard = SetupRequirements.evaluate(
            state = state(),
            capabilities = DeviceCapabilities.of(isDeviceOwner = false),
            missingFeaturePermissions = shared
        )

        assertThat(standard.missingItems.map { it.id }).containsExactly("perm_xiaomi_lockscreen")
        assertThat(standard.missingItems.single().featureId).isEqualTo("feature_incall_dialer")
    }

    @Test
    fun testTableDrivenDeviceOwnerVsStandardDifferences() {
        val testCases = listOf(
            // Base requirements
            RequirementTestCase(
                permId = "default_home",
                isMissingInStandard = true,
                isMissingInDeviceOwner = true,
                description = "Default Home role is required in both Standard and DO"
            ),
            RequirementTestCase(
                permId = "perm_default_dialer",
                isMissingInStandard = true,
                isMissingInDeviceOwner = true,
                description = "Default Dialer role is required in both Standard and DO"
            ),
            RequirementTestCase(
                permId = "perm_dnd_access",
                isMissingInStandard = true,
                isMissingInDeviceOwner = false,
                description = "DND access is required in Standard, but excluded in DO"
            ),
            RequirementTestCase(
                permId = "perm_system_overlay",
                isMissingInStandard = true,
                isMissingInDeviceOwner = false,
                description = "System overlay is required in Standard, but excluded in DO"
            ),
            RequirementTestCase(
                permId = "perm_device_admin",
                isMissingInStandard = true,
                isMissingInDeviceOwner = false,
                description = "Device admin prompt is required in Standard, but excluded in DO"
            ),
            // Feature permissions
            RequirementTestCase(
                permId = "perm_read_contacts",
                isMissingInStandard = true,
                isMissingInDeviceOwner = false,
                description = "Runtime permissions are required in Standard, but auto-granted/excluded in DO"
            ),
            RequirementTestCase(
                permId = "perm_call_phone",
                isMissingInStandard = true,
                isMissingInDeviceOwner = false,
                description = "Runtime call phone is required in Standard, but auto-granted/excluded in DO"
            ),
            RequirementTestCase(
                permId = "perm_camera",
                isMissingInStandard = true,
                isMissingInDeviceOwner = false,
                description = "Runtime camera is required in Standard, but auto-granted/excluded in DO"
            ),
            RequirementTestCase(
                permId = "perm_battery_optimization",
                isMissingInStandard = true,
                isMissingInDeviceOwner = true,
                description = "Battery optimization special access is required in both Standard and DO"
            ),
            RequirementTestCase(
                permId = "perm_oem_autostart",
                isMissingInStandard = true,
                isMissingInDeviceOwner = true,
                description = "OEM autostart permission is required in both Standard and DO"
            ),
            RequirementTestCase(
                permId = "perm_call_screening",
                isMissingInStandard = true,
                isMissingInDeviceOwner = true,
                description = "Call screening role is required in both Standard and DO"
            ),
            RequirementTestCase(
                permId = "perm_notification_listener",
                isMissingInStandard = true,
                isMissingInDeviceOwner = true,
                description = "Notification listener is required in both Standard and DO"
            )
        )

        for (tc in testCases) {
            val baseState = when (tc.permId) {
                "default_home" -> state(home = false)
                "perm_default_dialer" -> state(dialer = false)
                "perm_dnd_access" -> state(dnd = false)
                "perm_system_overlay" -> state(overlay = false)
                "perm_device_admin" -> state(admin = false)
                else -> state()
            }
            val missingFeatureMap = if (tc.permId.startsWith("perm_") && tc.permId !in listOf("perm_default_dialer", "perm_dnd_access", "perm_system_overlay", "perm_device_admin")) {
                mapOf("feature_test" to listOf(tc.permId))
            } else {
                emptyMap()
            }

            // Standard (Non-DO)
            val standardStatus = SetupRequirements.evaluate(
                state = baseState,
                capabilities = DeviceCapabilities.of(isDeviceOwner = false),
                missingFeaturePermissions = missingFeatureMap,
                // Mode differences, not distribution ones: the play build drops the admin (T-214).
                deviceAdminRequired = true
            )
            val standardIds = standardStatus.missingItems.map { it.id }
            com.google.common.truth.Truth.assertWithMessage("Standard mode for ${tc.permId} (${tc.description})")
                .that(standardIds.contains(tc.permId))
                .isEqualTo(tc.isMissingInStandard)

            // Device Owner (DO)
            val doStatus = SetupRequirements.evaluate(
                state = baseState,
                capabilities = DeviceCapabilities.of(isDeviceOwner = true),
                missingFeaturePermissions = missingFeatureMap,
                // Mode differences, not distribution ones: the play build drops the admin (T-214).
                deviceAdminRequired = true
            )
            val doIds = doStatus.missingItems.map { it.id }
            com.google.common.truth.Truth.assertWithMessage("Device Owner mode for ${tc.permId} (${tc.description})")
                .that(doIds.contains(tc.permId))
                .isEqualTo(tc.isMissingInDeviceOwner)
        }
    }
}
