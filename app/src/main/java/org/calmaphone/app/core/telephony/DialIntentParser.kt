package org.calmaphone.app.core.telephony

import android.content.Intent
import android.net.Uri

/**
 * Translates system dial intents into the target phone number for the dialer.
 *
 * Exists outside `MainActivity` for unit testing: the manifest declares four dialer filters
 * —`ACTION_DIAL` with/without data, `VIEW` with `tel:`, and `CALL_BUTTON`— each arriving
 * in a distinct shape.
 *
 * `ACTION_CALL` is deliberately omitted: that call does not open the dialer; it is handled
 * directly by Telecom and routes to the active call screen via InCallService.
 *
 * T-120 (SEC-01): what [numberFrom] returns is whatever another app wrote in the URI. It is never
 * dialled or shown as is: [sanitizeExternalNumber] reduces it to a plain phone number first.
 */
object DialIntentParser {

    /**
     * Longest external number accepted, in digits. E.164 caps a number at 15 digits; the margin
     * covers an international prefix. Anything longer is not a phone number, and would push the
     * confirmation's buttons off the screen in giant type.
     */
    const val MAX_EXTERNAL_DIGITS = 20

    /**
     * @return `null` if not a dial intent; empty string if opening dialer without a number
     *   (`ACTION_DIAL` without data or physical call button); the target phone number otherwise.
     */
    fun numberFrom(intent: Intent?): String? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_CALL_BUTTON -> ""
            Intent.ACTION_DIAL, Intent.ACTION_VIEW -> {
                val data: Uri = intent.data
                    ?: return if (intent.action == Intent.ACTION_DIAL) "" else null
                if (!data.scheme.equals("tel", ignoreCase = true)) return null
                // Number arrives in scheme-specific part and may be URL-encoded (%23 for '#', %2B for '+')
                val decoded = Uri.decode(data.schemeSpecificPart).orEmpty().trim()
                // Strip RFC 3966 matrix parameters (';') and query strings ('?')
                decoded.substringBefore(';').substringBefore('?').trim()
            }
            else -> null
        }
    }

    /**
     * T-120 (SEC-01): a number another app asked us to dial, reduced to a plain phone number, or
     * `null` when it is not one and must not be offered for calling at all.
     *
     * - `,` and `;` start a post-dial sequence (pause or wait, then tones sent once the call
     *   connects). Everything from the first one on is dropped, so what gets dialled is exactly
     *   what the confirmation shows.
     * - `*` and `#` in what remains are rejected, never stripped. They make the string an MMI or
     *   USSD code -- `**21*<number>#` sets call forwarding when the default dialer places it --
     *   and stripping them would turn the code into a different number that looks legitimate.
     * - Visual separators (whitespace, `-`, `.`, `(`, `)`, `/`) are removed.
     * - What is left must be ASCII digits with at most one leading `+`, and no more than
     *   [MAX_EXTERNAL_DIGITS] of them. Letters (vanity numbers, `p`/`w` pauses) and invisible
     *   or right-to-left control characters, which could make the number read differently
     *   from what is dialled, are rejected.
     */
    fun sanitizeExternalNumber(raw: String): String? {
        val dialled = raw.takeWhile { it != ',' && it != ';' }
        if (dialled.any { it == '*' || it == '#' }) return null

        val compact = dialled.filterNot { it.isWhitespace() || it in VISUAL_SEPARATORS }
        val digits = compact.removePrefix("+")
        if (digits.isEmpty() || digits.length > MAX_EXTERNAL_DIGITS) return null
        if (!digits.all { it in '0'..'9' }) return null
        return compact
    }

    private val VISUAL_SEPARATORS = setOf('-', '.', '(', ')', '/')
}
