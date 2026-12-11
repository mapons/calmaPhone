package org.calmaphone.app.core.admin

import android.util.Log
import org.calmaphone.app.core.contracts.IDevicePolicyController
import org.calmaphone.app.core.util.catchNonCancellation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * T-308: keeps Android's keyguard in step with the caregiver's lock type on a Device Owner phone.
 *
 * The lock type is `LOCKSCREEN_ENABLED`: on is the Calma padlock, which needs Android's keyguard
 * disabled; off is Android's own lock, which needs it back. [DeviceOwnerPolicyManager] applies it
 * at provisioning and re-asserts it on startup, but every later change only writes the setting --
 * the admin card, the permissions-screen toggle, a settings import, a remote change -- so this
 * observes the setting and applies each value as it arrives, the current one first.
 *
 * Device Owner only, checked for every value: on a standard phone the padlock does not exist and
 * the keyguard is not ours to touch, and Device Owner can be revoked in-process.
 *
 * Never leaves the phone with neither lock: the keyguard is disabled only for a stored padlock
 * choice, which is exactly when MainActivity shows the padlock. Started after the startup
 * apply/repair so that its first value, read from the real settings snapshot, has the last word
 * over anything applied before the store had loaded.
 */
class KeyguardPolicySync(
    private val devicePolicyController: IDevicePolicyController,
    private val padlockEnabled: Flow<Boolean>
) {

    /** Applies the current lock type, then every change, for as long as [scope] lives. */
    fun start(scope: CoroutineScope): Job = scope.launch { run() }

    /** Never returns: applies each distinct lock type [padlockEnabled] emits. */
    suspend fun run() {
        padlockEnabled.distinctUntilChanged().collect { apply(it) }
    }

    /** One lock type: the padlock disables Android's keyguard, Android's lock enables it. */
    fun apply(padlockEnabled: Boolean) {
        catchNonCancellation(TAG, "Could not apply the keyguard policy") {
            if (!devicePolicyController.isDeviceOwner()) return@catchNonCancellation
            devicePolicyController.disableKeyguard(padlockEnabled)
            Log.i(TAG, if (padlockEnabled) "Keyguard disabled: Calma padlock" else "Keyguard enabled: Android lock")
        }
    }

    /**
     * T-318: crash-loop safe mode. The padlock is never routed there (`decideRootRoute` skips it
     * while `isSafeMode`) and the startup apply/sync is skipped, so a keyguard that was disabled
     * for the padlock would stay disabled and leave the phone with no lock at all. Gives Android's
     * keyguard back, the one lock that needs none of the app's screens. Device Owner only.
     *
     * Not a change of the stored choice: the next normal startup applies the stored lock type
     * again (startup apply/repair, then [start]'s first value).
     */
    fun applySafeMode() {
        catchNonCancellation(TAG, "Could not re-enable the keyguard in safe mode") {
            if (!devicePolicyController.isDeviceOwner()) return@catchNonCancellation
            devicePolicyController.disableKeyguard(false)
            Log.w(TAG, "Safe mode: keyguard enabled so the phone is never left without a lock")
        }
    }

    private companion object {
        const val TAG = "KeyguardPolicySync"
    }
}
