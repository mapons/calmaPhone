package org.calmaphone.app.core.contracts

import android.app.Activity

/**
 * Contract for interacting with the Android Keyguard (lock screen).
 * Decouples platform KeyguardManager to facilitate unit testing with Robolectric.
 */
interface IKeyguardController {
    /** Whether the keyguard is currently locked. */
    val isKeyguardLocked: Boolean

    /** Whether the device has a secure lock method (PIN, pattern, password, or biometrics). */
    val isDeviceSecure: Boolean

    /**
     * Requests the system to dismiss the native keyguard.
     * If the keyguard is insecure (none or swipe), onDismissSucceeded is called immediately.
     * If the keyguard is secure, the native bouncer is shown to prompt for PIN/fingerprint.
     */
    fun requestDismissKeyguard(
        activity: Activity,
        onDismissSucceeded: () -> Unit,
        onDismissCancelled: () -> Unit = {},
        onDismissError: () -> Unit = {}
    )
}
