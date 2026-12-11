package org.calmaphone.app.core.system

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * Boot and update events must be explicitly declared, not dependent on side effects.
 *
 * Previously, `BOOT_COMPLETED` was hooked into `LauncherDeviceAdminReceiver` filter, where it didn't
 * hit any method: services were started solely because broadcast delivery spawned the process.
 * These tests ensure a dedicated receiver is registered for both events, so removing the filter
 * fails the test suite rather than leaving the device silent after a reboot.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SystemEventsReceiverTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    private fun receiversFor(action: String): List<String> {
        val intent = Intent(action).setPackage(context.packageName)
        return context.packageManager
            .queryBroadcastReceivers(intent, PackageManager.GET_RESOLVED_FILTER)
            .map { it.activityInfo.name }
    }

    @Test
    fun testDeviceBootHasDedicatedReceiver() {
        assertThat(receiversFor(Intent.ACTION_BOOT_COMPLETED))
            .contains(SystemEventsReceiver::class.java.name)
    }

    @Test
    fun testApkUpdateHasDedicatedReceiver() {
        assertThat(receiversFor(Intent.ACTION_MY_PACKAGE_REPLACED))
            .contains(SystemEventsReceiver::class.java.name)
    }

    @Test
    fun testUnknownEventDoesNotCrashReceiver() {
        SystemEventsReceiver().onReceive(context, Intent("org.calmaphone.app.UNKNOWN_ACTION"))
    }

    /**
     * T-126: the receiver is exported (BOOT_COMPLETED and MY_PACKAGE_REPLACED are protected
     * broadcasts, but any explicit intent with another action still reaches onReceive). An
     * arbitrary action must be ignored outright: it must not schedule the main-thread work that
     * wakes the process (`ensureCoreServicesRunning`), i.e. the main looper stays idle (no
     * runnable posted and due) after onReceive returns.
     */
    @After
    fun tearDown() {
        ShadowLooper.shadowMainLooper().idle()
    }

    @Test
    fun testArbitraryExplicitAction_isIgnored() {
        val mainLooper = ShadowLooper.shadowMainLooper()
        mainLooper.idle()

        SystemEventsReceiver().onReceive(context, Intent("org.calmaphone.app.UNKNOWN_ACTION"))

        assertThat(mainLooper.isIdle).isTrue()
    }

    @Test
    fun testBootCompleted_isHandled() {
        val mainLooper = ShadowLooper.shadowMainLooper()
        mainLooper.idle()

        SystemEventsReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        assertThat(mainLooper.isIdle).isFalse()
        mainLooper.idle()
    }

    @Test
    fun testMyPackageReplaced_isHandled() {
        val mainLooper = ShadowLooper.shadowMainLooper()
        mainLooper.idle()

        SystemEventsReceiver().onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

        assertThat(mainLooper.isIdle).isFalse()
        mainLooper.idle()
    }
}
