package org.calmaphone.app.core.admin

import org.calmaphone.app.core.contracts.IDevicePolicyController
import org.calmaphone.app.testing.FakeDevicePolicyController
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T-308: Android's keyguard follows the caregiver's lock type on a Device Owner phone -- the
 * padlock disables it, Android's lock re-enables it -- and is never touched on a standard phone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KeyguardPolicySyncTest {

    private fun keyguardCalls(fake: FakeDevicePolicyController) =
        fake.calls.filter { it.startsWith("disableKeyguard") }

    @Test
    fun `device owner applies the current lock type at start`() = runTest {
        val fake = FakeDevicePolicyController(deviceOwner = true)
        val lockType = MutableStateFlow(true)

        KeyguardPolicySync(fake, lockType).start(backgroundScope)
        runCurrent()

        assertThat(fake.keyguardDisabled).isTrue()
        assertThat(keyguardCalls(fake)).containsExactly("disableKeyguard(true)")
    }

    @Test
    fun `device owner follows every change of the lock type`() = runTest {
        val fake = FakeDevicePolicyController(deviceOwner = true)
        val lockType = MutableStateFlow(true)
        KeyguardPolicySync(fake, lockType).start(backgroundScope)
        runCurrent()

        // Caregiver picks Android's lock: the keyguard comes back.
        lockType.value = false
        runCurrent()
        assertThat(fake.keyguardDisabled).isFalse()

        // And the padlock again: the keyguard goes away.
        lockType.value = true
        runCurrent()
        assertThat(fake.keyguardDisabled).isTrue()

        assertThat(keyguardCalls(fake)).containsExactly(
            "disableKeyguard(true)",
            "disableKeyguard(false)",
            "disableKeyguard(true)"
        ).inOrder()
    }

    @Test
    fun `standard mode never touches the keyguard`() = runTest {
        val fake = FakeDevicePolicyController(deviceOwner = false)
        val lockType = MutableStateFlow(true)
        KeyguardPolicySync(fake, lockType).start(backgroundScope)
        runCurrent()

        lockType.value = false
        runCurrent()
        lockType.value = true
        runCurrent()

        assertThat(keyguardCalls(fake)).isEmpty()
        assertThat(fake.keyguardDisabled).isNull()
    }

    @Test
    fun `device owner revoked in process stops the sync from touching the keyguard`() = runTest {
        val fake = FakeDevicePolicyController(deviceOwner = true)
        val lockType = MutableStateFlow(true)
        KeyguardPolicySync(fake, lockType).start(backgroundScope)
        runCurrent()

        fake.deviceOwner = false
        lockType.value = false
        runCurrent()

        assertThat(keyguardCalls(fake)).containsExactly("disableKeyguard(true)")
    }

    /**
     * The startup ordering this class exists for: a policy applied before the settings had loaded
     * (the catalog default, the padlock) is corrected by the sync's first value, the stored choice,
     * so a phone whose caregiver chose Android's lock is never left with neither lock.
     */
    @Test
    fun `first value overrides a keyguard policy applied from a stale default`() = runTest {
        val fake = FakeDevicePolicyController(deviceOwner = true)
        fake.disableKeyguard(true) // startup apply that saw the not-yet-loaded default

        KeyguardPolicySync(fake, MutableStateFlow(false)).start(backgroundScope)
        runCurrent()

        assertThat(fake.keyguardDisabled).isFalse()
    }

    @Test
    fun `a failing policy call does not stop later changes`() = runTest {
        val fake = FakeDevicePolicyController(deviceOwner = true)
        var failNext = true
        val flaky = object : IDevicePolicyController by fake {
            override fun disableKeyguard(disable: Boolean) {
                if (failNext) {
                    failNext = false
                    throw IllegalStateException("DPM refused")
                }
                fake.disableKeyguard(disable)
            }
        }
        val lockType = MutableStateFlow(true)
        val job = KeyguardPolicySync(flaky, lockType).start(backgroundScope)
        runCurrent()
        assertThat(fake.keyguardDisabled).isNull()

        lockType.value = false
        runCurrent()

        assertThat(job.isActive).isTrue()
        assertThat(fake.keyguardDisabled).isFalse()
    }

    @Test
    fun `apply is a no-op outside device owner and direct inside it`() {
        val standard = FakeDevicePolicyController(deviceOwner = false)
        KeyguardPolicySync(standard, MutableStateFlow(true)).apply(true)
        assertThat(keyguardCalls(standard)).isEmpty()

        val owner = FakeDevicePolicyController(deviceOwner = true)
        KeyguardPolicySync(owner, MutableStateFlow(true)).apply(false)
        assertThat(owner.keyguardDisabled).isFalse()
    }

    // T-318: crash-loop safe mode never routes to the padlock, so the keyguard must come back.

    @Test
    fun `safe mode on a device owner phone with the padlock stored re-enables the keyguard`() {
        val fake = FakeDevicePolicyController(deviceOwner = true)
        fake.disableKeyguard(true) // applied earlier for the stored padlock choice, persisted by DPM

        KeyguardPolicySync(fake, MutableStateFlow(true)).applySafeMode()

        assertThat(fake.keyguardDisabled).isFalse()
        assertThat(keyguardCalls(fake)).containsExactly("disableKeyguard(true)", "disableKeyguard(false)").inOrder()
    }

    @Test
    fun `safe mode outside device owner leaves the keyguard untouched`() {
        val fake = FakeDevicePolicyController(deviceOwner = false)

        KeyguardPolicySync(fake, MutableStateFlow(true)).applySafeMode()

        assertThat(keyguardCalls(fake)).isEmpty()
        assertThat(fake.keyguardDisabled).isNull()
    }

    @Test
    fun `a failing keyguard call in safe mode is logged and does not throw`() {
        val fake = FakeDevicePolicyController(deviceOwner = true)
        val refusing = object : IDevicePolicyController by fake {
            override fun disableKeyguard(disable: Boolean) = throw IllegalStateException("DPM refused")
        }

        KeyguardPolicySync(refusing, MutableStateFlow(true)).applySafeMode()

        assertThat(keyguardCalls(fake)).isEmpty()
    }

    @Test
    fun `leaving safe mode restores the stored padlock choice`() = runTest {
        val fake = FakeDevicePolicyController(deviceOwner = true)
        val lockType = MutableStateFlow(true)
        KeyguardPolicySync(fake, lockType).applySafeMode()
        assertThat(fake.keyguardDisabled).isFalse()

        // Next process, no longer in safe mode: the normal startup sync applies the stored type.
        KeyguardPolicySync(fake, lockType).start(backgroundScope)
        runCurrent()

        assertThat(fake.keyguardDisabled).isTrue()
    }
}
