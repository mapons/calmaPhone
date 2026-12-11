package org.calmaphone.app.core.policy

import org.calmaphone.app.core.data.EmergencyContact

/**
 * The single answer to "does the SOS button exist, and whom does it call?".
 *
 * That question is asked in four places that must agree or the Home grid, the app drawer, the
 * admin favourite-slot counter and the padlock disagree about capacity (C-07): the Home view
 * model, the drawer, the admin apps submenu and the senior padlock. Each of them combines the
 * caregiver toggle (`SOS_BUTTON_ENABLED`) with the emergency contacts and calls this function, so
 * the rule lives here and nowhere else.
 */
object SosPolicy {

    /**
     * The contact SOS calls: the first one that has a dialable number, or null when the caregiver
     * switched the button off or there is nobody to call.
     */
    fun target(enabled: Boolean, contacts: List<EmergencyContact>): EmergencyContact? =
        if (enabled) contacts.firstOrNull { it.phoneNumber.isNotBlank() } else null

    /**
     * Same as [target] for callers that hold the raw `user_identity_contacts_json` value.
     * [EmergencyContact.listFromJson] already maps malformed JSON to an empty list.
     */
    fun targetFromJson(enabled: Boolean, contactsJson: String): EmergencyContact? =
        if (enabled) target(true, EmergencyContact.listFromJson(contactsJson)) else null
}
