package org.calmaphone.app.core.telephony

/**
 * Incoming call filtering policy:
 * - [ALL]: All incoming calls ring and are received normally.
 * - [CONTACTS_ONLY]: Only incoming calls from numbers present in the phone contacts list are allowed.
 *   Unknown/commercial/spam numbers are rejected or screened.
 * - [FAVORITES_ONLY]: Only incoming calls from starred (favorite ⭐) contacts are allowed.
 */
enum class CallFilterMode {
    ALL,
    CONTACTS_ONLY,
    FAVORITES_ONLY
}
