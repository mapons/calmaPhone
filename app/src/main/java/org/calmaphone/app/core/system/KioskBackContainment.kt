package org.calmaphone.app.core.system

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher

/**
 * The floor of the Back stack: Back never leaves the launcher (T-01).
 *
 * Until `targetSdk` 34 this was an `Activity.onBackPressed()` override that delegated to the
 * dispatcher and otherwise did nothing. From `targetSdk` 36, predictive back is on by default and
 * that override is never called; `KEYCODE_BACK` is not dispatched either. What the system consults
 * instead is the [OnBackPressedDispatcher]: while it has an enabled callback the Activity owns the
 * gesture, and when it has none the system runs its own back-to-home animation and finishes the
 * task -- which for a kiosk would be an undefined state.
 *
 * So the launcher keeps ONE always-enabled callback at the bottom of the stack. Callbacks are
 * consulted newest first, so every screen's `BackHandler` (hang up the call, close the dialog,
 * leave the submenu) registers later and outranks it; this one only answers when no screen has
 * an opinion, and its answer is to do nothing. The system never sees an unhandled Back.
 */
class KioskBackContainment private constructor() : OnBackPressedCallback(true) {

    /** How many Back presses reached the floor. For diagnostics and tests. */
    @Volatile
    var swallowedCount: Int = 0
        private set

    override fun handleOnBackPressed() {
        swallowedCount++
    }

    companion object {
        /**
         * Installs the floor on [dispatcher]. Call before any screen registers its own callback
         * -- in practice, from `Activity.onCreate` before `setContent` -- so it is the oldest and
         * therefore the last consulted.
         */
        fun install(dispatcher: OnBackPressedDispatcher): KioskBackContainment {
            val floor = KioskBackContainment()
            dispatcher.addCallback(floor)
            return floor
        }

        fun install(activity: ComponentActivity): KioskBackContainment =
            install(activity.onBackPressedDispatcher)
    }
}
