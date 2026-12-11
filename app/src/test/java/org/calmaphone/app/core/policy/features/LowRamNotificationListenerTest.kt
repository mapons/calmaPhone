package org.calmaphone.app.core.policy.features

import android.app.ActivityManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.policy.features.model.PermissionDefinition
import org.calmaphone.app.core.policy.features.model.PermissionType
import org.calmaphone.app.core.policy.features.model.PermissionUx
import org.calmaphone.app.core.policy.features.model.SpecialAccessType
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * X-13: on Android Go, notification access does not exist, and the app says so.
 *
 * `isLowRamDevice` builds drop notification listener support entirely: the service never binds and
 * the settings screen has no toggle to offer. Calma WA's automatic hang-up and unread counts
 * simply did not work, with nothing on screen explaining why, and the permission step told the
 * caregiver to go and enable something that cannot be enabled.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LowRamNotificationListenerTest {

    private lateinit var context: Context

    private val listenerPermission = PermissionDefinition(
        id = "perm_notification_listener",
        type = PermissionType.SPECIAL_ACCESS,
        specialType = SpecialAccessType.NOTIFICATION_LISTENER,
        ux = PermissionUx("Notification access", "", "Notifications")
    )

    private val dndPermission = PermissionDefinition(
        id = "perm_dnd",
        type = PermissionType.SPECIAL_ACCESS,
        specialType = SpecialAccessType.NOTIFICATION_POLICY,
        ux = PermissionUx("DND", "", "DND")
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    private fun setLowRam(lowRam: Boolean) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        shadowOf(am).setIsLowRamDevice(lowRam)
    }

    @Test
    fun onAnOrdinaryDeviceTheListenerAccessIsAvailable() {
        setLowRam(false)
        val evaluator = SystemPermissionEvaluator(context)

        assertThat(evaluator.isPermissionAvailable(listenerPermission)).isTrue()
    }

    @Test
    fun onAnAndroidGoDeviceTheListenerAccessIsUnavailable() {
        setLowRam(true)
        val evaluator = SystemPermissionEvaluator(context)

        assertThat(evaluator.isPermissionAvailable(listenerPermission)).isFalse()
    }

    /**
     * And it stops being reported as an outstanding permission, because reporting it as missing
     * left the feature gated for ever on a device that can never satisfy it.
     */
    @Test
    fun onAnAndroidGoDeviceTheListenerAccessNoLongerGatesTheFeature() {
        setLowRam(true)
        val evaluator = SystemPermissionEvaluator(context)

        assertThat(evaluator.isPermissionGranted(listenerPermission)).isTrue()
    }

    @Test
    fun otherPermissionsAreUnaffectedByLowRam() {
        setLowRam(true)
        val evaluator = SystemPermissionEvaluator(context)

        assertThat(evaluator.isPermissionAvailable(dndPermission)).isTrue()
    }

    /** The shipped catalog must actually contain the permission this is about. */
    @Test
    fun theShippedCatalogDeclaresTheListenerPermission() {
        val catalog = FeatureCatalogParser.loadFromAssets(context)

        val declared = catalog.getPermission("perm_notification_listener")

        assertThat(declared).isNotNull()
        assertThat(declared!!.specialType).isEqualTo(SpecialAccessType.NOTIFICATION_LISTENER)
    }
}
