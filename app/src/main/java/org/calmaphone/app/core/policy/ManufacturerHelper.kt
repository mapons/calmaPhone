package org.calmaphone.app.core.policy

import org.calmaphone.app.R
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import java.util.Locale

/**
 * OEM guidance metadata informing users how to whitelist the application
 * according to the detected manufacturer layer.
 */
data class OemGuidance(
    val brandTitle: String,
    val steps: List<String>,
    val note: String? = null
)

/**
 * OEM manufacturer layer peculiarities that Android does not expose through a standard API.
 *
 * Primary use cases:
 * - "Autostart / protected apps" restrictions present in OEM distributions (Xiaomi MIUI/HyperOS,
 *   Huawei/Honor EMUI, Oppo/Realme/OnePlus ColorOS/OxygenOS, Vivo FuntouchOS/OriginOS, Samsung One UI,
 *   Meizu Flyme, Asus, Letv, etc.).
 * - Secondary permissions unique to Xiaomi MIUI/HyperOS ("Display pop-up windows while running in
 *   the background" and "Show on Lock screen").
 * - OEM Battery Saver layers (e.g. Xiaomi MIUI PowerKeeper "No restrictions" vs battery saver).
 */
object ManufacturerHelper {

    private const val TAG = "ManufacturerHelper"

