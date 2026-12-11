package org.calmaphone.app.core.policy

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Regression tests for C-10. The in-call screen used to be gated on a feature flag that required
 * SYSTEM_ALERT_WINDOW and, on several manufacturers, the OEM autostart acknowledgement. Because the
 * app declares IN_CALL_SERVICE_UI (suppressing the manufacturer's incoming-call screen) and never
 * gives the dialer role back, a missing overlay permission turned a ringing call into an
 * unanswerable one: no green button anywhere, and Back hung up.
 */
class CallScreenPolicyTest {

    @Test
    fun `renders whenever we hold the dialer role and there is a call`() {
        assertThat(CallScreenPolicy.shouldRenderCallScreen(hasActiveCall = true, isDefaultDialer = true)).isTrue()
    }

    @Test
    fun `does not render when there is no call`() {
        assertThat(CallScreenPolicy.shouldRenderCallScreen(hasActiveCall = false, isDefaultDialer = true)).isFalse()
    }

    @Test
    fun `does not render when another app owns the dialer role and shows its own UI`() {
        assertThat(CallScreenPolicy.shouldRenderCallScreen(hasActiveCall = true, isDefaultDialer = false)).isFalse()
    }

    @Test
    fun `the decision depends on nothing but the call and the role`() {
        // The point of the whole type: no permission, feature flag or vendor quirk may be added as
        // a third input. Holding the role IS the obligation to draw a screen.
        assertThat(CallScreenPolicy::class.java.declaredMethods.first { it.name == "shouldRenderCallScreen" }.parameterCount)
            .isEqualTo(2)
    }
}
