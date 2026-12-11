package org.calmaphone.app.core.policy.features

import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.app.role.RoleManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.provider.Telephony
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver
import org.calmaphone.app.core.policy.ManufacturerHelper
import org.calmaphone.app.core.policy.features.model.PermissionDefinition
import org.calmaphone.app.core.policy.features.model.PermissionType
import org.calmaphone.app.core.policy.features.model.SpecialAccessType
import org.calmaphone.app.core.telephony.CallScreeningHelper
import org.calmaphone.app.core.telephony.CalmaInCallService

/**
 * Unified evaluator for Android system permissions, special access, roles, and OEM settings.
 * Evaluates whether a declarative permission is satisfied in real time.
 */
class SystemPermissionEvaluator(
    private val context: Context,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
    private val isDeviceOwner: Boolean = (context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager)?.isDeviceOwnerApp(context.packageName) == true
) {
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    private val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
    private val activityManager =
        context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager

    /**
     * Whether this device can grant [permission] at all (X-13).
     *
     * Distinct from "not granted". A permission that is merely missing is one the caregiver can go
     * and grant; a permission the device does not implement is one they will hunt for and never
     * find. Android Go builds -- `isLowRamDevice` -- drop notification listener support entirely,
     * so `NotificationListenerService` never binds and the settings screen offers no toggle for
     * it. Calma WA's automatic hang-up and unread counts simply did not work, with nothing on
     * screen to say why, and the permission step told the caregiver to enable something that
     * cannot be enabled.
     */
    fun isPermissionAvailable(permission: PermissionDefinition): Boolean =
        when (permission.specialType) {
            SpecialAccessType.NOTIFICATION_LISTENER -> !isLowRamDevice()
            else -> true
        }

    /** Android Go and other low-memory builds. */
    fun isLowRamDevice(): Boolean = activityManager?.isLowRamDevice == true

    /**
     * RB-13: whether the notification listener service is actually connected and receiving events.
     * Distinct from [isPermissionGranted], which only checks if the user enabled the toggle in settings.
     */
    fun isNotificationListenerConnected(): Boolean =
        org.calmaphone.app.core.notifications.GlobalNotificationListenerService.isConnected

    /**
     * Evaluates whether the permission definition is satisfied on this device.
     * @param acknowledgedOemPerms Set of OEM permission IDs that have been explicitly confirmed.
     */
    fun isPermissionGranted(
        permission: PermissionDefinition,
        acknowledgedOemPerms: Set<String> = emptySet()
    ): Boolean {
        // If the permission does not apply to this SDK level, treat as satisfied/not applicable
        if (sdkInt > permission.maxSdk) {
            return true
        }
        if (sdkInt < permission.minSdk && permission.fallbackManifestPermission == null) {
            return true
        }

        return when (permission.type) {
            PermissionType.RUNTIME -> {
                val manifestPerm = permission.resolveManifestPermission(sdkInt) ?: return true
                try {
                    ContextCompat.checkSelfPermission(context, manifestPerm) == PackageManager.PERMISSION_GRANTED
                } catch (e: Exception) {
                    false
                }
            }

            PermissionType.SPECIAL_ACCESS -> {
                when (permission.specialType) {
                    SpecialAccessType.NOTIFICATION_POLICY -> {
                        if (isDeviceOwner) {
                            true
                        } else if (sdkInt >= Build.VERSION_CODES.M) {
                            notificationManager?.isNotificationPolicyAccessGranted == true
                        } else {
                            true
                        }
                    }

                    SpecialAccessType.SYSTEM_ALERT_WINDOW -> {
                        if (isDeviceOwner) {
                            true
                        } else if (sdkInt >= Build.VERSION_CODES.M) {
                            Settings.canDrawOverlays(context)
                        } else {
                            true
                        }
                    }

                    SpecialAccessType.DEVICE_ADMIN -> {
                        if (isDeviceOwner) {
                            true
                        } else {
                            val adminComponent = LauncherDeviceAdminReceiver.getComponentName(context)
                            dpm?.isAdminActive(adminComponent) == true
                        }
                    }

                    SpecialAccessType.NOTIFICATION_LISTENER -> {
                        // X-13: on a device that cannot offer this, reporting "not granted"
                        // forever sends the caregiver to a settings screen with no such toggle.
                        // Reported as satisfied so it stops gating the feature, and surfaced as
                        // unavailable by isPermissionAvailable so the UI can say what is really
                        // going on.
                        if (isLowRamDevice()) {
                            true
                        } else {
                            NotificationManagerCompat.getEnabledListenerPackages(context)
                                .contains(context.packageName)
                        }
                    }

                    SpecialAccessType.BATTERY_OPTIMIZATION -> {
                        if (sdkInt >= Build.VERSION_CODES.M) {
                            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
                            powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
                        } else {
                            true
                        }
                    }

                    SpecialAccessType.FULL_SCREEN_INTENT -> {
                        // N-02: revocable from Android 14 on; implicitly held before that.
                        //
                        // Both checks are required, and for different reasons. `sdkInt` is the
                        // injected level the catalog is being evaluated against, so a test can
                        // ask "what would Android 14 say"; Build.VERSION.SDK_INT is the level
                        // this code is actually running on, and calling an API 34 method below
                        // that would throw NoSuchMethodError. Guarding on the injected value
                        // alone is what lint caught here.
                        if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                        ) {
                            notificationManager?.canUseFullScreenIntent() == true
                        } else {
                            true
                        }
                    }

                    SpecialAccessType.NONE -> true
                }
            }

            PermissionType.ROLE -> {
                val roleName = permission.roleName ?: return true
                when {
                    roleName == "android.app.role.DIALER" -> {
                        CalmaInCallService.isDefaultDialer(context)
                    }
                    roleName == "android.app.role.SMS" -> {
                        Telephony.Sms.getDefaultSmsPackage(context) == context.packageName
                    }
                    roleName == "android.app.role.CALL_SCREENING" -> {
                        CallScreeningHelper.isCallScreeningRoleHeld(context)
                    }
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                        val roleManager = context.getSystemService(RoleManager::class.java)
                        roleManager?.isRoleHeld(roleName) == true
                    }
                    else -> true
                }
            }

            PermissionType.VENDOR_OEM -> {
                val manufacturer = Build.MANUFACTURER
                if (!permission.appliesToVendor(manufacturer)) {
                    // Not applicable to this vendor: automatically satisfied
                    true
                } else if (permission.id == "perm_xiaomi_lockscreen") {
                    ManufacturerHelper.xiaomiShowOnLockScreenState(context) ?: (permission.id in acknowledgedOemPerms)
                } else if (permission.id == "perm_xiaomi_background_start") {
                    // X-07: readable through the same private AppOp, so the caregiver is told
                    // rather than being asked to confirm something unverifiable.
                    // A-05: a readable op wins; the caregiver's confirmation only counts when it is not.
                    ManufacturerHelper.xiaomiBackgroundStartState(context) ?: (permission.id in acknowledgedOemPerms)
                } else if (!ManufacturerHelper.needsAutostart()) {
                    true
                } else {
                    // OEM layers do not offer an API to query autostart status; check user acknowledgement
                    permission.id in acknowledgedOemPerms
                }
            }
        }
    }
}
