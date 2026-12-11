package org.calmaphone.app.core.licensing

/**
 * A remote record of when a device's trial began, so a reinstall does not start a fresh one.
 *
 * Local storage is wiped with the app, so on its own the trial is only as long as the caregiver's
 * patience for reinstalling. A backend keyed by [DeviceIdentity] closes that: the first launch
 * asks whether this device has been seen before and, if so, keeps the original date.
 *
 * There is no backend yet. [NoOp] is what ships; a Firebase-backed implementation plugs in here
 * when the caregiver portal arrives, with no change to the callers.
 */
interface ITrialAnchorSync {

    /** The trial start recorded for [deviceId], or null when there is none or the backend is unreachable. */
    suspend fun fetchTrialStart(deviceId: String): Long?

    /** Records [startedAt] for [deviceId]. Best effort; a failure must not block the trial. */
    suspend fun recordTrialStart(deviceId: String, startedAt: Long)

    object NoOp : ITrialAnchorSync {
        override suspend fun fetchTrialStart(deviceId: String): Long? = null
        override suspend fun recordTrialStart(deviceId: String, startedAt: Long) = Unit
    }
}
