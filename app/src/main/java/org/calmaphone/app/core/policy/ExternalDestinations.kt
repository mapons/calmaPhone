package org.calmaphone.app.core.policy

import org.calmaphone.app.BuildConfig
import org.calmaphone.app.core.settings.BooleanSetting
import org.calmaphone.app.core.settings.SettingsCatalog

/**
 * Closed allow-list of screens reachable from an `OPEN_DESTINATION` intent extra.
 *
 * MainActivity is exported because it is the HOME activity, so any app installed on the device can
 * start it with arbitrary extras. Feeding that extra straight to `navController.navigate()` let a
 * caller land on the admin console without passing the PIN gate, and let an unknown value throw
 * inside a `LaunchedEffect`, which crashes the launcher on every resume until the intent is cleared.
 *
 * Resolution is therefore closed by construction: anything not named here is rejected. Admin routes
 * are deliberately absent and must never be added -- admin is reached only through the PIN screen.
 * The setup wizard is absent too (B-03): its presets rewrite the kiosk configuration, so an
 * outside caller reaching it would reconfigure the phone without the PIN.
 * The SMS screen is listed only in the distribution that ships the SMS feature.
 *
 * T-120 (SEC-11): being on the list is not enough. A route whose feature the caregiver switched
 * off is closed from outside too -- the senior cannot reach the camera from Home when it is off,
 * so another app must not be able to open it for them. [isSwitchedOn] answers that, and the
 * navigation graph sends a closed route to Home instead.
 */
object ExternalDestinations {

    /**
     * Every route an outside caller may ask for, with the caregiver switch that must be on for it
     * to open. `null` means the route has no switch of its own.
     */
    private val TOGGLES: Map<String, BooleanSetting?> = buildMap {
        put("gallery", SettingsCatalog.GALLERY_APP_ENABLED)
        put("camera", SettingsCatalog.CAMERA_APP_ENABLED)
        if (BuildConfig.SMS_FEATURE_SUPPORTED) put("sms", SettingsCatalog.SMS_APP_ENABLED)
        put("intro", null)
    }

    /** The only routes an outside caller may ask for. */
    val ALLOWED: Set<String> = TOGGLES.keys

    /**
     * Returns the route to navigate to, or null if the caller asked for something it may not have.
     */
    fun resolve(raw: String?): String? {
        val dest = raw?.trim().orEmpty()
        if (dest.isEmpty()) return null
        return if (dest in ALLOWED) dest else null
    }

    /** The caregiver switch behind [route], or null when the route has none. */
    fun toggleFor(route: String): BooleanSetting? = TOGGLES[route]

    /**
     * Whether [route] may open now, given how [isOn] reads a caregiver switch. A route without a
     * switch of its own is always on.
     */
    fun isSwitchedOn(route: String, isOn: (BooleanSetting) -> Boolean): Boolean {
        val toggle = toggleFor(route) ?: return true
        return isOn(toggle)
    }
}
