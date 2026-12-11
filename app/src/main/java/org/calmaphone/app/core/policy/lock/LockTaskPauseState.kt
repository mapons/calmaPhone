package org.calmaphone.app.core.policy.lock

/**
 * The single "kiosk containment is temporarily released" flag.
 *
 * K-02: there used to be two of them -- one inside `DeviceOwnerPolicyManager`, one inside the
 * `ILockTaskController` delegate in `AppContainer` -- and they drifted apart, because different
 * callers cleared different ones:
 *
 * - `KioskGate.releaseForSystemScreen` set BOTH before opening a system screen.
 * - `MainActivity.onResume` cleared only the `DeviceOwnerPolicyManager` one.
 * - `reArmScreenPinningIfNeeded` cleared only the controller one, and only on an admin route.
 *
 * So in non-Device-Owner mode the controller stayed paused after any senior-side excursion, and
 * `start()` refused to arm for every caller until a caregiver opened the admin console. That is
 * the mechanism behind K-01's symptom and a latent return of C-05, which was fixed once already.
 *
 * One instance is created in the container and handed to both, so "paused" has exactly one
 * answer. Volatile because it is written from the main thread and read from lifecycle callbacks
 * and the overlay guard.
 */
class LockTaskPauseState {

    @Volatile
    var isPaused: Boolean = false
        private set

    /** Containment released on purpose, to let a system screen come forward. */
    fun pause() {
        isPaused = true
    }

    /** Back inside the launcher: containment may be armed again. */
    fun resume() {
        isPaused = false
    }
}
