package org.calmaphone.app.core.policy

/**
 * Which notifications the senior is allowed to be interrupted by (N-09).
 *
 * A phone set up for someone with cognitive impairment collects the same notification noise as
 * anyone else's: store offers, game reminders, system nags, an update that wants attention. For
 * this user every one of those is a thing on the screen they cannot interpret and cannot dismiss
 * with confidence, and each one buries the two that matter -- a call and a message from family.
 *
 * The filter is an ALLOW list, not a block list. A block list has to be maintained forever against
 * apps nobody chose to install; an allow list is a short statement of what this phone is for.
 *
 * Pure policy, no Android types, so the rules can be tested for what they are.
 */
object NotificationFilterPolicy {

    /**
     * Packages that are never filtered, whatever the allow list says.
     *
     * Silencing any of these would be a worse failure than the noise the filter exists to remove:
     * a missed call, an unheard alarm, or the launcher unable to tell the senior that something is
     * wrong with the phone itself.
     */
    val ALWAYS_ALLOWED_PREFIXES: List<String> = listOf(
        // The launcher itself: its own alerts are the ones written for this user.
        "org.calmaphone.app",
        // Telephony and messaging stacks across the vendors we see. The SMS apps are only
        // "always allowed" where Calma has no SMS app of its own; where it does, they are
        // replaced instead (see smsAppsReplacedByCalma), which verdictFor checks first.
        "com.android.server.telecom",
        "com.android.phone",
        "com.android.dialer",
        "com.android.incallui",
        "com.google.android.dialer",
        "com.android.mms",
        "com.google.android.apps.messaging",
        // Alarms and the clock: an alarm is usually medication.
        "com.android.deskclock",
        "com.google.android.deskclock",
        // The platform itself, which is how a device reports being out of space or overheating.
        "android",
        "com.android.systemui"
    )

    /**
     * Stock SMS apps across the vendors we see. The phone's current default SMS app is added at
     * run time (see [smsAppsReplacedByCalma]), so an unlisted vendor app is still caught.
     */
    val KNOWN_SMS_APP_PACKAGES: Set<String> = setOf(
        "com.google.android.apps.messaging",
        "com.android.mms",
        "com.android.messaging",
        "com.samsung.android.messaging",
        "com.oneplus.mms",
        "com.motorola.messaging"
    )

    /**
     * The SMS apps whose notifications Calma removes unconditionally.
     *
     * Where the Calma SMS app exists it is the one place a message is announced: its own tone, the
     * Home card and the lock-screen card. The stock SMS app still has to receive and store every
     * message (Calma is not the default SMS handler), but its heads-up popup is a second, smaller,
     * unfamiliar announcement of the same message that the senior cannot read comfortably and
     * tends to tap into an app they cannot leave. It is removed whatever the caregiver's filter
     * switch says.
     *
     * @param smsFeatureSupported this build ships the Calma SMS app.
     * @param defaultSmsPackage the phone's default SMS app, if the platform reports one.
     */
    fun smsAppsReplacedByCalma(smsFeatureSupported: Boolean, defaultSmsPackage: String?): Set<String> {
        if (!smsFeatureSupported) return emptySet()
        return if (defaultSmsPackage.isNullOrBlank() || isOwnPackage(defaultSmsPackage)) {
            KNOWN_SMS_APP_PACKAGES
        } else {
            KNOWN_SMS_APP_PACKAGES + defaultSmsPackage
        }
    }

    /** Notification categories that are never filtered, whichever app posted them. */
    val ALWAYS_ALLOWED_CATEGORIES: Set<String> = setOf(
        "call", "alarm", "emergency", "reminder", "progress"
    )

    /**
     * The verdict for one notification.
     *
     * [KEEP_UNCANCELLABLE] is the honest third answer. A `NotificationListenerService` cannot
     * cancel an ongoing notification or one belonging to a foreground service -- the platform
     * refuses -- so a filter that reports only "allow" and "remove" would be claiming to have
     * removed things that are still on screen. The caregiver-facing screen says so rather than
     * letting them wonder why the music player is still there.
     */
    enum class Verdict { ALLOW, REMOVE, KEEP_UNCANCELLABLE }

