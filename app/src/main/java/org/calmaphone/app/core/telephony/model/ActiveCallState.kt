package org.calmaphone.app.core.telephony.model

import android.net.Uri

/**
 * The state of the call currently in progress, as the rest of the app sees it.
 *
 * M-02: this used to be declared inside `features/call/ActiveCallScreen.kt`, which meant
 * `core/telephony` -- the InCallService and the broadcast receiver that PRODUCE this state -- had
 * to import from `features` to describe their own output. Dependencies ran backwards, and the
 * parallel Qt target, which reuses the core layer and has no Compose screens at all, could not
 * take `core/telephony` without dragging a Compose file along with it.
 */
sealed class ActiveCallState {

    /**
     * Identity of the CALL, not of this particular value.
     *
     * C-03: the caller's name and photo now arrive in a second emission, once the contacts
     * provider has been read off the main thread. Keying effects on the whole state object would
     * restart the duration timer, the auto-dismiss countdown and the pulse animation every time
     * that identity landed. They key on this instead, which does not change when only the display
     * details do.
     */
    val identity: String
        get() = when (this) {
            is Ringing -> "ringing:" + callerNumber
            is Dialing -> "dialing:" + contactNumber
            is Ongoing -> "ongoing:" + contactNumber
            is Error -> "error:" + contactNumber
        }

    data class Ringing(
        val callerName: String,
        val callerNumber: String,
        val photoUri: Uri? = null,
        val isUnknownCaller: Boolean = false,
        val autoAnswerSecondsRemaining: Int? = null
    ) : ActiveCallState()

    data class Dialing(
        val contactName: String,
        val contactNumber: String,
        val photoUri: Uri? = null
    ) : ActiveCallState()

    data class Ongoing(
        val contactName: String,
        val contactNumber: String,
        val photoUri: Uri? = null,
        val isUnknownCaller: Boolean = false
    ) : ActiveCallState()

    data class Error(
        val contactName: String,
        val contactNumber: String,
        val errorMessage: String,
        val photoUri: Uri? = null
    ) : ActiveCallState()
}
