package org.calmaphone.app.core.policy

import org.calmaphone.app.R

/**
 * Requirements evaluating whether the device is properly configured.
 *
 * Unifies setup validation across setup wizard, first config wizard, and admin settings.
 * Adapts requirements based on Device Owner capabilities (e.g. auto-granted permissions
 * or persistent home policy do not require caregiver prompts).
 */
enum class Requirement {
    CORE_PERMISSIONS,
    DEFAULT_DIALER,
    DEFAULT_HOME,
    DND_ACCESS,
    OVERLAY,
    DEVICE_ADMIN
}

/**
 * Granular requirement item with localized title and description for UI rendering.
 */
data class SetupRequirementItem(
    val id: String,
    val titleRes: Int,
    val descriptionRes: Int = 0,
    val isBase: Boolean = false,
    val featureId: String? = null
)

data class SetupStatus(
    val missing: List<Requirement>,
    val capabilities: DeviceCapabilities,
    val missingItems: List<SetupRequirementItem> = emptyList()
) {
    val allRequiredGranted: Boolean get() = missing.isEmpty() && missingItems.isEmpty()
    fun isMissing(requirement: Requirement): Boolean = requirement in missing
}

/**
 * Observed system state decoupled from Android Context queries,
 * enabling pure JUnit testing without instrumentation.
 */
data class ObservedState(
    val corePermissionsGranted: Boolean = true,
    val isDefaultDialer: Boolean = true,
    val isDefaultHome: Boolean = true,
    val isDndGranted: Boolean = true,
    val isOverlayGranted: Boolean = true,
    val isDeviceAdmin: Boolean = true,
    val missingFeaturePermissions: Map<String, List<String>> = emptyMap()
)

object SetupRequirements {

    private val DO_EXCLUDED_PERMISSIONS = setOf(
        "perm_dnd_access",
        "perm_system_overlay",
        "perm_device_admin"
    )

    private val RUNTIME_PERMISSIONS = setOf(
        "perm_call_phone",
        "perm_read_contacts",
        "perm_write_contacts",
        "perm_read_call_log",
        "perm_read_phone_state",
        "perm_answer_calls",
        "perm_camera",
        "perm_record_audio",
        "perm_sms_receive",
        "perm_sms_read",
        "perm_post_notifications",
        "perm_write_storage",
        "perm_media_images"
    )

    fun getPermissionTitleRes(permId: String): Int = when (permId) {
        "perm_call_phone" -> R.string.cat_perm_perm_call_phone_title
        "perm_read_contacts" -> R.string.cat_perm_perm_read_contacts_title
        "perm_write_contacts" -> R.string.cat_perm_perm_write_contacts_title
        "perm_read_call_log" -> R.string.cat_perm_perm_read_call_log_title
        "perm_read_phone_state" -> R.string.cat_perm_perm_read_phone_state_title
        "perm_answer_calls" -> R.string.cat_perm_perm_answer_calls_title
        "perm_default_dialer" -> R.string.cat_perm_perm_default_dialer_title
        "perm_call_screening" -> R.string.cat_perm_perm_call_screening_title
        "perm_dnd_access" -> R.string.cat_perm_perm_dnd_access_title
        "perm_system_overlay" -> R.string.cat_perm_perm_system_overlay_title
        "perm_camera" -> R.string.cat_perm_perm_camera_title
        "perm_record_audio" -> R.string.cat_perm_perm_record_audio_title
        "perm_sms_receive" -> R.string.cat_perm_perm_sms_receive_title
        "perm_sms_read" -> R.string.cat_perm_perm_sms_read_title
        "perm_post_notifications" -> R.string.cat_perm_perm_post_notifications_title
        "perm_full_screen_intent" -> R.string.cat_perm_perm_full_screen_intent_title
        "perm_write_storage" -> R.string.cat_perm_perm_write_storage_title
        "perm_media_images" -> R.string.cat_perm_perm_media_images_title
        "perm_device_admin" -> R.string.cat_perm_perm_device_admin_title
        "perm_oem_autostart" -> R.string.cat_perm_perm_oem_autostart_title
        "perm_notification_listener" -> R.string.cat_perm_perm_notification_listener_title
        "perm_battery_optimization" -> R.string.cat_perm_perm_battery_optimization_title
        "perm_xiaomi_background_start" -> R.string.cat_perm_perm_xiaomi_background_start_title
        "perm_xiaomi_lockscreen" -> R.string.cat_perm_perm_xiaomi_lockscreen_title
        else -> 0
    }

