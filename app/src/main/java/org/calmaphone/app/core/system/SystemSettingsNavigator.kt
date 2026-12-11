package org.calmaphone.app.core.system

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log
import org.calmaphone.app.core.admin.KioskGate
import org.calmaphone.app.core.policy.ManufacturerHelper

/**
 * Centralized navigator for system settings, permissions, default application selectors,
 * and OEM-specific configuration pages.
 *
 * Automatically handles:
 * - Activity unwrapping from ContextWrapper chains
 * - Pausing KioskGate so that system dialogs and settings are not blocked by LockTask
 * - Safe fallbacks across Android versions and OEM skins
 * - Intent flag management (FLAG_ACTIVITY_NEW_TASK when needed)
 */
object SystemSettingsNavigator {

    private const val TAG = "SystemSettingsNav"

    /**
     * Unwraps a Context to find the hosting Activity, if present.
     */
    fun findActivity(context: Context): Activity? {
        var current = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    /**
     * Releases Kiosk / LockTask mode so that external system activities can be displayed.
     */
    fun prepareForSystemScreen(context: Context) {
        val activity = findActivity(context)
        if (activity != null) {
            KioskGate.releaseForSystemScreen(activity)
        }
    }

    /**
     * Safely executes an intent, releasing KioskGate and ensuring valid Context flags.
     */
    fun safeStartIntent(context: Context, intent: Intent): Boolean {
        prepareForSystemScreen(context)
        val activity = findActivity(context)
        val targetContext = activity ?: context
        if (activity == null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            targetContext.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start intent: ${intent.action}", e)
            false
        }
    }

    /**
     * Attempts to start intents in sequential order until one succeeds.
     */
    fun safeStartAnyIntent(context: Context, intents: List<Intent>): Boolean {
        for (intent in intents) {
            if (safeStartIntent(context, intent)) {
                return true
            }
        }
        return false
    }

    // =============================================================================================
    // HOME APP / LAUNCHER
    // =============================================================================================

    /**
     * Opens the system launcher selection screen allowing the user to pick an alternate home app.
     * Note: Does NOT request ROLE_HOME via RoleManager, because RoleManager returns silently
     * if this app already holds the role.
     */
    fun openChooseHomeApp(context: Context): Boolean {
        val candidateIntents = listOf(
            Intent(Settings.ACTION_HOME_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent("com.android.settings.Settings\$AdvancedAppsActivity").apply {
                setPackage("com.android.settings")
            },
            Intent(Settings.ACTION_SETTINGS)
        )
        return safeStartAnyIntent(context, candidateIntents)
    }

    /**
     * Returns the appropriate intent to set this app as default launcher (for ActivityResultLauncher).
     */
    fun getSetDefaultHomeAppIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager?.isRoleAvailable(RoleManager.ROLE_HOME) == true &&
                !roleManager.isRoleHeld(RoleManager.ROLE_HOME)
            ) {
                return roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME)
            }
        }
        return Intent(Settings.ACTION_HOME_SETTINGS)
    }

    // =============================================================================================
    // APP DETAILS & PERMISSIONS
    // =============================================================================================

    /**
     * Opens the system App Info / Details screen (permissions, storage, battery, notifications).
     */
    fun openAppDetails(context: Context, packageName: String = context.packageName): Boolean {
        val candidateIntents = listOf(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            },
            Intent(Settings.ACTION_SETTINGS)
        )
        return safeStartAnyIntent(context, candidateIntents)
    }

    // =============================================================================================
    // NOTIFICATION LISTENER ACCESS
    // =============================================================================================

    /**
     * Opens the Notification Listener access settings screen.
     *
     * T-214 (P-12): on Android 11+ straight to Calma's own switch. The list of every listener on
     * the phone left the caregiver to find Calma in it, then open it, then flip it.
     */
    fun openNotificationAccess(context: Context): Boolean {
        val candidateIntents = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ownNotificationListener(context)?.let { component ->
                    add(
                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
                    )
                }
            }
            add(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            add(Intent(Settings.ACTION_SETTINGS))
        }
        return safeStartAnyIntent(context, candidateIntents)
    }

    /** The app's notification listener as declared in its manifest, or null if it declares none. */
    fun ownNotificationListener(context: Context): ComponentName? = try {
        val query = Intent(NotificationListenerService.SERVICE_INTERFACE).setPackage(context.packageName)
        context.packageManager.queryIntentServices(query, 0).firstOrNull()?.serviceInfo
            ?.let { ComponentName(it.packageName, it.name) }
    } catch (e: Exception) {
        Log.w(TAG, "Could not resolve the app's notification listener", e)
        null
    }

    // =============================================================================================
    // DO NOT DISTURB (DND) / NOTIFICATION POLICY
    // =============================================================================================

    /**
     * Opens the Do Not Disturb (Notification Policy) access settings screen.
     */
    fun openDndAccess(context: Context): Boolean {
        val candidateIntents = listOf(
            Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
            Intent(Settings.ACTION_SOUND_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        return safeStartAnyIntent(context, candidateIntents)
    }

    // =============================================================================================
    // OVERLAY / DRAW OVER OTHER APPS
    // =============================================================================================

    /**
     * Opens the Manage Overlay / Draw Over Other Apps permission settings screen.
     */
    fun openOverlaySettings(context: Context, packageName: String = context.packageName): Boolean {
        val candidateIntents = listOf(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                data = Uri.parse("package:$packageName")
            },
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            },
            Intent(Settings.ACTION_SETTINGS)
        )
        return safeStartAnyIntent(context, candidateIntents)
    }

    // =============================================================================================
    // BATTERY OPTIMIZATIONS
    // =============================================================================================

    /**
     * Opens the battery optimisation list, or the OEM's own power manager.
     *
     * A-05: the direct ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS prompt was removed. It needs
     * the REQUEST_IGNORE_BATTERY_OPTIMIZATIONS permission, which was never declared -- so the
     * intent always fell through to the next candidate and bought nothing -- and it is a Play
     * policy-restricted permission this product does not qualify for. `TODO.md` already
     * concluded the exemption is unnecessary: the launcher is the HOME app and is not subject to
     * standby the way a background app is.
     *
     * What still helps on Xiaomi, Huawei and friends is their own power manager, which ignores
     * the AOSP exemption anyway, so the OEM path stays.
     */
    fun openBatteryOptimizationSettings(context: Context, packageName: String = context.packageName): Boolean {
        if (safeStartAnyIntent(context, listOf(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)))) {
            return true
        }

        if (ManufacturerHelper.openOemBatterySaver(context)) {
            return true
        }

        return openAppDetails(context, packageName)
    }

    /**
     * Opens Android 14's "full screen notifications" special-access screen for this app.
     *
     * N-02: from API 34 the full-screen intent is revocable, and without it an incoming call is
     * demoted to a passive notification that does not wake the screen -- the phone rings and the
     * screen stays black.
     */
    fun openFullScreenIntentSettings(context: Context, packageName: String = context.packageName): Boolean {
        val candidates = mutableListOf<Intent>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            candidates.add(
                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                    data = Uri.parse("package:$packageName")
                }
            )
        }
        if (safeStartAnyIntent(context, candidates)) return true
        return openAppDetails(context, packageName)
    }

    // =============================================================================================
    // DEVICE ADMIN / SECURITY
    // =============================================================================================

    /**
     * Opens the Device Admin activation prompt or Security Settings.
     */
    fun openDeviceAdminPromptOrSettings(
        context: Context,
        adminComponent: ComponentName? = null,
        explanation: String = "Required for screen lock and management."
    ): Boolean {
        val candidateIntents = mutableListOf<Intent>()

        if (adminComponent != null) {
            candidateIntents.add(
                Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                    putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
                    putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, explanation)
                }
            )
        }

        candidateIntents.add(Intent(Settings.ACTION_SECURITY_SETTINGS))
        candidateIntents.add(Intent(Settings.ACTION_SETTINGS))

        return safeStartAnyIntent(context, candidateIntents)
    }

    // =============================================================================================
    // SOUND SETTINGS
    // =============================================================================================

    // =============================================================================================
    // DEFAULT APPS (PHONE, SMS, BROWSER, ETC.)
    // =============================================================================================

    /**
     * Opens system Default Apps management settings.
     */
    fun openDefaultAppsSettings(context: Context): Boolean {
        val candidateIntents = listOf(
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        return safeStartAnyIntent(context, candidateIntents)
    }

    /**
     * Alias for opening Default Apps settings to configure the default dialer.
     */
    fun openDefaultDialerSettings(context: Context): Boolean = openDefaultAppsSettings(context)

    // =============================================================================================
    // GENERAL SETTINGS
    // =============================================================================================

}
