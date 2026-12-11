package org.calmaphone.app.core.policy

import android.app.KeyguardManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Probes actual system state outside of Compose UI layers.
 * Gathers system state facts and passes them to [SetupRequirements] for decision logic.
 */
object SystemStateProbe {

    /** Missing permissions from catalog. Empty list = all granted. */
    fun missingCorePermissions(context: Context): List<String> =
        PermissionCatalog.coreRuntime().filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }

    fun areCorePermissionsGranted(context: Context): Boolean =
        missingCorePermissions(context).isEmpty()

    @androidx.annotation.VisibleForTesting
    internal var isDefaultHomeOverride: Boolean? = null

    /**
     * Checks whether Calma Launcher is currently the default Home launcher.
     * Uses RoleManager on Android 10+; falls back to PackageManager on earlier versions.
     */
    fun isDefaultHome(context: Context): Boolean {
        isDefaultHomeOverride?.let { return it }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager?.isRoleAvailable(RoleManager.ROLE_HOME) == true) {
                return roleManager.isRoleHeld(RoleManager.ROLE_HOME)
            }
        }
        val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME) }
        val resolveInfo = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolveInfo?.activityInfo?.packageName == context.packageName
    }

    @androidx.annotation.VisibleForTesting
    fun resetOverridesForTesting() {
        isDefaultHomeOverride = null
    }

    fun isOverlayGranted(context: Context): Boolean = Settings.canDrawOverlays(context)

    /**
     * Checks whether the device has a secure system lock screen (PIN, pattern, password, or biometric).
     * Queries `isDeviceSecure` rather than `isKeyguardSecure` to avoid false positives from SIM PIN locks.
     */
    fun hasSystemLockScreen(context: Context): Boolean = try {
        val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        keyguardManager?.isDeviceSecure == true
    } catch (e: Exception) {
        false
    }
}