    fun getPermissionDescriptionRes(permId: String): Int = when (permId) {
        "perm_call_phone" -> R.string.cat_perm_perm_call_phone_description
        "perm_read_contacts" -> R.string.cat_perm_perm_read_contacts_description
        "perm_write_contacts" -> R.string.cat_perm_perm_write_contacts_description
        "perm_read_call_log" -> R.string.cat_perm_perm_read_call_log_description
        "perm_read_phone_state" -> R.string.cat_perm_perm_read_phone_state_description
        "perm_answer_calls" -> R.string.cat_perm_perm_answer_calls_description
        "perm_default_dialer" -> R.string.cat_perm_perm_default_dialer_description
        "perm_call_screening" -> R.string.cat_perm_perm_call_screening_description
        "perm_dnd_access" -> R.string.cat_perm_perm_dnd_access_description
        "perm_system_overlay" -> R.string.cat_perm_perm_system_overlay_description
        "perm_camera" -> R.string.cat_perm_perm_camera_description
        "perm_record_audio" -> R.string.cat_perm_perm_record_audio_description
        "perm_sms_receive" -> R.string.cat_perm_perm_sms_receive_description
        "perm_sms_read" -> R.string.cat_perm_perm_sms_read_description
        "perm_post_notifications" -> R.string.cat_perm_perm_post_notifications_description
        "perm_full_screen_intent" -> R.string.cat_perm_perm_full_screen_intent_description
        "perm_write_storage" -> R.string.cat_perm_perm_write_storage_description
        "perm_media_images" -> R.string.cat_perm_perm_media_images_description
        "perm_device_admin" -> R.string.cat_perm_perm_device_admin_description
        "perm_oem_autostart" -> R.string.cat_perm_perm_oem_autostart_description
        "perm_notification_listener" -> R.string.cat_perm_perm_notification_listener_description
        "perm_battery_optimization" -> R.string.cat_perm_perm_battery_optimization_description
        "perm_xiaomi_background_start" -> R.string.cat_perm_perm_xiaomi_background_start_description
        "perm_xiaomi_lockscreen" -> R.string.cat_perm_perm_xiaomi_lockscreen_description
        else -> 0
    }