    /**
     * Known autostart management activity components mapped by manufacturer keyword.
     */
    private val AUTOSTART_COMPONENTS: Map<String, List<ComponentName>> = mapOf(
        "xiaomi" to listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.MainActivity"),
            ComponentName("com.miui.securitycenter", "com.miui.securityscan.MainActivity")
        ),
        "redmi" to listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.MainActivity")
        ),
        "poco" to listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.MainActivity")
        ),
        "samsung" to listOf(
            ComponentName("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
            ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
            ComponentName("com.samsung.android.sm", "com.samsung.android.sm.ui.battery.AppSleepListActivity"),
            ComponentName("com.samsung.android.sm", "com.samsung.android.sm.ui.battery.BatteryActivity")
        ),
        "huawei" to listOf(
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity")
        ),
        "honor" to listOf(
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity")
        ),
        "oppo" to listOf(
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity")
        ),
        "realme" to listOf(
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity")
        ),
        "oneplus" to listOf(
            ComponentName("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity")
        ),
        "vivo" to listOf(
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager")
        ),
        "iqoo" to listOf(
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity")
        ),
        "meizu" to listOf(
            ComponentName("com.meizu.safe", "com.meizu.safe.security.SHOW_APPSEC")
        ),
        "asus" to listOf(
            ComponentName("com.asus.mobilemanager", "com.asus.mobilemanager.autostart.AutoStartActivity"),
            ComponentName("com.asus.mobilemanager", "com.asus.mobilemanager.MainActivity")
        ),
        "letv" to listOf(
            ComponentName("com.letv.android.letvsafe", "com.letv.android.letvsafe.AutobootManageActivity")
        )
    )

    /** Returns true if the device runs Xiaomi MIUI or HyperOS. */
    fun isMiui(): Boolean {
        val brand = Build.MANUFACTURER.lowercase(Locale.ROOT)
        if (brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco")) return true
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val get = clazz.getMethod("get", String::class.java)
            val miuiName = get.invoke(null, "ro.miui.ui.version.name") as? String
            val hyperOs = get.invoke(null, "ro.miui.ui.version.code") as? String
            val isMiuiPresent = !miuiName.isNullOrBlank()
            val isHyperOsPresent = !hyperOs.isNullOrBlank()
            isMiuiPresent || isHyperOsPresent
        } catch (e: Exception) {
            false
        }
    }

    /** Returns true if this OEM distribution enforces background autostart or sleep restrictions. */
    fun needsAutostart(): Boolean {
        val brand = Build.MANUFACTURER.lowercase(Locale.ROOT)
        return isMiui() || AUTOSTART_COMPONENTS.keys.any { brand.contains(it) }
    }

    /** Returns a capitalized human-readable manufacturer name. */
    fun manufacturerName(): String =
        Build.MANUFACTURER.replaceFirstChar { it.uppercase(Locale.ROOT) }

    /**
     * Attempts to launch the OEM autostart settings activity.
     * Returns true if a known activity was found and resolved; false otherwise.
     */
    fun openAutostart(context: Context): Boolean {
        val brand = Build.MANUFACTURER.lowercase(Locale.ROOT)
        val candidates = AUTOSTART_COMPONENTS.entries
            .filter { brand.contains(it.key) }
            .flatMap { it.value }

        for (comp in candidates) {
            try {
                val intent = Intent().apply {
                    component = comp
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                    return true
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to launch autostart activity for $comp", e)
            }
        }
        return false
    }

    /**
     * Opens Xiaomi MIUI/HyperOS "Other Permissions" editor screen.
     * Needed to allow "Display pop-up windows while running in the background"
     * and "Show on Lock screen".
     */
    fun openXiaomiSecondaryPermissions(context: Context): Boolean {
        try {
            val intent = Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
                putExtra("extra_pkgname", context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                return true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to launch Xiaomi secondary permissions editor", e)
        }
        return false
    }

    /**
     * Attempts to open OEM-specific battery optimization settings (e.g. Xiaomi PowerKeeper "No Restrictions").
     */
    fun openOemBatterySaver(context: Context): Boolean {
        if (isMiui()) {
            try {
                val intent = Intent().apply {
                    component = ComponentName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
                    putExtra("package_name", context.packageName)
                    putExtra("package_label", context.applicationInfo.loadLabel(context.packageManager))
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                    return true
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to launch Xiaomi PowerKeeper", e)
            }
        }
        return false
    }

    /**
     * Fallback to general application details settings.
     */
    fun openAppDetailsSettings(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open application details settings", e)
        }
    }

    /**
     * Checks whether Xiaomi MIUI/HyperOS "Show on Lock screen" (OP_SHOW_WHEN_LOCKED, OpCode 10020)
     * permission is granted.
     */
    fun isXiaomiShowOnLockScreenGranted(context: Context): Boolean =
        isMiuiAppOpAllowed(context, OP_SHOW_WHEN_LOCKED, "OP_SHOW_WHEN_LOCKED")

    /**
     * Whether MIUI/HyperOS lets this app start an activity from the background.
     *
     * X-07: Xiaomi calls this "Display pop-up windows while running in the background" and denies
     * it by default on every global and China ROM. Without it the incoming-call UI cannot be
     * launched from CalmaInCallService and the full-screen notification intent is suppressed by
     * MIUI's own kernel -- so the phone rings and the screen stays black, which is the same
     * failure N-02 covers for AOSP and just as invisible. Only 10020 was audited, so this one
     * never appeared in the caregiver's diagnostics.
     */
    fun isXiaomiBackgroundStartGranted(context: Context): Boolean =
        isMiuiAppOpAllowed(context, OP_BACKGROUND_START_ACTIVITY, "OP_BACKGROUND_START_ACTIVITY")

    /**
     * A-05: the readable state of the two MIUI AppOps, or null when the op cannot be read. A
     * caregiver's manual "yes, it is on" may only stand in for a check that does not work: it
     * used to be OR-ed with a check that did, so a wrong "yes" hid a denied op for good.
     */
    fun xiaomiShowOnLockScreenState(context: Context): Boolean? =
        readMiuiAppOp(context, OP_SHOW_WHEN_LOCKED, "OP_SHOW_WHEN_LOCKED")

    fun xiaomiBackgroundStartState(context: Context): Boolean? =
        readMiuiAppOp(context, OP_BACKGROUND_START_ACTIVITY, "OP_BACKGROUND_START_ACTIVITY")

    /**
     * Reads a MIUI-private AppOp through reflection on `AppOpsManager.checkOpNoThrow`.
     *
     * Returns true on non-MIUI devices (the op does not exist there) and false when the call
     * fails, since an unreadable op has to be confirmed by hand rather than assumed granted.
     */
    private fun isMiuiAppOpAllowed(context: Context, op: Int, opName: String): Boolean =
        readMiuiAppOp(context, op, opName) ?: false

    /** True/false when the op could be read (true off MIUI), null when reflection failed. */
    private fun readMiuiAppOp(context: Context, op: Int, opName: String): Boolean? {
        if (!isMiui()) return true
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? android.app.AppOpsManager ?: return true
            val method = android.app.AppOpsManager::class.java.getMethod(
                "checkOpNoThrow",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java
            )
            val result = method.invoke(appOps, op, android.os.Process.myUid(), context.packageName) as Int
            result == android.app.AppOpsManager.MODE_ALLOWED
        } catch (e: Exception) {
            Log.w(TAG, "Reflection for $opName ($op) failed; requiring manual user confirmation", e)
            null
        }
    }

    /** MIUI "Show on lock screen". */
    private const val OP_SHOW_WHEN_LOCKED = 10020

    /** MIUI "Display pop-up windows while running in the background" (X-07). */
    private const val OP_BACKGROUND_START_ACTIVITY = 10021

    /**
     * Attempts to open the most relevant settings screen for the given OEM permission.
     */
    fun openOemPermissionSettings(context: Context, permId: String? = null): Boolean {
        // A-05: both MIUI "Other permissions" entries live on that screen. Background start used
        // to fall through to Autostart, a different switch, so the caregiver turned on the wrong
        // one and the incoming-call screen still could not appear.
        if ((permId == "perm_xiaomi_lockscreen" || permId == "perm_xiaomi_background_start") && isMiui()) {
            val opened = openXiaomiSecondaryPermissions(context)
            if (opened) return true
        }
        val autostartOpened = openAutostart(context)
        if (autostartOpened) return true
        return false
    }

    /**
     * Generates structured guidance steps to educate users before navigating to OEM settings.
     */
    fun getOemGuidance(context: Context, permId: String? = null): OemGuidance {
        val brand = Build.MANUFACTURER.lowercase(Locale.ROOT)
        val appName = context.applicationInfo.loadLabel(context.packageManager).toString()

        return when {
            brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco") -> {
                if (permId == "perm_xiaomi_background_start") {
                    OemGuidance(
                        brandTitle = "Xiaomi (HyperOS / MIUI)",
                        steps = listOf(
                            str(context, R.string.oem_xiaomi_bg_start_step1, appName),
                            str(context, R.string.oem_xiaomi_bg_start_step2),
                            str(context, R.string.oem_xiaomi_bg_start_step3)
                        ),
                        note = str(context, R.string.oem_xiaomi_bg_start_note)
                    )
                } else if (permId == "perm_xiaomi_lockscreen") {
                    OemGuidance(
                        brandTitle = "Xiaomi (HyperOS / MIUI)",
                        steps = listOf(
                            str(context, R.string.oem_xiaomi_lock_step1, appName),
                            str(context, R.string.oem_xiaomi_lock_step2),
                            str(context, R.string.oem_xiaomi_lock_step3)
                        ),
                        note = str(context, R.string.oem_xiaomi_lock_note)
                    )
                } else {
                    OemGuidance(
                        brandTitle = "Xiaomi (HyperOS / MIUI)",
                        steps = listOf(
                            str(context, R.string.oem_xiaomi_autostart_step1, appName),
                            str(context, R.string.oem_xiaomi_autostart_step2),
                            str(context, R.string.oem_xiaomi_autostart_step3)
                        ),
                        note = str(context, R.string.oem_xiaomi_autostart_note)
                    )
                }
            }
            brand.contains("samsung") -> {
                OemGuidance(
                    brandTitle = "Samsung (One UI)",
                    steps = listOf(
                        str(context, R.string.oem_samsung_step1),
                        str(context, R.string.oem_samsung_step2, appName),
                        str(context, R.string.oem_samsung_step3, appName)
                    ),
                    note = str(context, R.string.oem_samsung_note)
                )
            }
            brand.contains("huawei") || brand.contains("honor") -> {
                OemGuidance(
                    brandTitle = "Huawei / Honor (EMUI)",
                    steps = listOf(
                        str(context, R.string.oem_huawei_step1, appName),
                        str(context, R.string.oem_huawei_step2)
                    ),
                    note = str(context, R.string.oem_huawei_note)
                )
            }
            brand.contains("oppo") || brand.contains("realme") || brand.contains("oneplus") -> {
                OemGuidance(
                    brandTitle = "OPPO / Realme / OnePlus (ColorOS)",
                    steps = listOf(
                        str(context, R.string.oem_oppo_step1, appName),
                        str(context, R.string.oem_oppo_step2)
                    ),
                    note = str(context, R.string.oem_oppo_note)
                )
            }
            brand.contains("vivo") || brand.contains("iqoo") -> {
                OemGuidance(
                    brandTitle = "Vivo / iQOO (FuntouchOS)",
                    steps = listOf(
                        str(context, R.string.oem_vivo_step1),
                        str(context, R.string.oem_vivo_step2, appName)
                    ),
                    note = str(context, R.string.oem_vivo_note)
                )
            }
            else -> {
                OemGuidance(
                    brandTitle = manufacturerName(),
                    steps = listOf(
                        str(context, R.string.oem_generic_step1, appName),
                        str(context, R.string.oem_generic_step2)
                    ),
                    note = str(context, R.string.oem_generic_note)
                )
            }
        }
    }

    /**
     * A-15: the guidance used to be Spanish literals in this file, so a caregiver using the phone
     * in English or Catalan read Spanish instructions.
     */
    private fun str(context: Context, id: Int, vararg args: Any): String = context.getString(id, *args)
}
