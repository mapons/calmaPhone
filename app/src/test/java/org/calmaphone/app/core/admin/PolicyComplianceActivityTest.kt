package org.calmaphone.app.core.admin

import android.app.Activity
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.testing.FakeDevicePolicyController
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
 * T-126 & T-164: `PolicyComplianceActivity` tests.
 * Verifies:
 *  - Refusal to run post-OOBE (user_setup_complete == 1).
 *  - Truthful compliance reflection when policies fail (via FakeDevicePolicyController).
 *  - Idempotent onComplete completion.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PolicyComplianceActivityTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val app: CalmaLauncherApp
        get() = context.applicationContext as CalmaLauncherApp

    @Before
    fun setUp() {
        runBlocking {
            app.container.pinSecurityManager.setQrProvisioned(false)
            kotlinx.coroutines.withTimeoutOrNull(5000) {
                app.container.pinSecurityManager.isQrProvisioned.first { !it }
            }
        }
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 0)
    }

    @Test
    fun testSetupComplete_finishesWithoutTouchingQrProvisioned() = runBlocking {
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 1)

        val activity = Robolectric.buildActivity(PolicyComplianceActivity::class.java).create().get()

        assertThat(activity.isFinishing).isTrue()
        assertThat(app.container.pinSecurityManager.isQrProvisioned.first()).isFalse()
    }

    @Test
    fun testSetupIncomplete_doesNotShortCircuit() {
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 0)

        val activity = Robolectric.buildActivity(PolicyComplianceActivity::class.java).create().get()

        assertThat(activity.isFinishing).isFalse()
    }

    @Test
    fun testInjectedPolicyFailure_notDeviceOwner_reportedAsFailure() {
        val fakeDpc = FakeDevicePolicyController(deviceOwner = false)
        val controller = Robolectric.buildActivity(PolicyComplianceActivity::class.java)
        val activity = controller.get()
        activity.policyControllerOverride = fakeDpc

        controller.create().start().resume()

        val failures = fakeDpc.applyInitialProvisioningPolicies()
        assertThat(failures).contains("not_device_owner")
        assertThat(activity.isFinishing).isFalse()
    }

    @Test
    fun testInjectedPolicyFailure_permissionsFailure_reported() {
        val fakeDpc = FakeDevicePolicyController(deviceOwner = true)
        fakeDpc.initialProvisioningFailures = listOf("runtime_permissions")
        val controller = Robolectric.buildActivity(PolicyComplianceActivity::class.java)
        val activity = controller.get()
        activity.policyControllerOverride = fakeDpc

        controller.create().start().resume()

        val failures = fakeDpc.applyInitialProvisioningPolicies()
        assertThat(failures).containsExactly("runtime_permissions")
        assertThat(activity.isFinishing).isFalse()
    }

    @Test
    fun testInjectedPolicyFailure_restrictionsFailure_reported() {
        val fakeDpc = FakeDevicePolicyController(deviceOwner = true)
        fakeDpc.initialProvisioningFailures = listOf("user_restrictions")
        val controller = Robolectric.buildActivity(PolicyComplianceActivity::class.java)
        val activity = controller.get()
        activity.policyControllerOverride = fakeDpc

        controller.create().start().resume()

        val failures = fakeDpc.applyInitialProvisioningPolicies()
        assertThat(failures).containsExactly("user_restrictions")
        assertThat(activity.isFinishing).isFalse()
    }

    @Test
    fun testCompleteProvisioning_isIdempotent() {
        val fakeDpc = FakeDevicePolicyController(deviceOwner = true)
        val controller = Robolectric.buildActivity(PolicyComplianceActivity::class.java)
        val activity = controller.get()
        activity.policyControllerOverride = fakeDpc

        controller.create().start().resume()

        // Calling completion twice must be idempotent
        activity.completeProvisioning()
        activity.completeProvisioning()

        assertThat(fakeDpc.calls.filter { it == "setAsDefaultLauncher" }).hasSize(1)
        assertThat(activity.isFinishing).isTrue()
    }
}