    /**
     * @param deviceAdminRequired whether a standard-mode phone must activate device admin as a
     * base requirement; false in the `play` build ([Distribution.UNINSTALL_PROTECTION_OFFERED]).
     * A feature that declares `perm_device_admin` still asks for it through its own permissions.
     */
    fun evaluate(
        state: ObservedState,
        capabilities: DeviceCapabilities,
        missingFeaturePermissions: Map<String, List<String>> = state.missingFeaturePermissions,
        permissionResolver: ((String) -> SetupRequirementItem?)? = null,
        deviceAdminRequired: Boolean = Distribution.UNINSTALL_PROTECTION_OFFERED
    ): SetupStatus {
        val missing = mutableListOf<Requirement>()
        val missingItems = mutableListOf<SetupRequirementItem>()

        // 1. Base requirements: Default Home (applies to both Standard and DO)
        if (!state.isDefaultHome) {
            missing.add(Requirement.DEFAULT_HOME)
            missingItems.add(
                SetupRequirementItem(
                    id = "default_home",
                    titleRes = R.string.requirement_default_home,
                    descriptionRes = R.string.wizard_home_step_desc,
                    isBase = true
                )
            )
        }

        // 2. Base requirements: Default Dialer (applies to both Standard and DO)
        if (!state.isDefaultDialer) {
            missing.add(Requirement.DEFAULT_DIALER)
            missingItems.add(
                SetupRequirementItem(
                    id = "perm_default_dialer",
                    titleRes = R.string.requirement_default_dialer,
                    descriptionRes = R.string.cat_perm_perm_default_dialer_description,
                    isBase = true
                )
            )
        }

        // 3. Base requirements: Standard mode only (excluded in DO)
        if (!capabilities.isDeviceOwner) {
            if (!state.isDndGranted) {
                missing.add(Requirement.DND_ACCESS)
                missingItems.add(
                    SetupRequirementItem(
                        id = "perm_dnd_access",
                        titleRes = R.string.requirement_dnd_access,
                        descriptionRes = R.string.cat_perm_perm_dnd_access_description,
                        isBase = true
                    )
                )
            }
            if (!state.isOverlayGranted) {
                missing.add(Requirement.OVERLAY)
                missingItems.add(
                    SetupRequirementItem(
                        id = "perm_system_overlay",
                        titleRes = R.string.requirement_overlay,
                        descriptionRes = R.string.cat_perm_perm_system_overlay_description,
                        isBase = true
                    )
                )
            }
            if (deviceAdminRequired && !state.isDeviceAdmin) {
                missing.add(Requirement.DEVICE_ADMIN)
                missingItems.add(
                    SetupRequirementItem(
                        id = "perm_device_admin",
                        titleRes = R.string.requirement_device_admin,
                        descriptionRes = R.string.cat_perm_perm_device_admin_description,
                        isBase = true
                    )
                )
            }
        }

        // 4. Feature requirements from enabled features
        val seenPermIds = missingItems.map { it.id }.toMutableSet()
        var hasMissingRuntime = false

        for ((featureId, perms) in missingFeaturePermissions) {
            // T-308: the padlock exists only in Device Owner. A standard phone uses Android's own
            // lock, so the padlock's permissions are never asked for there, whatever the stored
            // (default-on) preference says.
            if (featureId == LockScreenPolicy.FEATURE_ID && !LockScreenPolicy.isAvailable(capabilities.isDeviceOwner)) {
                continue
            }
            for (permId in perms) {
                // In DO mode:
                // - DO excludes DND, overlay, and device admin
                // - DO auto-grants runtime permissions
                if (capabilities.isDeviceOwner) {
                    if (permId in DO_EXCLUDED_PERMISSIONS || permId in RUNTIME_PERMISSIONS) {
                        continue
                    }
                }

                if (permId in seenPermIds) continue
                seenPermIds.add(permId)

                if (permId in RUNTIME_PERMISSIONS) {
                    hasMissingRuntime = true
                }

                val titleRes = getPermissionTitleRes(permId)
                val descRes = getPermissionDescriptionRes(permId)
                val item = if (titleRes != 0) {
                    SetupRequirementItem(
                        id = permId,
                        titleRes = titleRes,
                        descriptionRes = descRes,
                        isBase = false,
                        featureId = featureId
                    )
                } else {
                    permissionResolver?.invoke(permId) ?: SetupRequirementItem(
                        id = permId,
                        titleRes = R.string.requirement_core_permissions,
                        isBase = false,
                        featureId = featureId
                    )
                }
                missingItems.add(item)
            }
        }

        if (hasMissingRuntime && Requirement.CORE_PERMISSIONS !in missing) {
            missing.add(Requirement.CORE_PERMISSIONS)
        }

        // Backward compatibility: when missingFeaturePermissions is empty, evaluate corePermissionsGranted
        if (missingFeaturePermissions.isEmpty() && !capabilities.supports(Capability.AUTO_GRANT_PERMISSIONS) && !state.corePermissionsGranted) {
            if (Requirement.CORE_PERMISSIONS !in missing) {
                missing.add(Requirement.CORE_PERMISSIONS)
            }
            if (missingItems.none { it.id == "core_permissions" }) {
                missingItems.add(
                    SetupRequirementItem(
                        id = "core_permissions",
                        titleRes = R.string.requirement_core_permissions,
                        isBase = true
                    )
                )
            }
        }

        return SetupStatus(missing, capabilities, missingItems)
    }
}