    /**
     * What to do with a notification from [packageName].
     *
     * @param filterEnabled the caregiver switched the filter on. Off means nothing is touched.
     * @param allowedPackages the caregiver's allow list.
     * @param category the notification's own category, if it declared one.
     * @param isOngoing the notification is ongoing or belongs to a foreground service.
     * @param replacedPackages apps whose notifications Calma replaces with its own announcement
     *   (see [smsAppsReplacedByCalma]); removed even with the filter off.
     * @param defaultSmsPackage the phone's default SMS app; allowed unless it is replaced.
     * @param calmaWaEnabled the Calma WA setting is on. WhatsApp is then never filtered, whatever
     *   the allow list says: Calma WA reads WhatsApp's notifications for its unread counts and
     *   call detection, so removing them would silently break it. This is the setting, not the
     *   premium state: when Calma WA degrades to a plain shortcut, WhatsApp notifications matter
     *   even more.
     */
    fun verdictFor(
        packageName: String,
        filterEnabled: Boolean,
        allowedPackages: Set<String>,
        category: String? = null,
        isOngoing: Boolean = false,
        replacedPackages: Set<String> = emptySet(),
        defaultSmsPackage: String? = null,
        calmaWaEnabled: Boolean = false
    ): Verdict {
        if (packageName in replacedPackages) {
            return if (isOngoing) Verdict.KEEP_UNCANCELLABLE else Verdict.REMOVE
        }
        if (!filterEnabled) return Verdict.ALLOW
        if (calmaWaEnabled && packageName in WHATSAPP_PACKAGES) return Verdict.ALLOW
        if (isAlwaysAllowed(packageName)) return Verdict.ALLOW
        // A-07: an SMS app Calma does not replace is how this phone shows text messages -- in the
        // Play build, which has no SMS app of its own, always. Only two stock apps were listed as
        // always allowed, so on a Samsung (Samsung Messages) every SMS notification was removed.
        if (packageName in KNOWN_SMS_APP_PACKAGES || packageName == defaultSmsPackage) return Verdict.ALLOW
        if (category != null && category in ALWAYS_ALLOWED_CATEGORIES) return Verdict.ALLOW
        if (packageName in allowedPackages) return Verdict.ALLOW
        return if (isOngoing) Verdict.KEEP_UNCANCELLABLE else Verdict.REMOVE
    }

    private fun isOwnPackage(packageName: String): Boolean =
        packageName == "org.calmaphone.app" || packageName.startsWith("org.calmaphone.app.")

    /**
     * True when this package may never be filtered, so a caregiver switch for it is meaningless.
     *
     * @param calmaWaEnabled WhatsApp counts as always allowed while Calma WA is on.
     */
    fun isAlwaysAllowed(packageName: String, calmaWaEnabled: Boolean = false): Boolean =
        (calmaWaEnabled && packageName in WHATSAPP_PACKAGES) ||
            ALWAYS_ALLOWED_PREFIXES.any { packageName == it || packageName.startsWith("$it.") }

    /**
     * The allow list to start a caregiver off with, given what the phone can do.
     *
     * Whatever the senior can already open is what they can already be interrupted by, so the
     * default is "the apps this launcher offers" rather than an empty list -- an empty one would
     * silence WhatsApp on the first switch-on, which is precisely the message that must get
     * through.
     */
    fun defaultAllowList(whatsAppPackages: Set<String> = WHATSAPP_PACKAGES): Set<String> = whatsAppPackages

    /** WhatsApp and WhatsApp Business: what Calma WA opens and counts. */
    val WHATSAPP_PACKAGES: Set<String> = setOf("com.whatsapp", "com.whatsapp.w4b")
}
