package org.calmaphone.app.core.policy

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tripwire for the v1 product switches. Both are deliberately off for v1 in every flavor.
 * Whoever flips a flag must edit this test and review the follow-up tasks it gates
 * (T-301, T-302 and T-193).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DistributionFlagsTest {

    @Test
    fun testPremiumIsDisabledForV1() {
        assertWithMessage(
            "PREMIUM_ENABLED is a deliberate tripwire: flipping it requires reviewing T-301, T-302 and T-193"
        ).that(Distribution.PREMIUM_ENABLED).isFalse()
    }

    @Test
    fun testTextToSpeechIsDisabledForV1() {
        assertWithMessage(
            "TTS_ENABLED is a deliberate tripwire: flipping it requires reviewing T-301, T-302 and T-193"
        ).that(Distribution.TTS_ENABLED).isFalse()
    }
}
