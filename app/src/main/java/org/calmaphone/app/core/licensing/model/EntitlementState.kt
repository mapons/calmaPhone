package org.calmaphone.app.core.licensing.model

/** Where a Premium entitlement came from. */
enum class PremiumSource {
    /** A purchase owned by the Google account signed in on this device. */
    GOOGLE_PLAY,

    /** A signed activation code entered by the caregiver (bought elsewhere: web, another phone). */
    ACTIVATION_CODE
}

/**
 * What the device is entitled to right now.
 *
 * The premium features stay visible in every state -- taking a tile away from the senior is never
 * the answer -- but [isPremiumUnlocked] decides whether they do their full job or their degraded
 * one (Calma WA opening WhatsApp itself, for instance).
 */
sealed class EntitlementState {

    /** Not resolved yet (first frames, before the stored trial state has been read). */
    data object Unknown : EntitlementState()

    /** The trial has not begun: the launcher has not reached its Home screen yet. */
    data object TrialNotStarted : EntitlementState()

    /** Inside the free trial. [remainingDays] is rounded up: the last partial day still counts. */
    data class Trial(val startedAt: Long, val endsAt: Long, val remainingDays: Int) : EntitlementState()

    /** The trial ran out and nothing else grants Premium. */
    data object Expired : EntitlementState()

    /** Premium is granted. [expiresAt] is null for a lifetime purchase or an open-ended code. */
    data class Premium(val source: PremiumSource, val expiresAt: Long?) : EntitlementState()

    /**
     * Whether the premium features work in full.
     *
     * [Unknown] and [TrialNotStarted] unlock on purpose: neither is a verdict, and locking a tile
     * for the second it takes DataStore to answer would flash a padlock at the senior on every
     * cold start.
     */
    val isPremiumUnlocked: Boolean
        get() = when (this) {
            is Premium, is Trial, Unknown, TrialNotStarted -> true
            Expired -> false
        }
}
