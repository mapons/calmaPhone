package org.calmaphone.app.core.policy

import org.calmaphone.app.core.policy.NotificationFilterPolicy.Verdict
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * N-09: the caregiver's notification allow list.
 *
 * A phone set up for someone with cognitive impairment collects the same notification noise as
 * anyone else's. For this user each item is something on the screen they cannot interpret and
 * cannot dismiss with confidence, and each one buries the two that matter -- a call, and a message
 * from family.
 *
 * The rules that matter most here are the ones about what the filter must NEVER remove: a
 * notification filter that silences a call, an alarm or the launcher's own warnings would be a
 * worse failure than the noise it exists to remove.
 */
class NotificationFilterPolicyTest {

    private val allowed = setOf("com.whatsapp")

    private fun verdict(
        pkg: String,
        enabled: Boolean = true,
        category: String? = null,
        ongoing: Boolean = false
    ) = NotificationFilterPolicy.verdictFor(pkg, enabled, allowed, category, ongoing)

    @Test
    fun `with the filter off nothing is touched`() {
        assertThat(verdict("com.example.shopping", enabled = false)).isEqualTo(Verdict.ALLOW)
    }

    @Test
    fun `an app on the list gets through`() {
        assertThat(verdict("com.whatsapp")).isEqualTo(Verdict.ALLOW)
    }

    @Test
    fun `an app not on the list is removed`() {
        assertThat(verdict("com.example.shopping")).isEqualTo(Verdict.REMOVE)
    }

    // --- What must never be filtered ----------------------------------------------------------

    @Test
    fun `the launcher's own notifications always get through`() {
        assertThat(verdict("org.calmaphone.app")).isEqualTo(Verdict.ALLOW)
    }

    @Test
    fun `the telephony stack always gets through`() {
        listOf(
            "com.android.server.telecom",
            "com.android.dialer",
            "com.google.android.dialer",
            "com.android.incallui"
        ).forEach { pkg ->
            assertThat(verdict(pkg)).isEqualTo(Verdict.ALLOW)
        }
    }

    @Test
    fun `the platform and the clock always get through`() {
        // An alarm on this phone is usually medication.
        assertThat(verdict("com.android.deskclock")).isEqualTo(Verdict.ALLOW)
        assertThat(verdict("android")).isEqualTo(Verdict.ALLOW)
        assertThat(verdict("com.android.systemui")).isEqualTo(Verdict.ALLOW)
    }

    /** Even from an app nobody allowed: a call is a call. */
    @Test
    fun `a call or alarm category gets through from any app`() {
        assertThat(verdict("com.example.videochat", category = "call")).isEqualTo(Verdict.ALLOW)
        assertThat(verdict("com.example.pillreminder", category = "alarm")).isEqualTo(Verdict.ALLOW)
        assertThat(verdict("com.example.anything", category = "emergency")).isEqualTo(Verdict.ALLOW)
    }

    @Test
    fun `a prefix match does not catch an unrelated package`() {
        // "org.calmaphone.app" must not whitelist "org.calmaphone.appfake".
        assertThat(verdict("org.calmaphone.appfake")).isEqualTo(Verdict.REMOVE)
        assertThat(NotificationFilterPolicy.isAlwaysAllowed("org.calmaphone.app.debug")).isTrue()
    }

    // --- The limitation, stated honestly ------------------------------------------------------

    /**
     * A NotificationListenerService cannot cancel an ongoing or foreground-service notification:
     * the platform refuses. Reporting only ALLOW and REMOVE would mean claiming to have removed
     * things that are still on screen, and the caregiver would be left wondering why the music
     * player is still there.
     */
    @Test
    fun `an ongoing notification is reported as uncancellable rather than removed`() {
        assertThat(verdict("com.example.musicplayer", ongoing = true))
            .isEqualTo(Verdict.KEEP_UNCANCELLABLE)
    }

    @Test
    fun `an ongoing notification from an allowed app is simply allowed`() {
        assertThat(verdict("com.whatsapp", ongoing = true)).isEqualTo(Verdict.ALLOW)
    }

    // --- SMS popups replaced by the Calma SMS app ---------------------------------------------

    private val replacedSms = NotificationFilterPolicy.smsAppsReplacedByCalma(
        smsFeatureSupported = true,
        defaultSmsPackage = "com.vendor.sms"
    )

    /** The Calma SMS app announces every message itself; the stock popup is a duplicate. */
    @Test
    fun `the stock SMS popup is removed even with the filter off`() {
        listOf("com.google.android.apps.messaging", "com.android.mms", "com.vendor.sms").forEach { pkg ->
            val result = NotificationFilterPolicy.verdictFor(
                pkg, filterEnabled = false, allowedPackages = emptySet(), category = "msg",
                replacedPackages = replacedSms
            )
            assertThat(result).isEqualTo(Verdict.REMOVE)
        }
    }

    @Test
    fun `the stock SMS popup is removed even if the caregiver allowed the app`() {
        val result = NotificationFilterPolicy.verdictFor(
            "com.google.android.apps.messaging", filterEnabled = true,
            allowedPackages = setOf("com.google.android.apps.messaging"),
            replacedPackages = replacedSms
        )
        assertThat(result).isEqualTo(Verdict.REMOVE)
    }

