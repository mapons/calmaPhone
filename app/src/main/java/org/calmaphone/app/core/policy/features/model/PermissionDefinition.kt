package org.calmaphone.app.core.policy.features.model

import java.util.Locale

/**
 * Permission type based on Android API category and required granting flow.
 */
enum class PermissionType {
    RUNTIME,         // Requested via ContextCompat / ActivityResultContracts.RequestMultiplePermissions
    SPECIAL_ACCESS,  // Special system settings (DND, OVERLAY, DEVICE_ADMIN)
    ROLE,            // System role request via RoleManager / Telecom (DIALER, SMS, HOME)
    VENDOR_OEM       // OEM vendor settings screen (Autostart, battery management)
}

/**
 * Subtype for special system access permissions.
 */
enum class SpecialAccessType {
    NONE,
    NOTIFICATION_POLICY,
    SYSTEM_ALERT_WINDOW,
    DEVICE_ADMIN,
    NOTIFICATION_LISTENER,
    BATTERY_OPTIMIZATION,

    /**
     * N-02: Android 14 turned the full-screen intent into a revocable special access. Without it
     * an incoming call is demoted to a passive notification that does not wake the screen, so the
     * phone rings in the senior's hand and the screen stays black.
     */
    FULL_SCREEN_INTENT
}

/**
 * UI presentation metadata for a permission.
 */
data class PermissionUx(
    val title: String,
    val description: String,
    val icon: String,
    val titleRes: String? = null,
    val descriptionRes: String? = null,
    val fallbackTitle: String = title,
    val fallbackDescription: String = description
)

/**
 * Declarative definition of a permission required by the system or specific features.
 */
data class PermissionDefinition(
    val id: String,
    val type: PermissionType,
    val manifestPermission: String? = null,
    val fallbackManifestPermission: String? = null,
    val roleName: String? = null,
    val specialType: SpecialAccessType = SpecialAccessType.NONE,
    val vendor: String? = null,
    val minSdk: Int = 23,
    val maxSdk: Int = 999,
    val ux: PermissionUx
) {
    /**
     * Resolves the appropriate manifest permission depending on device SDK level.
     */
    fun resolveManifestPermission(sdkInt: Int): String? {
        if (sdkInt > maxSdk) return null
        if (sdkInt < minSdk) return fallbackManifestPermission
        return manifestPermission
    }



    /**
     * Determines whether this permission applies to the specified device manufacturer/vendor.
     */
    fun appliesToVendor(vendorName: String): Boolean {
        if (vendor.isNullOrBlank()) return true
        val target = vendorName.lowercase(Locale.ROOT)
        return vendor.split(",").any { target.contains(it.trim().lowercase(Locale.ROOT)) }
    }
}
