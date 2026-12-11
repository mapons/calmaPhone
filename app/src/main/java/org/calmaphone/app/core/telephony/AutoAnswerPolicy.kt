package org.calmaphone.app.core.telephony

/**
 * Pure policy deciding whether an incoming call qualifies for selective hands-free auto-answer.
 *
 * Selective auto-answer is strictly opt-in (off by default) and applies only to the explicit
 * trusted phone numbers selected by the caregiver. Calls ring for [AUTO_ANSWER_DELAY_SECONDS]
 * seconds with a clear on-screen notice before answering on speakerphone, giving the senior
 * time to decline if they prefer privacy.
 */
object AutoAnswerPolicy {

    const val AUTO_ANSWER_DELAY_SECONDS = 4

    fun shouldAutoAnswer(
        enabled: Boolean,
        trustedNumbers: Set<String>,
        incomingNumber: String
    ): Boolean {
        if (!enabled) return false
        val incomingKey = PhoneNumberMatcher.indexKey(incomingNumber) ?: return false
        if (trustedNumbers.isEmpty()) return false
        return trustedNumbers.any { trusted ->
            val trustedKey = PhoneNumberMatcher.indexKey(trusted)
            trustedKey != null && trustedKey == incomingKey
        }
    }
}
