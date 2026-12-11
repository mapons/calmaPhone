package org.calmaphone.app.core.policy

/**
 * Pure anti-smishing heuristic for incoming SMS messages (used in `deviceOwner` builds).
 *
 * Flags messages from senders not in the senior's contacts that contain web URLs or common
 * link shorteners — the dominant vector for parcel/bank impersonation SMS scams.
 */
object SmsSecurityFilter {

    private val EXPLICIT_SCHEME_OR_WWW = Regex(
        pattern = """(?i)\b(?:https?://|www\.)\S+"""
    )

    private val SHORTENER_OR_LINK_DOMAIN = Regex(
        pattern = """(?i)\b(?:bit\.ly|tinyurl\.com|t\.co|cutt\.ly|rb\.gy|is\.gd|shorturl\.at|ow\.ly|goo\.gl|rebrand\.ly|tiny\.cc)/\S*"""
    )

    private val DOMAIN_WITH_PATH = Regex(
        pattern = """(?i)\b[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.(?:com|es|net|org|info|xyz|top|click|site|online|link|cc|tk|ml|ga|app|io|eu|co)/\S+"""
    )

    fun containsSuspiciousLink(body: String): Boolean {
        if (body.isBlank()) return false
        return EXPLICIT_SCHEME_OR_WWW.containsMatchIn(body) ||
            SHORTENER_OR_LINK_DOMAIN.containsMatchIn(body) ||
            DOMAIN_WITH_PATH.containsMatchIn(body)
    }

    /**
     * Whether an incoming SMS full-screen alert popup should be suppressed.
     * Known contacts are never suppressed; unknown senders carrying links are suppressed when enabled.
     */
    fun shouldSuppressAlert(
        enabled: Boolean,
        isKnownContact: Boolean,
        body: String
    ): Boolean = enabled && !isKnownContact && containsSuspiciousLink(body)

    /**
     * Whether a stored SMS message should display an anti-smishing caution banner in [SmsScreen].
     */
    fun isSuspiciousMessage(
        isKnownContact: Boolean,
        body: String
    ): Boolean = !isKnownContact && containsSuspiciousLink(body)
}
