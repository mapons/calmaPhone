package org.calmaphone.app.core.policy

/**
 * Capabilities enabled by the device depending on provisioning state.
 *
 * Implements graceful degradation architecture without Android SDK dependencies,
 * allowing pure domain unit testing.
 */
enum class Capability {
    /** Lock Task mode without confirmation dialog (`setLockTaskPackages` + `startLockTask`). */
    SILENT_KIOSK,

    /** Kernel-level status bar disable (`setStatusBarDisabled`). */
    STATUS_BAR_BLOCK,

    /** Silent runtime permission grant (`setPermissionGrantState`). */
    AUTO_GRANT_PERMISSIONS,

    /** Suspend distracting OEM applications (`setPackagesSuspended`). */
    SUSPEND_PACKAGES,

    /** Permanently set default launcher without prompt (`addPersistentPreferredActivity`). */
    PERSISTENT_HOME,

    /** DPM user restrictions (volume adjustment, airplane mode, USB transfer, etc.). */
    USER_RESTRICTIONS,

    /** Remote wipe and system OTA update window policies. */
    DEVICE_LIFECYCLE
}

/** Provisioning mode. */
enum class DeviceMode { DEVICE_OWNER, STANDARD }

data class DeviceCapabilities(
    val mode: DeviceMode,
    val granted: Set<Capability>
) {
    fun supports(capability: Capability): Boolean = capability in granted

    val isDeviceOwner: Boolean get() = mode == DeviceMode.DEVICE_OWNER

    companion object {
        /**
         * Outside Device Owner mode, DPM management capabilities are unavailable.
         * Standard mode relies on standard runtime permissions, screen pinning, and overlay guard.
         */
        fun of(isDeviceOwner: Boolean): DeviceCapabilities = if (isDeviceOwner) {
            DeviceCapabilities(DeviceMode.DEVICE_OWNER, Capability.entries.toSet())
        } else {
            DeviceCapabilities(DeviceMode.STANDARD, emptySet())
        }
    }
}
