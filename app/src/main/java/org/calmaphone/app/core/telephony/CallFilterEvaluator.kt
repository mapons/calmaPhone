package org.calmaphone.app.core.telephony

import android.content.Context
import android.os.Build
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.util.Log
import org.calmaphone.app.core.data.ContactsRepository
import org.calmaphone.app.core.data.EmergencyContact

/**
 * Evaluates whether an incoming call should be allowed or blocked based on the configured [CallFilterMode].
 */
object CallFilterEvaluator {

    private const val TAG = "CallFilterEvaluator"

    private val STANDARD_EMERGENCY_NUMBERS = setOf(
        "112", "911", "999", "091", "092", "061", "080", "100", "085", "106"
    )

    fun isEmergencyNumber(context: Context, number: String): Boolean {
        val clean = number.trim()
        if (clean.isBlank()) return false
        if (clean in STANDARD_EMERGENCY_NUMBERS) return true

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
                @Suppress("DEPRECATION")
                tm?.isEmergencyNumber(clean) ?: PhoneNumberUtils.isEmergencyNumber(clean)
            } else {
                @Suppress("DEPRECATION")
                PhoneNumberUtils.isEmergencyNumber(clean)
            }
        } catch (e: Exception) {
            clean in STANDARD_EMERGENCY_NUMBERS
        }
    }

    /**
     * Determines whether an incoming call from [rawNumber] should be allowed under the given [filterMode].
     * Emergency numbers are always allowed regardless of filter.
     */
    /**
     * Whether an INCOMING call is allowed by the configured filter.
     *
     * The name says "incoming" on purpose (C-11): this filter is inbound-only -- the setting is
     * presented to the caregiver as "Incoming Call Filter" -- and calling it on an outgoing call
     * made the launcher hang up calls the user had just placed. At an outgoing call site the name
     * now reads visibly wrong.
     */
    fun shouldAllowIncomingCall(
        context: Context,
        rawNumber: String,
        filterMode: CallFilterMode,
        contactsRepository: ContactsRepository,
        emergencyContacts: List<EmergencyContact> = emptyList()
    ): Boolean {
        val cleanNumber = rawNumber.trim()

        // Emergency numbers are ALWAYS permitted
        if (isEmergencyNumber(context, cleanNumber)) {
            Log.d(TAG, "Call allowed: emergency number")
            return true
        }

        // AUDIT-INT-03: Caregiver/Family emergency contacts configured in User Identity / SOS
        // are ALWAYS permitted, even when filterMode is FAVORITES_ONLY or CONTACTS_ONLY.
        val isEmergencyContactMatch = emergencyContacts.any { ec ->
            ec.phoneNumber.isNotBlank() && (
                cleanNumber == ec.phoneNumber.trim() ||
                try {
                    @Suppress("DEPRECATION")
                    PhoneNumberUtils.compare(context, cleanNumber, ec.phoneNumber)
                } catch (e: Exception) {
                    false
                }
            )
        }
        if (isEmergencyContactMatch) {
            Log.d(TAG, "Call allowed: configured emergency contact")
            return true
        }

        // Mode ALL allows every call
        if (filterMode == CallFilterMode.ALL) {
            return true
        }

        // If number is blank/hidden (private call), it cannot be matched to contacts
        if (cleanNumber.isBlank()) {
            Log.w(TAG, "Call from private/hidden number blocked by $filterMode")
            return false
        }

        // U-05: fail OPEN when the address book cannot be read. READ_CONTACTS revoked, or the
        // provider throwing, used to look exactly like "this person is not in your contacts", so
        // CONTACTS_ONLY / FAVORITES_ONLY rejected EVERY incoming call -- and invisibly, because the
        // screening response skips the notification. A phone that cannot check its filter must let
        // the call through; being unreachable is the one failure this product must never have.
        //
        // Cache only, never a provider query: this runs inside onCallAdded, the PHONE_STATE
        // broadcast and onScreenCall, all delivered on the main thread, and getContacts() re-reads
        // the whole provider whenever the cache has expired or was invalidated -- i.e. on the first
        // call after any long idle, exactly when the answer screen must be drawn. A cold cache is
        // treated like an unreadable book: the call rings, and a background refresh makes sure
        // the next one is judged.
        if (contactsRepository.cachedContactsOrNull() == null) {
            contactsRepository.refreshAsync()
            Log.w(TAG, "Contacts not cached or not readable: allowing the call rather than filtering blind")
            return true
        }

        val contact = contactsRepository.getCachedContactByNumber(cleanNumber)
        val allowed = when (filterMode) {
            CallFilterMode.ALL -> true
            CallFilterMode.CONTACTS_ONLY -> contact != null
            CallFilterMode.FAVORITES_ONLY -> contact != null && contact.isStarred
        }

        Log.d(TAG, "Call evaluation: filterMode=$filterMode, matched=${contact != null}, starred=${contact?.isStarred} -> allowed=$allowed")
        return allowed
    }
}
