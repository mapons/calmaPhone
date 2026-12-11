package org.calmaphone.app.core.policy.features

import org.calmaphone.app.core.policy.features.model.FeatureState
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * X-05: the Home grid used to read `isEnabled` alone, so a feature whose permission had been
 * revoked -- by the user, or by Android 11's own auto-reset after 90 days -- rendered as a healthy
 * tile. The senior taps it and nothing happens; nobody is told.
 *
 * `isFullyActive` was already computed and simply never consulted. These pin the distinction the
 * grid now depends on.
 */
class FeatureRepairStateTest {

    private fun state(
        enabled: Boolean,
        gated: Boolean = false,
        blocked: Boolean = false
    ) = FeatureState(
        featureId = "feature_custom_camera",
        isEnabled = enabled,
        isGated = gated,
        missingPermissions = if (gated) listOf("perm_camera") else emptyList(),
        blockedByConstraint = blocked
    )

    @Test
    fun anEnabledFeatureMissingAPermissionIsNotFullyActive() {
        val gated = state(enabled = true, gated = true)

        assertThat(gated.isEnabled).isTrue()
        assertThat(gated.isFullyActive).isFalse()
    }

    @Test
    fun anEnabledFeatureBlockedByAConstraintIsNotFullyActive() {
        assertThat(state(enabled = true, blocked = true).isFullyActive).isFalse()
    }

    @Test
    fun aHealthyEnabledFeatureIsFullyActive() {
        assertThat(state(enabled = true).isFullyActive).isTrue()
    }

    /** A feature the caregiver switched OFF is not broken; it must not be flagged for repair. */
    @Test
    fun aDisabledFeatureIsNeverFlaggedForRepair() {
        val disabled = state(enabled = false, gated = true)

        val needsRepair = disabled.isEnabled && !disabled.isFullyActive
        assertThat(needsRepair).isFalse()
    }

    @Test
    fun theRepairSetIsExactlyEnabledButNotFullyActive() {
        val states = listOf(
            state(enabled = true),                        // healthy
            state(enabled = true, gated = true),          // needs repair
            state(enabled = false, gated = true),         // off, not broken
            state(enabled = true, blocked = true)         // needs repair
        )

        val needingRepair = states.filter { it.isEnabled && !it.isFullyActive }

        assertThat(needingRepair).hasSize(2)
    }
}
