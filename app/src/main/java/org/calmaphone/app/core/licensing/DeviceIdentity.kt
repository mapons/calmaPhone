package org.calmaphone.app.core.licensing

import android.content.Context
import android.provider.Settings
import android.util.Log

/**
 * The identity an activation code is bound to and a remote trial record is keyed by.
 *
 * `ANDROID_ID` is scoped to the app's signing key on Android 8+, so it survives an uninstall and
 * reinstall of this app -- which is what makes a remote trial record worth keeping -- and it is
 * reset only by a factory reset. It is also short enough to read out over the phone to whoever is
 * issuing a code.
 */
object DeviceIdentity {

    /** Used when the system refuses to answer, so callers never bind a code to an empty string. */
    const val UNKNOWN = "unknown-device"

    // Lint's HardwareIds warning is about tracking. This id never leaves the device except when
    // the caregiver reads it out to have a code issued for this very phone; nothing is ever
    // uploaded with it.
    @android.annotation.SuppressLint("HardwareIds")
    fun of(context: Context): String =
        try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
                ?.takeIf { it.isNotBlank() }
                ?: UNKNOWN.also { Log.e(TAG, "ANDROID_ID is blank; device-bound codes will not match this phone") }
        } catch (e: Exception) {
            // SEC-09: the fallback identity never matches a device-bound code (the verifier fails
            // closed on it), so a device stuck here cannot redeem bound codes -- worth a loud log.
            Log.e(TAG, "ANDROID_ID lookup failed; device-bound codes will not match this phone", e)
            UNKNOWN
        }

    private const val TAG = "DeviceIdentity"
}
