package org.calmaphone.app.core.policy

/**
 * Decides whether the in-call screen must be drawn.
 *
 * Exists because this was once gated on a permission-derived feature flag (C-10). The launcher
 * declares `android.telecom.IN_CALL_SERVICE_UI`, which SUPPRESSES the manufacturer's own
 * incoming-call screen, and nothing relinquishes that while the app holds the dialer role. So when
 * the flag went false -- overlay permission not granted, MIUI autostart not acknowledged, or the
 * caregiver simply toggling the feature off -- the phone rang loudly over the Home grid with no
 * answer button anywhere, and the only reachable control, hardware Back, hung up.
 *
 * The rule is therefore an obligation, not a preference: if Telecom handed us a call and we hold
 * the role, we own the UI and MUST draw it.
 */
object CallScreenPolicy {

    /**
     * @param hasActiveCall a call exists in the global call state.
     * @param isDefaultDialer we currently hold the dialer role, so the platform UI is suppressed.
     */
    fun shouldRenderCallScreen(hasActiveCall: Boolean, isDefaultDialer: Boolean): Boolean =
        hasActiveCall && isDefaultDialer
}
