package org.calmaphone.app.core.policy.features

import android.content.Context
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.calmaphone.app.core.policy.features.model.PermissionDefinition
import org.calmaphone.app.core.policy.features.model.PermissionType
import org.calmaphone.app.core.policy.features.model.PermissionUx
import org.calmaphone.app.core.policy.features.model.SpecialAccessType
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SystemPermissionEvaluatorTest {

    private lateinit var context: Context
    private lateinit var evaluator: SystemPermissionEvaluator
    private lateinit var powerManager: PowerManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        evaluator = SystemPermissionEvaluator(context, sdkInt = 34)
        powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    }

    @Test
    fun isPermissionGranted_batteryOptimization_returnsTrueWhenWhitelisted() {
        val perm = PermissionDefinition(
            id = "perm_battery_optimization",
            type = PermissionType.SPECIAL_ACCESS,
            specialType = SpecialAccessType.BATTERY_OPTIMIZATION,
            ux = PermissionUx("Battery", "Optimize", "Power")
        )

        val shadowPm = shadowOf(powerManager)
        shadowPm.setIgnoringBatteryOptimizations(context.packageName, true)

        val isGranted = evaluator.isPermissionGranted(perm)
        assertThat(isGranted).isTrue()
    }

    @Test
    fun isPermissionGranted_batteryOptimization_returnsFalseWhenNotWhitelisted() {
        val perm = PermissionDefinition(
            id = "perm_battery_optimization",
            type = PermissionType.SPECIAL_ACCESS,
            specialType = SpecialAccessType.BATTERY_OPTIMIZATION,
            ux = PermissionUx("Battery", "Optimize", "Power")
        )

        val shadowPm = shadowOf(powerManager)
        shadowPm.setIgnoringBatteryOptimizations(context.packageName, false)

        val isGranted = evaluator.isPermissionGranted(perm)
        assertThat(isGranted).isFalse()
    }

    @Test
    fun isPermissionGranted_vendorOem_respectsAcknowledgedSet() {
        val perm = PermissionDefinition(
            id = "perm_oem_autostart",
            type = PermissionType.VENDOR_OEM,
            vendor = "xiaomi",
            ux = PermissionUx("Autostart", "Desc", "Power")
        )

        org.robolectric.shadows.ShadowBuild.setManufacturer("Xiaomi")

        // Without acknowledgment
        val unacknowledged = evaluator.isPermissionGranted(perm, emptySet())
        assertThat(unacknowledged).isFalse()

        // With acknowledgment
        val acknowledged = evaluator.isPermissionGranted(perm, setOf("perm_oem_autostart"))
        assertThat(acknowledged).isTrue()
    }

    @Test
    fun isPermissionGranted_xiaomiLockscreen_satisfiedOnNonXiaomi() {
        val perm = PermissionDefinition(
            id = "perm_xiaomi_lockscreen",
            type = PermissionType.VENDOR_OEM,
            vendor = "xiaomi,redmi,poco",
            ux = PermissionUx("Lockscreen", "Desc", "Lock")
        )

        org.robolectric.shadows.ShadowBuild.setManufacturer("Samsung")
        val isGranted = evaluator.isPermissionGranted(perm)
        assertThat(isGranted).isTrue()
    }

    /**
     * A-05's contract: when the MIUI AppOp is readable, its answer decides -- a manual
     * acknowledgement can never override a readable "denied" (that override was exactly the A-05
     * bug: calls ringing behind a black screen with no warning).
     */
    @Test
    fun isPermissionGranted_xiaomiLockscreen_readableCheckBeatsAcknowledgement() {
        val perm = PermissionDefinition(
            id = "perm_xiaomi_lockscreen",
            type = PermissionType.VENDOR_OEM,
            vendor = "xiaomi,redmi,poco",
            ux = PermissionUx("Lockscreen", "Desc", "Lock")
        )

        org.robolectric.shadows.ShadowBuild.setManufacturer("Xiaomi")
        val appOpsManager = context.getSystemService(Context.APP_OPS_SERVICE) as android.app.AppOpsManager

        // Readable "allowed": granted even without any acknowledgement.
        shadowOf(appOpsManager).setMode(10020, android.os.Process.myUid(), context.packageName, android.app.AppOpsManager.MODE_ALLOWED)
        assertThat(evaluator.isPermissionGranted(perm, emptySet())).isTrue()

        // Readable "denied": stays denied even when the admin acknowledged it by hand.
        shadowOf(appOpsManager).setMode(10020, android.os.Process.myUid(), context.packageName, android.app.AppOpsManager.MODE_ERRORED)
        assertThat(evaluator.isPermissionGranted(perm, emptySet())).isFalse()
        assertThat(evaluator.isPermissionGranted(perm, setOf("perm_xiaomi_lockscreen"))).isFalse()
    }

    @Test
    fun isPermissionGranted_deviceOwner_automaticallySatisfiesDndOverlayAndAdmin() {
        val doEvaluator = SystemPermissionEvaluator(context, sdkInt = 34, isDeviceOwner = true)

        val dndPerm = PermissionDefinition(
            id = "perm_dnd_access",
            type = PermissionType.SPECIAL_ACCESS,
            specialType = SpecialAccessType.NOTIFICATION_POLICY,
            ux = PermissionUx("DND", "DND", "Volume")
        )
        val overlayPerm = PermissionDefinition(
            id = "perm_system_overlay",
            type = PermissionType.SPECIAL_ACCESS,
            specialType = SpecialAccessType.SYSTEM_ALERT_WINDOW,
            ux = PermissionUx("Overlay", "Overlay", "Display")
        )
        val adminPerm = PermissionDefinition(
            id = "perm_device_admin",
            type = PermissionType.SPECIAL_ACCESS,
            specialType = SpecialAccessType.DEVICE_ADMIN,
            ux = PermissionUx("Admin", "Admin", "Security")
        )

        // On Device Owner, all three are automatically satisfied
        assertThat(doEvaluator.isPermissionGranted(dndPerm)).isTrue()
        assertThat(doEvaluator.isPermissionGranted(overlayPerm)).isTrue()
        assertThat(doEvaluator.isPermissionGranted(adminPerm)).isTrue()

        // On Non-Device Owner, ungranted permissions return false
        val nonDoEvaluator = SystemPermissionEvaluator(context, sdkInt = 34, isDeviceOwner = false)
        assertThat(nonDoEvaluator.isPermissionGranted(dndPerm)).isFalse()
        assertThat(nonDoEvaluator.isPermissionGranted(overlayPerm)).isFalse()
        assertThat(nonDoEvaluator.isPermissionGranted(adminPerm)).isFalse()
    }
}
