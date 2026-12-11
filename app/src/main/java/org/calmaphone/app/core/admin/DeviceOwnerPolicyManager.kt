package org.calmaphone.app.core.admin

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.app.admin.SystemUpdatePolicy
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import org.calmaphone.app.MainActivity
import org.calmaphone.app.core.contracts.IDevicePolicyController
import org.calmaphone.app.core.policy.PermissionCatalog
import org.calmaphone.app.core.system.SystemSettingsNavigator

open class DeviceOwnerPolicyManager(
    private val context: Context,
    private val customDpm: DevicePolicyManager? = null,
    /**
     * K-02: the pause flag is SHARED with [org.calmaphone.app.core.policy.lock.ILockTaskController]
     * rather than duplicated. The default keeps standalone construction (tests, the QR
     * provisioning receiver) working; the container passes the one instance everything uses.
     */
    private val pauseState: org.calmaphone.app.core.policy.lock.LockTaskPauseState =
        org.calmaphone.app.core.policy.lock.LockTaskPauseState(),
    private val allowedPackagesProvider: (() -> List<String>)? = null,
    /**
     * T-308: the caregiver's lock type, read when the keyguard policy is applied or re-asserted.
     * True is the Calma padlock (Android's keyguard disabled), false is Android's own lock (keyguard
     * enabled). The default reads the setting from the container exactly as
     * [configureFactoryResetProtection] reads the fleet account, so standalone constructions (the
     * QR provisioning receiver, tests) keep working; the container passes its own store.
     */
    private val padlockEnabledProvider: () -> Boolean = { storedPadlockChoice(context) }
) : IDevicePolicyController {

    private val dpm: DevicePolicyManager?
        get() = customDpm ?: (context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager)

    @Volatile
    private var accountModificationTemporarilyAllowed: Boolean = false

    val adminComponent = ComponentName(context, LauncherDeviceAdminReceiver::class.java)
    val launcherComponent = ComponentName(context, MainActivity::class.java)

    override fun isDeviceOwner(): Boolean {
        return try {
            dpm?.isDeviceOwnerApp(context.packageName) == true
        } catch (e: Exception) {
            Log.e(TAG, "Error checking isDeviceOwner", e)
            false
        }
    }

    override fun isDeviceAdmin(): Boolean {
        return try {
            dpm?.isAdminActive(adminComponent) == true
        } catch (e: Exception) {
            Log.e(TAG, "Error checking isDeviceAdmin", e)
            false
        }
    }

    fun applyInitialProvisioningPolicies(frpAccountOverride: String? = null): List<String> {
        val failures = mutableListOf<String>()
        if (!isDeviceOwner()) {
            Log.w(TAG, "Cannot apply initial provisioning policies: Not Device Owner")
            return listOf("not_device_owner")
        }

        Log.i(TAG, "Applying initial Device Owner policies...")
        try {
            dpm?.clearUserRestriction(adminComponent, UserManager.DISALLOW_APPS_CONTROL)
        } catch (e: Exception) {
            Log.w(TAG, "Could not clear DISALLOW_APPS_CONTROL", e)
        }
        try {
            setAsDefaultLauncher()
        } catch (e: Exception) {
            Log.e(TAG, "Error setting default launcher", e)
            failures.add("default_launcher")
        }
        try {
            grantRuntimePermissions()
        } catch (e: Exception) {
            Log.e(TAG, "Error granting permissions", e)
            failures.add("runtime_permissions")
        }
        try {
            applyUserRestrictions()
        } catch (e: Exception) {
            Log.e(TAG, "Error applying restrictions", e)
            failures.add("user_restrictions")
        }
        try {
            silenceSystemDialogsAndClings()
        } catch (e: Exception) {
            Log.e(TAG, "Error setting immersive confirmations", e)
        }
        try {
            disableAssistantEscapeGestures()
        } catch (e: Exception) {
            Log.w(TAG, "Error disabling assistant escape gestures", e)
        }
        try {
            dpm?.setMasterVolumeMuted(adminComponent, false)
        } catch (e: Exception) {
            Log.w(TAG, "Error unmuting master volume", e)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                dpm?.setBackupServiceEnabled(adminComponent, true)
                Log.i(TAG, "Android backup service enabled for Device Owner recovery")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error enabling backup service", e)
        }
        try {
            setSimToolkitHidden(true)
        } catch (e: Exception) {
            Log.w(TAG, "Error hiding SIM Toolkit package", e)
        }
        try {
            setSystemUpdateWindow(true)
        } catch (e: Exception) {
            Log.e(TAG, "Error setting update window", e)
        }
        try {
            // T-308: the padlock replaces Android's keyguard; Android's lock keeps it. Never both off.
            disableKeyguard(padlockEnabledProvider())
        } catch (e: Exception) {
            Log.e(TAG, "Error applying keyguard policy", e)
            failures.add("disable_keyguard")
        }
        try {
            disableStatusBar(true)
        } catch (e: Exception) {
            Log.e(TAG, "Error disabling status bar", e)
            failures.add("disable_status_bar")
        }
        try {
            dpm?.setScreenCaptureDisabled(adminComponent, true)
            Log.i(TAG, "Screen capture disabled policy applied")
        } catch (e: Exception) {
            Log.w(TAG, "Error setting screenCaptureDisabled", e)
        }
        try {
            configureFactoryResetProtection(frpAccountOverride)
        } catch (e: Exception) {
            Log.w(TAG, "Error configuring Factory Reset Protection policy", e)
        }
        return failures
    }

    override fun applyInitialProvisioningPolicies(): List<String> =
        applyInitialProvisioningPolicies(frpAccountOverride = null)

    private fun configureFactoryResetProtection(accountOverride: String? = null) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val fleetAccount = accountOverride ?: try {
                val app = context.applicationContext as? org.calmaphone.app.core.di.AppContainerProvider
                app?.container?.settingsStore?.now(org.calmaphone.app.core.settings.SettingsCatalog.FLEET_FRP_ACCOUNT)
            } catch (e: Exception) {
                Log.w(TAG, "Could not read fleet FRP account from settings", e)
                null
            }
            if (!fleetAccount.isNullOrBlank()) {
                val policy = android.app.admin.FactoryResetProtectionPolicy.Builder()
                    .setFactoryResetProtectionAccounts(listOf(fleetAccount))
                    .setFactoryResetProtectionEnabled(true)
                    .build()
                dpm?.setFactoryResetProtectionPolicy(adminComponent, policy)
                Log.i(TAG, "Configured FactoryResetProtectionPolicy with fleet account")
            }
        }
    }

    override fun setAsDefaultLauncher() {
        if (!isDeviceOwner()) return

        try {
            val filter = IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addCategory(Intent.CATEGORY_DEFAULT)
            }
            dpm?.clearPackagePersistentPreferredActivities(adminComponent, "com.google.android.apps.nexuslauncher")
            dpm?.clearPackagePersistentPreferredActivities(adminComponent, "com.miui.home")
            dpm?.clearPackagePersistentPreferredActivities(adminComponent, "com.sec.android.app.launcher")
            dpm?.addPersistentPreferredActivity(adminComponent, filter, launcherComponent)

            val dialFilter = IntentFilter(Intent.ACTION_DIAL).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
            }
            dpm?.addPersistentPreferredActivity(adminComponent, dialFilter, launcherComponent)
            Log.i(TAG, "Permanent Home Launcher and Dialer configured successfully.")
        } catch (e: Exception) {
            Log.e(TAG, "Error setting permanent default launcher", e)
        }
    }

    override fun disableStatusBar(disable: Boolean) {
        if (isDeviceOwner()) {
            try {
                dpm?.setStatusBarDisabled(adminComponent, disable)
                Log.d(TAG, "StatusBar disabled state set to: $disable")
            } catch (e: Exception) {
                Log.e(TAG, "Error setting status bar disabled state", e)
            }
        }
    }

    override fun disableKeyguard(disable: Boolean) {
        if (isDeviceOwner()) {
            try {
                dpm?.setKeyguardDisabled(adminComponent, disable)
                Log.d(TAG, "Keyguard disabled state set to: $disable")
            } catch (e: Exception) {
                Log.e(TAG, "Error setting keyguard disabled state", e)
            }
        }
    }

    override fun startLockTaskMode(activity: Activity, allowedPackages: List<String>) {
        if (pauseState.isPaused) {
            Log.d(TAG, "LockTask is currently paused, skipping startLockTaskMode")
            return
        }

        if (!isDeviceOwner()) {
            Log.d(TAG, "Device is not Device Owner. Skipping startLockTask to prevent system pinning dialogs.")
            return
        }

        // Never start Lock Task while system Setup Wizard (OOBE) has not finished:
        // collides with ManagedProvisioning and aborts QR provisioning.
        if (!ProvisioningStateHelper.isUserSetupComplete(context)) {
            Log.i(TAG, "System setup incomplete (OOBE in progress). Postponing startLockTaskMode.")
            return
        }

        try {
            val dynamicPackages = allowedPackagesProvider?.invoke() ?: emptyList()
            val packages = (allowedPackages + dynamicPackages + DEFAULT_LOCK_TASK_PACKAGES + listOf(context.packageName)).distinct().toTypedArray()
            dpm?.setLockTaskPackages(adminComponent, packages)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // Block global power menu during normal senior user mode
                dpm?.setLockTaskFeatures(
                    adminComponent,
                    DevicePolicyManager.LOCK_TASK_FEATURE_KEYGUARD or
                            DevicePolicyManager.LOCK_TASK_FEATURE_SYSTEM_INFO
                )
            }
            activity.startLockTask()
            Log.i(TAG, "LockTask mode started successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error starting LockTask mode", e)
        }
    }

    override fun stopLockTaskMode(activity: Activity) {
        try {
            activity.stopLockTask()
            Log.i(TAG, "LockTask mode stopped")
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping LockTask mode", e)
        }
    }

    override fun pauseLockTaskMode(activity: Activity) {
        pauseState.pause()
        try {
            activity.stopLockTask()
            Log.i(TAG, "LockTask mode temporarily paused")
        } catch (e: Exception) {
            Log.e(TAG, "Error pausing LockTask mode", e)
        }
    }

    override fun resumeLockTaskMode(activity: Activity) {
        pauseState.resume()
        startLockTaskMode(activity)
    }

    override fun isLockTaskPaused(): Boolean = pauseState.isPaused

    override fun liftSafeBootRestriction() {
        try {
            dpm?.clearUserRestriction(adminComponent, UserManager.DISALLOW_SAFE_BOOT)
            Log.i(TAG, "Safe boot restriction lifted for safe mode")
        } catch (e: Exception) {
            Log.e(TAG, "Error lifting DISALLOW_SAFE_BOOT restriction", e)
        }
    }

    private fun grantRuntimePermissions() {
        try {
            dpm?.setPermissionPolicy(adminComponent, DevicePolicyManager.PERMISSION_POLICY_PROMPT)
            Log.i(TAG, "Device Owner permission policy set to PERMISSION_POLICY_PROMPT")
        } catch (e: Exception) {
            Log.w(TAG, "Could not set PERMISSION_POLICY_PROMPT", e)
        }

        val permissions = PermissionCatalog.coreRuntime()

        for (perm in permissions) {
            try {
                dpm?.setPermissionGrantState(
                    adminComponent,
                    context.packageName,
                    perm,
                    DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED
                )
            } catch (e: Exception) {
                Log.w(TAG, "Could not auto-grant permission: $perm - ${e.message}")
            }
        }
    }

    /**
     * User restrictions managed by Device Owner.
     * Unified list for applying and revoking restrictions to prevent orphaned constraints.
     */
    /**
     * Cheap read-back of the Device Owner policies that Android actually lets us verify, repairing
     * only what has drifted. Returns the names of policies that were found missing, for logging and
     * for the admin screen -- NOT for control flow.
     *
     * C-35: policies were stamped as applied on the mere fact that the apply call returned, and the
     * next boot short-circuited on that stamp. A single transient DPM rejection (common on MIUI, and
     * likely while ManagedProvisioning still holds the policy lock during QR provisioning) therefore
     * persisted until the APK version changed, with no signal to the caregiver.
     *
     * Only two invariants are readable: DPM exposes no getStatusBarDisabled / getKeyguardDisabled,
     * and `setKeyguardDisabled` reports refusal by returning false on any device with a secure lock
     * screen rather than throwing. So this verifies the user restrictions and whether we still
     * resolve as HOME, which are precisely the ones that stay broken silently.
     *
     * Deliberately does not gate the version stamp: some OEMs reject individual restrictions
     * permanently, and gating would mean ~15 DPM writes on every cold boot, regressing boot latency.
     */
    override fun verifyAndRepairPolicies(): List<String> {
        if (!isDeviceOwner()) return emptyList()
        val drifted = mutableListOf<String>()

        // 1. User restrictions. getUserRestrictions() on UserManager is API 18 (the DPM overload is
        // API 24, above this module's minSdk 23) and reports the effective restrictions in force.
        try {
            val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
            val inForce = userManager?.userRestrictions
            if (inForce != null) {
                for (restriction in managedUserRestrictions()) {
                    if (restriction == UserManager.DISALLOW_MODIFY_ACCOUNTS && accountModificationTemporarilyAllowed) {
                        continue
                    }
                    if (!inForce.getBoolean(restriction, false)) {
                        drifted.add(restriction)
                        try {
                            dpm?.addUserRestriction(adminComponent, restriction)
                        } catch (e: Exception) {
                            Log.w(TAG, "Could not re-apply drifted restriction $restriction", e)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not read user restrictions for verification", e)
        }

        // 2. Persistent HOME. If addPersistentPreferredActivity never took, the device looks
        // provisioned everywhere in the UI while another launcher can take over.
        try {
            if (!org.calmaphone.app.core.policy.SystemStateProbe.isDefaultHome(context)) {
                drifted.add("persistent_home")
                setAsDefaultLauncher()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not verify persistent HOME registration", e)
        }

        // 3. Status bar and keyguard re-assertion (DP-07).
        // DPM exposes no getter for statusBarDisabled or keyguardDisabled.
        // Re-asserting them is idempotent (2 binder calls).
        try {
            disableStatusBar(true)
        } catch (e: Exception) {
            Log.w(TAG, "Could not re-assert disabled status bar", e)
            drifted.add("disable_status_bar")
        }
        try {
            // T-308: the keyguard follows the caregiver's lock type, not a fixed "disabled".
            disableKeyguard(padlockEnabledProvider())
        } catch (e: Exception) {
            Log.w(TAG, "Could not re-assert keyguard policy", e)
            drifted.add("disable_keyguard")
        }

        if (drifted.isNotEmpty()) {
            Log.w(TAG, "Device Owner policies had drifted and were re-applied: $drifted")
        }
        return drifted
    }

    private fun managedUserRestrictions(): List<String> = buildList {
        add(UserManager.DISALLOW_ADD_USER)
        add(UserManager.DISALLOW_MOUNT_PHYSICAL_MEDIA)
        add(UserManager.DISALLOW_FACTORY_RESET)
        // Note: UserManager.DISALLOW_SAFE_BOOT dropped per DP-08 / T-130 so Safe Mode remains reachable for recovery.
        add(UserManager.DISALLOW_UNINSTALL_APPS)
        add(UserManager.DISALLOW_CONFIG_TETHERING)
        add(UserManager.DISALLOW_CONFIG_VPN)
        add(UserManager.DISALLOW_NETWORK_RESET)
        // Connecting to a PC must not expose photos, contacts, or messages. Blocks MTP/PTP; ADB unaffected.
        add(UserManager.DISALLOW_USB_FILE_TRANSFER)
        add(UserManager.DISALLOW_MODIFY_ACCOUNTS)
        add(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            add(UserManager.DISALLOW_CONFIG_DATE_TIME)
            add(UserManager.DISALLOW_CONFIG_LOCALE)
            add(UserManager.DISALLOW_AIRPLANE_MODE)
        }
    }

    override fun setAccountModificationAllowed(allowed: Boolean) {
        accountModificationTemporarilyAllowed = allowed
        if (!isDeviceOwner()) return
        try {
            if (allowed) {
                dpm?.clearUserRestriction(adminComponent, UserManager.DISALLOW_MODIFY_ACCOUNTS)
                Log.i(TAG, "Temporarily lifted DISALLOW_MODIFY_ACCOUNTS for caregiver maintenance")
            } else {
                dpm?.addUserRestriction(adminComponent, UserManager.DISALLOW_MODIFY_ACCOUNTS)
                Log.i(TAG, "Restored DISALLOW_MODIFY_ACCOUNTS after caregiver maintenance")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not update DISALLOW_MODIFY_ACCOUNTS (allowed=$allowed)", e)
        }
    }

    private fun disableAssistantEscapeGestures() {
        val keys = listOf(
            "assist_long_press_home_enabled",
            "assist_touch_gesture_enabled",
            "search_press_hold_nav_handle_enabled"
        )
        for (key in keys) {
            try {
                dpm?.setSecureSetting(adminComponent, key, "0")
            } catch (e: Exception) {
                Log.d(TAG, "Could not disable secure gesture setting $key: ${e.message}")
            }
        }
    }

    private fun setSimToolkitHidden(hidden: Boolean) {
        try {
            dpm?.setApplicationHidden(adminComponent, SIM_TOOLKIT_PACKAGE, hidden)
            Log.i(TAG, "SIM Toolkit ($SIM_TOOLKIT_PACKAGE) hidden=$hidden")
        } catch (e: Exception) {
            Log.d(TAG, "Could not set SIM Toolkit hidden=$hidden: ${e.message}")
        }
    }

    private fun applyUserRestrictions() {
        val restrictions = managedUserRestrictions()

        for (res in restrictions) {
            try {
                dpm?.addUserRestriction(adminComponent, res)
            } catch (e: Exception) {
                Log.w(TAG, "Could not apply restriction: $res - ${e.message}")
            }
        }
    }

    private fun silenceSystemDialogsAndClings() {
        try {
            // Suppresses system full-screen immersive reminder bubble"
            dpm?.setSecureSetting(adminComponent, "immersive_mode_confirmations", "confirmed")
            Log.i(TAG, "Immersive mode confirmations set to 'confirmed'")
        } catch (e: Exception) {
            Log.e(TAG, "Error setting immersive_mode_confirmations", e)
        }
    }

    override fun setPackagesSuspended(packageNames: Array<String>, suspend: Boolean) {
        if (isDeviceOwner()) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    dpm?.setPackagesSuspended(adminComponent, packageNames, suspend)
                    Log.d(TAG, "Packages suspension updated (suspend=$suspend)")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error suspending packages", e)
            }
        }
    }

    override fun setSystemUpdateWindow(enable: Boolean) {
        if (!isDeviceOwner()) return

        try {
            if (enable) {
                val policy = SystemUpdatePolicy.createWindowedInstallPolicy(120, 240) // 02:00 - 04:00 AM
                dpm?.setSystemUpdatePolicy(adminComponent, policy)
                Log.i(TAG, "System update window set to 02:00-04:00 AM")
            } else {
                dpm?.setSystemUpdatePolicy(adminComponent, null)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error setting system update policy", e)
        }
    }

    override fun prepareForUninstall(activity: Activity?) {
        try {
            activity?.let { stopLockTaskMode(it) }
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping lock task on uninstall", e)
        }

        try {
            if (isDeviceOwner()) {
                disableStatusBar(false)
                disableKeyguard(false)
                setSystemUpdateWindow(false)
                setSimToolkitHidden(false)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error restoring status bar / keyguard", e)
        }

        try {
            if (isDeviceOwner()) {
                @Suppress("DEPRECATION")
                dpm?.clearDeviceOwnerApp(context.packageName)
                Log.i(TAG, "Device Owner revoked successfully")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error revoking Device Owner", e)
        }

        try {
            if (isDeviceAdmin()) {
                dpm?.removeActiveAdmin(adminComponent)
                Log.i(TAG, "Device Admin revoked successfully")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error revoking Device Admin", e)
        }
    }

    /**
     * Revokes Device Admin policies and directs user to uninstallation screen.
     * Checks if uninstallation screen can be launched before modifying admin status.
     */
    override fun performCleanUninstall(activity: Activity) {
        val intent = uninstallIntent(activity)
        if (intent == null) {
            Log.e(TAG, "No uninstaller screen available: policies retained")
            return
        }

        prepareForUninstall(activity)

        try {
            activity.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error opening uninstaller screen", e)
        }
    }

    /** The first uninstallation screen supported by this device, or null. */
    private fun uninstallIntent(activity: Activity): Intent? {
        val candidates = buildList {
            if (wasInstalledFromPlay()) {
                add(
                    Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            add(
                Intent(Intent.ACTION_DELETE, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            add(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        return candidates.firstOrNull { activity.packageManager.resolveActivity(it, 0) != null }
    }

    override fun openSystemSettings() {
        try {
            val intent = Intent(Settings.ACTION_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error opening system settings", e)
        }
    }

    override fun openSystemContacts() {
        try {
            val intent = Intent(Intent.ACTION_VIEW, android.provider.ContactsContract.Contacts.CONTENT_URI).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error opening system contacts", e)
        }
    }

    override fun clearDeviceOwnerAndResetLauncher(activity: Activity?) {
        try {
            activity?.let { stopLockTaskMode(it) }
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping lock task", e)
        }

        try {
            if (isDeviceOwner()) {
                dpm?.clearPackagePersistentPreferredActivities(adminComponent, context.packageName)
                disableStatusBar(false)
                disableKeyguard(false)
                setSystemUpdateWindow(false)
                setSimToolkitHidden(false)
                accountModificationTemporarilyAllowed = false

                for (res in managedUserRestrictions()) {
                    try {
                        dpm?.clearUserRestriction(adminComponent, res)
                    } catch (e: Exception) {
                        Log.d(TAG, "Failed to clear user restriction $res during teardown", e)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error clearing policies and restrictions", e)
        }

        try {
            if (isDeviceOwner()) {
                @Suppress("DEPRECATION")
                dpm?.clearDeviceOwnerApp(context.packageName)
                Log.i(TAG, "Device Owner revoked successfully via clearDeviceOwnerApp")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error revoking Device Owner app", e)
        }

        try {
            if (isDeviceAdmin()) {
                dpm?.removeActiveAdmin(adminComponent)
                Log.i(TAG, "Device Admin revoked successfully")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error revoking Device Admin", e)
        }

        resetDefaultLauncher(activity)
    }

    /**
     * Directs user to choose another default launcher.
     * Delegates to centralized SystemSettingsNavigator.
     */
    override fun resetDefaultLauncher(activity: Activity?) {
        val launcherContext = activity ?: context
        SystemSettingsNavigator.openChooseHomeApp(launcherContext)
    }

    /** true if the app was installed from Google Play. */
    override fun wasInstalledFromPlay(): Boolean = try {
        val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getInstallerPackageName(context.packageName)
        }
        installer == "com.android.vending"
    } catch (e: Exception) {
        Log.w(TAG, "Could not determine app installer", e)
        false
    }

    override fun wipeDevice(): Boolean {
        if (!isDeviceOwner()) return false
        var restrictionCleared = false
        return try {
            dpm?.clearUserRestriction(adminComponent, UserManager.DISALLOW_FACTORY_RESET)
            restrictionCleared = true
            val flags = DevicePolicyManager.WIPE_RESET_PROTECTION_DATA
            dpm?.wipeData(flags)
            Log.w(TAG, "Device wipe triggered successfully with WIPE_RESET_PROTECTION_DATA")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error wiping device", e)
            if (restrictionCleared) {
                try {
                    dpm?.addUserRestriction(adminComponent, UserManager.DISALLOW_FACTORY_RESET)
                    Log.i(TAG, "Restored DISALLOW_FACTORY_RESET restriction after wipe failure")
                } catch (re: SecurityException) {
                    Log.e(TAG, "Failed to restore DISALLOW_FACTORY_RESET restriction", re)
                }
            }
            false
        }
    }

    override fun isLockTaskPackageAllowed(packageName: String): Boolean {
        if (!isDeviceOwner()) return false
        try {
            if (dpm?.isLockTaskPermitted(packageName) == true) {
                return true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not check isLockTaskPermitted on DPM for $packageName", e)
        }
        val dynamicPackages = allowedPackagesProvider?.invoke() ?: emptyList()
        return (DEFAULT_LOCK_TASK_PACKAGES + dynamicPackages + listOf(context.packageName)).contains(packageName)
    }

    private var shutdownRestoreRunnable: Runnable? = null
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    // PowerManager.reboot requires system REBOOT permission: deliberate fallback
    // inside try/catch for ROMs that permit it; primary mechanism is dpm.reboot().
    @android.annotation.SuppressLint("MissingPermission")
    override fun rebootDevice(activity: Activity?): Boolean {
        if (!isDeviceOwner()) return false

        // DP-03: Precondition check. DevicePolicyManager.reboot throws on ongoing calls.
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? android.telecom.TelecomManager
        val isCallActive = telecomManager?.isInCall == true ||
                (context.applicationContext as? org.calmaphone.app.core.di.AppContainerProvider)?.let {
                    val tm = it.container.telephonyCallManager
                    tm.callStateFlow.value != null || tm.nativeCallActive.value
                } == true
        if (isCallActive) {
            Log.w(TAG, "Cannot reboot device: call is currently in progress")
            return false
        }

        val wasPaused = isLockTaskPaused()
        try {
            // 1. Pause LockTask mode if active so the OS does not freeze the reboot
            activity?.let { pauseLockTaskMode(it) }

            // 2. Official primary Device Owner method (API 24+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                Log.i(TAG, "Invoking dpm.reboot(adminComponent)...")
                dpm?.reboot(adminComponent)
                return true
            }

            // 3. Fallback PowerManager
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            powerManager?.reboot(null)
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Error rebooting via DPM, trying fallbacks...", e)
            val fallbackSuccess = try {
                val powerManager = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
                powerManager?.reboot(null)
                true
            } catch (e2: Exception) {
                Log.e(TAG, "Error in PowerManager.reboot fallback", e2)
                false
            }
            if (!fallbackSuccess) {
                // DP-03 / RB-17: Restore LockTask mode on failure so kiosk is not left un-contained
                if (!wasPaused && activity != null) {
                    resumeLockTaskMode(activity)
                }
                return false
            }
            return true
        }
    }

    override fun requestShutdownOrPowerMenu(activity: Activity?): Boolean {
        if (!isDeviceOwner()) return false

        // Cancel any pending auto-restore to be idempotent
        shutdownRestoreRunnable?.let { mainHandler.removeCallbacks(it) }

        val wasPaused = isLockTaskPaused()
        try {
            // DP-02 / RB-17: Enable GLOBAL_ACTIONS (power menu) so the caregiver can hold the power button
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                dpm?.setLockTaskFeatures(
                    adminComponent,
                    DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS or
                            DevicePolicyManager.LOCK_TASK_FEATURE_KEYGUARD or
                            DevicePolicyManager.LOCK_TASK_FEATURE_SYSTEM_INFO
                )
            } else {
                activity?.let { pauseLockTaskMode(it) }
            }

            // Schedule auto-restore after generous 30s timeout
            val restoreTask = Runnable {
                restorePowerMenuFeatures(activity, wasPaused)
            }
            shutdownRestoreRunnable = restoreTask
            mainHandler.postDelayed(restoreTask, POWER_MENU_TIMEOUT_MS)
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to enable power menu for shutdown", e)
            restorePowerMenuFeatures(activity, wasPaused)
            return false
        }
    }

    fun restorePowerMenuFeatures(activity: Activity? = null, wasPausedOriginally: Boolean = false) {
        shutdownRestoreRunnable?.let { mainHandler.removeCallbacks(it) }
        shutdownRestoreRunnable = null
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                dpm?.setLockTaskFeatures(
                    adminComponent,
                    DevicePolicyManager.LOCK_TASK_FEATURE_KEYGUARD or
                            DevicePolicyManager.LOCK_TASK_FEATURE_SYSTEM_INFO
                )
            }
            if (!wasPausedOriginally && activity != null && isLockTaskPaused()) {
                resumeLockTaskMode(activity)
            }
            Log.i(TAG, "Restored normal lock task features after power menu timeout/cancellation")
        } catch (e: Exception) {
            Log.w(TAG, "Could not restore lockTaskFeatures", e)
        }
    }

    override fun setDefaultDialer(packageName: String): Boolean {
        if (!isDeviceOwner()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return try {
                dpm?.setDefaultDialerApplication(packageName)
                Log.i(TAG, "setDefaultDialerApplication successfully invoked for $packageName")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to set default dialer application to $packageName", e)
                false
            }
        }
        return false
    }

    companion object {
        private const val TAG = "DeviceOwnerPolicyMgr"
        const val POWER_MENU_TIMEOUT_MS = 30_000L
        const val SIM_TOOLKIT_PACKAGE = "com.android.stk"

        /**
         * T-308: the stored lock type, read from the container the way
         * [configureFactoryResetProtection] reads the fleet account. On a fresh install that is the
         * catalog default, the padlock.
         *
         * When the container or its store cannot be reached the answer is false, keep Android's
         * keyguard: a disabled keyguard is only safe while the padlock is showing, and two locks
         * can be recovered from where no lock cannot. [KeyguardPolicySync] corrects it as soon as
         * the setting is readable.
         */
        @JvmStatic
        internal fun storedPadlockChoice(context: Context): Boolean =
            org.calmaphone.app.core.util.catchNonCancellation(TAG, "Could not read the lock type from settings") {
                (context.applicationContext as? org.calmaphone.app.core.di.AppContainerProvider)
                    ?.containerOrNull
                    ?.settingsStore
                    ?.now(org.calmaphone.app.core.settings.SettingsCatalog.LOCKSCREEN_ENABLED)
            } ?: false

        @JvmStatic
        val DEFAULT_LOCK_TASK_PACKAGES = listOf(
            "com.android.server.telecom",
            "com.android.phone",
            // System in-call UIs: required while Calma Launcher is not yet default dialer
            // (without them, lock task blocks incoming/outgoing call screens)
            "com.android.incallui",
            "com.samsung.android.incallui",
            "com.google.android.incallui",
            "com.android.providers.telephony",
            "com.google.android.dialer",
            "com.android.dialer",
            "com.samsung.android.dialer",
            "com.google.android.contacts",
            "com.android.contacts",
            "com.google.android.apps.messaging",
            "com.android.mms",
            "com.google.android.GoogleCamera",
            "com.android.camera2",
            "com.android.camera",
            "com.android.settings",
            "com.google.android.permissioncontroller",
            "com.android.permissioncontroller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            // MIUI (Redmi/Xiaomi): dedicated installer and security center; required
            // so Lock Task does not silently block installation/permission screens
            "com.miui.packageinstaller",
            "com.miui.securitycenter",
            "com.android.systemui",
            // Integrated & supported third-party apps (AUDIT-INT-01)
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.google.android.apps.maps"
        )
    }
}
