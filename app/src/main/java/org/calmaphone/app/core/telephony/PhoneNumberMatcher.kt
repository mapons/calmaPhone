package org.calmaphone.app.core.telephony

/**
 * Reduces a phone number to the key used for contact lookup.
 *
 * Extracted so it can be tested directly (C-31). It used to live inline in ContactsRepository, and
 * the only test that exercised contact matching replaced the repository with a fake whose lookup
 * was an exact map hit -- so the matching that actually decides whether the phone rings under
 * CONTACTS_ONLY / FAVORITES_ONLY had no coverage at all.
 */
object PhoneNumberMatcher {

    /** Digits below this count are a short code or noise, not a phone number. */
    const val MIN_INDEXABLE_DIGITS = 7

    /** How many trailing digits identify a number for lookup. */
    private const val SIGNIFICANT_DIGITS = 9

    /**
     * The last significant digits of [number], ignoring spaces, dashes and the country code.
     *
     * Trailing digits are deliberate: a contact stored as "+34 612 345 678" and an incoming
     * "612345678" must land on the same key. It cannot identify a number on its own -- an
     * international number ending in the same digits collides -- so a hit is a CANDIDATE, and
     * ContactsRepository confirms it with PhoneNumberUtils.compare before returning it.
     */
    fun normalize(number: String): String =
        number.filter { it.isDigit() }.takeLast(SIGNIFICANT_DIGITS)

    /** The lookup key for [number], or null when it must not be indexed at all. */
    fun indexKey(number: String): String? =
        normalize(number).takeIf { it.length >= MIN_INDEXABLE_DIGITS }
}
