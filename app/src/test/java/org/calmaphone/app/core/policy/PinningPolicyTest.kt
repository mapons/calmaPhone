package org.calmaphone.app.core.policy

import org.calmaphone.app.core.policy.PinningPolicy.Conflict
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * K-01: screen pinning cannot coexist with any feature that opens another app.
 *
 * Android drops pinning the moment another app takes the foreground, and re-arming it raises the
 * system's "pin this screen?" confirmation on the senior's Home screen. Only the external-apps
 * drawer was treated as incompatible, which missed the two features whose whole purpose is to
 * leave -- Calma WA opens WhatsApp for chats, calls and voice notes, Calma Mapa opens Google Maps
 * -- so pinning was offered, lost on the first tap, and re-armed only if a caregiver happened to
 * open the admin console.
 */
class PinningPolicyTest {

    @Test
    fun pinningIsAvailableOnlyWhenNothingCanLeaveTheLauncher() {
        assertThat(
            PinningPolicy.conflicts(
                externalAppsEnabled = false,
                calmaWaEnabled = false,
                calmaMapEnabled = false,
                userIdentityEnabled = false
            )
        ).isEmpty()
    }

    @Test
    fun calmaWaBlocksPinning() {
        val conflicts = PinningPolicy.conflicts(
            externalAppsEnabled = false,
            calmaWaEnabled = true,
            calmaMapEnabled = false,
            userIdentityEnabled = false
        )
        assertThat(conflicts).containsExactly(Conflict.CALMA_WA)
    }

    @Test
    fun calmaMapBlocksPinning() {
        val conflicts = PinningPolicy.conflicts(
            externalAppsEnabled = false,
            calmaWaEnabled = false,
            calmaMapEnabled = true,
            userIdentityEnabled = false
        )
        assertThat(conflicts).containsExactly(Conflict.CALMA_MAP)
    }

    @Test
    fun userIdentityBlocksPinningBecauseOfItsMapButton() {
        val conflicts = PinningPolicy.conflicts(
            externalAppsEnabled = false,
            calmaWaEnabled = false,
            calmaMapEnabled = false,
            userIdentityEnabled = true
        )
        assertThat(conflicts).containsExactly(Conflict.USER_IDENTITY)
    }

    @Test
    fun everyBlockingFeatureIsReportedSoTheCaregiverKnowsWhatToTurnOff() {
        val conflicts = PinningPolicy.conflicts(
            externalAppsEnabled = true,
            calmaWaEnabled = true,
            calmaMapEnabled = true,
            userIdentityEnabled = true
        )
        assertThat(conflicts).containsExactly(
            Conflict.EXTERNAL_APPS,
            Conflict.CALMA_WA,
            Conflict.CALMA_MAP,
            Conflict.USER_IDENTITY
        )
    }
}
