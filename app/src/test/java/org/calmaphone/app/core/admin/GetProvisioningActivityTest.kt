package org.calmaphone.app.core.admin

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T-126 & T-164: `GetProvisioningActivity` tests.
 * Verifies:
 *  - Refusal to run post-OOBE (user_setup_complete == 1).
 *  - Intercepting Back press with confirmation dialog (does not immediately finish).
 *  - Honoring allowed provisioning modes extra (EXTRA_PROVISIONING_ALLOWED_PROVISIONING_MODES).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GetProvisioningActivityTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val app: CalmaLauncherApp
        get() = context.applicationContext as CalmaLauncherApp

    @Before
    fun setUp() {
        runBlocking {
            app.container.pinSecurityManager.setQrProvisioned(false)
        }
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 0)
    }

    @Test
    fun testSetupComplete_finishesWithoutTouchingQrProvisioned() = runBlocking {
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 1)

        val activity = Robolectric.buildActivity(GetProvisioningActivity::class.java).create().get()

        assertThat(activity.isFinishing).isTrue()
        assertThat(app.container.pinSecurityManager.isQrProvisioned.first()).isFalse()
    }

    @Test
    fun testSetupIncomplete_doesNotShortCircuit() {
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 0)

        val activity = Robolectric.buildActivity(GetProvisioningActivity::class.java).create().get()

        assertThat(activity.isFinishing).isFalse()
    }

    @Test
    fun testBackPress_showsConfirmationDialog_doesNotFinishImmediately() {
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 0)

        val controller = Robolectric.buildActivity(GetProvisioningActivity::class.java)
        val activity = controller.create().start().resume().get()

        assertThat(activity.isFinishing).isFalse()
        assertThat(activity.isBackDialogVisibleState).isFalse()

        // Trigger back
        activity.onBackPressedDispatcher.onBackPressed()

        // Confirmation dialog must be shown, activity must NOT finish immediately
        assertThat(activity.isBackDialogVisibleState).isTrue()
        assertThat(activity.isFinishing).isFalse()
    }

    @Test
    fun testAllowedModes_fullyManagedModeAllowed_activityRuns() {
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 0)

        val intent = Intent().apply {
            putIntegerArrayListExtra(
                DevicePolicyManager.EXTRA_PROVISIONING_ALLOWED_PROVISIONING_MODES,
                arrayListOf(
                    DevicePolicyManager.PROVISIONING_MODE_FULLY_MANAGED_DEVICE,
                    DevicePolicyManager.PROVISIONING_MODE_MANAGED_PROFILE
                )
            )
        }

        val activity = Robolectric.buildActivity(GetProvisioningActivity::class.java, intent)
            .create().start().resume().get()

        assertThat(activity.isFinishing).isFalse()
    }

    @Test
    fun testAllowedModes_fullyManagedModeNotAllowed_detectsIncompatibleMode() {
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 0)

        val intent = Intent().apply {
            putIntegerArrayListExtra(
                DevicePolicyManager.EXTRA_PROVISIONING_ALLOWED_PROVISIONING_MODES,
                arrayListOf(DevicePolicyManager.PROVISIONING_MODE_MANAGED_PROFILE)
            )
        }

        val activity = Robolectric.buildActivity(GetProvisioningActivity::class.java, intent)
            .create().start().resume().get()

        // Activity stays open on incompatible screen warning without allowing fully managed setup
        assertThat(activity.isFinishing).isFalse()
    }
}
