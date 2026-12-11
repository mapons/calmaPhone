package org.calmaphone.app

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.telephony.CallStateArbiter
import org.calmaphone.app.core.telephony.model.ActiveCallState
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * B-04 and B-06 (26957313, 7fdb0c58): kiosk/lock-screen wiring that lives directly in
 * `MainActivity` and had no test coverage at all before this suite.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityKioskTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val app: CalmaLauncherApp
        get() = context as CalmaLauncherApp

    @Before
    fun setUp() {
        app.updateCallState(null, CallStateArbiter.Source.RECEIVER)
        android.provider.Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 1)
        MainActivity.hasRequestedDialerRole = false
    }

    @After
    fun tearDown() {
        app.updateCallState(null, CallStateArbiter.Source.USER)
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        shadowOf(dpm).setDeviceOwner(null)
        MainActivity.hasRequestedDialerRole = false
    }

    /**
     * `onUserLeaveHint` is protected -- Kotlin enforces subclass-only visibility for it even
     * though the JVM's `protected` would allow same-package access, so a same-package test cannot
     * call it directly. Real Android delivers it as part of the platform's own activity
     * transition machinery, which Robolectric does not simulate either; invoking the override via
     * reflection is what production actually runs when the OS calls back into it.
     */
    private fun triggerOnUserLeaveHint(activity: MainActivity) {
        val method = MainActivity::class.java.getDeclaredMethod("onUserLeaveHint")
        method.isAccessible = true
        method.invoke(activity)
    }

    /**
     * B-04 (26957313): the show-when-locked flags used to be raised only from a Compose effect
     * bound to STARTED, which never runs behind a secure keyguard -- the phone rang with the
     * Answer button hidden until the senior unlocked. A `lifecycleScope` collector started in
     * `onCreate`, NOT bound to STARTED, now raises them as soon as a call appears.
     *
     * This builds the Activity to CREATED only (never started/resumed) -- the state a secure
     * keyguard leaves it in -- and proves the flags still come up when the call arrives.
     */
    @Test
    fun b04_incomingCall_raisesShowWhenLockedFlags_evenWhileNeverStarted() {
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        val activity = controller.create().get()
        // Simulate the flags being down, exactly as they are before any call: nothing has
        // started the Activity, so the STARTED-bound Compose effect has never run.
        activity.setShowWhenLocked(false)
        activity.setTurnScreenOn(false)

        app.updateCallState(
            ActiveCallState.Ringing(callerName = "Mom", callerNumber = "555123456"),
            CallStateArbiter.Source.RECEIVER
        )

        val deadline = System.currentTimeMillis() + 5_000
        var raised = false
        while (System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            if (shadowOf(activity).getShowWhenLocked() && shadowOf(activity).getTurnScreenOn()) {
                raised = true
                break
            }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20))
        }

        assertThat(raised).isTrue()
        controller.destroy()
    }

    /**
     * B-06 (7fdb0c58): starting one of our own activities (the camera) delivers
     * `onUserLeaveHint`, whose Device Owner branch re-fronted the singleTask `MainActivity` and
     * closed the camera the moment it opened. MainActivity now records when it starts one of its
     * own activities and ignores the leave hint that launch itself produces.
     */
    @Test
    fun b06_onUserLeaveHint_ignoresTheHintProducedByLaunchingOwnActivity() {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(context.packageName, "org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver")
        shadowOf(dpm).setDeviceOwner(adminComponent)

        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        val activity = controller.get()
        val shadowActivity = shadowOf(activity)

        // Exactly what CameraActivity's own launch does: start one of this app's own activities.
        activity.startActivity(
            Intent().setClassName(activity.packageName, "org.calmaphone.app.features.camera.CameraActivity")
        )
        // Consume the intent that launch itself recorded.
        assertThat(shadowActivity.nextStartedActivity).isNotNull()

        // The leave hint THAT LAUNCH PRODUCES must not re-front the launcher over the camera.
        triggerOnUserLeaveHint(activity)

        assertThat(shadowActivity.nextStartedActivity).isNull()
        controller.destroy()
    }

    /** Control case: outside the own-launch window, a Device Owner leave hint DOES re-front. */
    @Test
    fun b06_onUserLeaveHint_stillRefrontsOutsideTheOwnLaunchWindow() {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(context.packageName, "org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver")
        shadowOf(dpm).setDeviceOwner(adminComponent)

        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        val activity = controller.get()
        val shadowActivity = shadowOf(activity)

        // No own-activity launch happened: advance clock past the initial launch window
        // since Robolectric's elapsedRealtime starts near 0.
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(5_000))
        triggerOnUserLeaveHint(activity)

        val started = shadowActivity.nextStartedActivity
        assertThat(started).isNotNull()
        assertThat(started!!.component?.className).isEqualTo(MainActivity::class.java.name)
        controller.destroy()
    }

    /**
     * T-144: In DO mode, verify that no role dialog is rendered / launched while
     * the senior route ("home") is active.
     */
    @Test
    fun t144_doMode_noRoleDialogWhileSeniorRouteActive() {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(context.packageName, "org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver")
        shadowOf(dpm).setDeviceOwner(adminComponent)

        MainActivity.hasRequestedDialerRole = false

        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        val activity = controller.get()
        activity.currentScreenRoute = "home"

        controller.resume()

        val shadowActivity = shadowOf(activity)
        val started = shadowActivity.nextStartedActivity
        assertThat(started).isNull()
        controller.destroy()
    }

    /**
     * T-144: In DO mode, verify that role acquisition / prompt is allowed when
     * an admin route ("admin_settings") is active.
     */
    @Test
    fun t144_doMode_roleDialogAllowedInAdminRoute() {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(context.packageName, "org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver")
        shadowOf(dpm).setDeviceOwner(adminComponent)

        MainActivity.hasRequestedDialerRole = false

        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        val activity = controller.get()
        activity.currentScreenRoute = "admin_settings"

        controller.resume()

        assertThat(MainActivity.hasRequestedDialerRole).isTrue()
        controller.destroy()
    }

    /**
     * T-144: Below API 34, verify that DO mode prompts in admin context but never
     * on the senior's screen.
     */
    @Test
    @Config(sdk = [33])
    fun t144_doMode_belowApi34_promptsInAdminRoute_butNeverOnSeniorRoute() {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(context.packageName, "org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver")
        shadowOf(dpm).setDeviceOwner(adminComponent)

        MainActivity.hasRequestedDialerRole = false

        // 1. On "home": no prompt and hasRequestedDialerRole remains false
        val homeController = Robolectric.buildActivity(MainActivity::class.java).create()
        val homeActivity = homeController.get()
        homeActivity.currentScreenRoute = "home"
        homeController.resume()
        assertThat(shadowOf(homeActivity).nextStartedActivity).isNull()
        assertThat(MainActivity.hasRequestedDialerRole).isFalse()
        homeController.destroy()

        // 2. On "admin_settings": caregiver is prompted
        val adminController = Robolectric.buildActivity(MainActivity::class.java).create()
        val adminActivity = adminController.get()
        adminActivity.currentScreenRoute = "admin_settings"
        adminController.resume()
        assertThat(MainActivity.hasRequestedDialerRole).isTrue()
        adminController.destroy()
    }
}
