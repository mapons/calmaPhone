package org.calmaphone.app.core.designsystem

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Tactile feedback that works on every version this app supports.
 *
 * A-01: the call sites used `HapticFeedbackConstants.CONFIRM` and `REJECT` directly. Both were
 * added in API 30, and `View.performHapticFeedback` does not throw for an unknown constant -- it
 * returns false and does nothing. So on Android 6 through 10 no button, no keypad digit and no
 * padlock ever vibrated, silently, on exactly the low-end hardware this product targets. Tactile
 * feedback is one of the three design tenets, so losing it on most of the supported range is not
 * a cosmetic problem.
 *
 * Each helper names an intent rather than a constant, and picks the best constant the running
 * platform actually has.
 */
object SeniorHaptics {

    /** An action was accepted: a button fired, the padlock opened. */
    fun confirm(view: View) = perform(view, HapticFeedbackConstants.CONFIRM, HapticFeedbackConstants.VIRTUAL_KEY)

    /** An action was refused: a wrong PIN, an unlock that did not complete. */
    fun reject(view: View) = perform(view, HapticFeedbackConstants.REJECT, HapticFeedbackConstants.LONG_PRESS)

    /** A key or tile was touched. Available on every supported API, so no fallback is needed. */
    fun tap(view: View) = perform(view, HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.KEYBOARD_TAP)

    /** A sustained press completed, e.g. the admin gate. */
    fun longPress(view: View) = perform(view, HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.LONG_PRESS)

    /**
     * @param modern the expressive constant, used from API 30 on.
     * @param legacy the closest equivalent that exists since API 23.
     */
    private fun perform(view: View, modern: Int, legacy: Int) {
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) modern else legacy
        // S-18 / T-205: FLAG_IGNORE_GLOBAL_SETTING ensures tactile feedback is delivered even when
        // the platform or OEM touch-feedback toggle is disabled globally. Caregiver intent beats
        // the system-wide setting on low-end OEM skins.
        view.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
    }
}