    /** Without a Calma SMS app (Play build) the stock app is the only way a message is announced. */
    @Test
    fun `without the Calma SMS app the stock SMS app always gets through`() {
        val none = NotificationFilterPolicy.smsAppsReplacedByCalma(
            smsFeatureSupported = false,
            defaultSmsPackage = "com.google.android.apps.messaging"
        )
        assertThat(none).isEmpty()
        assertThat(
            NotificationFilterPolicy.verdictFor(
                "com.google.android.apps.messaging", filterEnabled = true,
                allowedPackages = emptySet(), replacedPackages = none
            )
        ).isEqualTo(Verdict.ALLOW)
    }

    @Test
    fun `the launcher is never treated as a replaced SMS app`() {
        val replaced = NotificationFilterPolicy.smsAppsReplacedByCalma(
            smsFeatureSupported = true,
            defaultSmsPackage = "org.calmaphone.app"
        )
        assertThat(replaced).doesNotContain("org.calmaphone.app")
        assertThat(replaced).containsAtLeastElementsIn(NotificationFilterPolicy.KNOWN_SMS_APP_PACKAGES)
    }

    @Test
    fun `a replaced SMS app's ongoing notification is reported as uncancellable`() {
        val result = NotificationFilterPolicy.verdictFor(
            "com.android.mms", filterEnabled = false, allowedPackages = emptySet(),
            isOngoing = true, replacedPackages = replacedSms
        )
        assertThat(result).isEqualTo(Verdict.KEEP_UNCANCELLABLE)
    }

    // --- Defaults -----------------------------------------------------------------------------

    /**
     * Switching the filter on must not silence the message the phone exists to deliver, so the
     * starting list is not empty.
     */
    @Test
    fun `the default allow list carries the messaging apps`() {
        val defaults = NotificationFilterPolicy.defaultAllowList(setOf("com.whatsapp", "com.whatsapp.w4b"))

        assertThat(defaults).containsExactly("com.whatsapp", "com.whatsapp.w4b")
    }

    @Test
    fun `an always-allowed package needs no switch of its own`() {
        NotificationFilterPolicy.ALWAYS_ALLOWED_PREFIXES.forEach { pkg ->
            assertThat(NotificationFilterPolicy.isAlwaysAllowed(pkg)).isTrue()
        }
    }

    // --- T-305: Calma WA reads WhatsApp's notifications, so the filter must not remove them -----

    private fun whatsApp(pkg: String, filterEnabled: Boolean = true, calmaWaEnabled: Boolean) =
        NotificationFilterPolicy.verdictFor(
            packageName = pkg,
            filterEnabled = filterEnabled,
            allowedPackages = emptySet(),
            calmaWaEnabled = calmaWaEnabled
        )

    @Test
    fun `T-305 WhatsApp and WhatsApp Business get through with an empty list while Calma WA is on`() {
        assertThat(whatsApp("com.whatsapp", calmaWaEnabled = true)).isEqualTo(Verdict.ALLOW)
        assertThat(whatsApp("com.whatsapp.w4b", calmaWaEnabled = true)).isEqualTo(Verdict.ALLOW)
    }

    @Test
    fun `T-305 WhatsApp is filtered like any other app while Calma WA is off`() {
        assertThat(whatsApp("com.whatsapp", calmaWaEnabled = false)).isEqualTo(Verdict.REMOVE)
        assertThat(whatsApp("com.whatsapp.w4b", calmaWaEnabled = false)).isEqualTo(Verdict.REMOVE)
    }

    @Test
    fun `T-305 with the filter off WhatsApp is untouched whatever Calma WA says`() {
        assertThat(whatsApp("com.whatsapp", filterEnabled = false, calmaWaEnabled = true)).isEqualTo(Verdict.ALLOW)
        assertThat(whatsApp("com.whatsapp", filterEnabled = false, calmaWaEnabled = false)).isEqualTo(Verdict.ALLOW)
    }

    @Test
    fun `T-305 the WhatsApp exemption does not cover other apps`() {
        assertThat(whatsApp("com.example.shopping", calmaWaEnabled = true)).isEqualTo(Verdict.REMOVE)
    }

    @Test
    fun `T-305 WhatsApp counts as always allowed for the admin list only while Calma WA is on`() {
        assertThat(NotificationFilterPolicy.isAlwaysAllowed("com.whatsapp", calmaWaEnabled = true)).isTrue()
        assertThat(NotificationFilterPolicy.isAlwaysAllowed("com.whatsapp.w4b", calmaWaEnabled = true)).isTrue()
        assertThat(NotificationFilterPolicy.isAlwaysAllowed("com.whatsapp", calmaWaEnabled = false)).isFalse()
        assertThat(NotificationFilterPolicy.isAlwaysAllowed("com.whatsapp")).isFalse()
    }

    @Test
    fun `A-07 an SMS app Calma does not replace is never filtered`() {
        assertThat(
            NotificationFilterPolicy.verdictFor("com.samsung.android.messaging", filterEnabled = true, allowedPackages = emptySet())
        ).isEqualTo(Verdict.ALLOW)
        assertThat(
            NotificationFilterPolicy.verdictFor(
                "com.vendor.sms", filterEnabled = true, allowedPackages = emptySet(), defaultSmsPackage = "com.vendor.sms"
            )
        ).isEqualTo(Verdict.ALLOW)
    }
}
