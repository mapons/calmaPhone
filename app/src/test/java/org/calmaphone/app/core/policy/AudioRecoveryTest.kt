package org.calmaphone.app.core.policy

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Unit tests for [AudioRecovery].
 */
class AudioRecoveryTest {

    private fun evaluate(
        normalRinger: Boolean = true,
        noDndFilter: Boolean = true,
        dndGranted: Boolean = true,
        temporarySilence: Boolean = false,
        lastEnforceFailed: Boolean = false
    ) = AudioRecovery.evaluate(normalRinger, noDndFilter, dndGranted, temporarySilence, lastEnforceFailed)

    @Test
    fun `ringer normal and no filters is normal state`() {
        assertThat(evaluate()).isEqualTo(SoundState.NORMAL)
    }

    @Test
    fun `temporary silence overrides other states`() {
        assertThat(
            evaluate(normalRinger = false, dndGranted = false, temporarySilence = true)
        ).isEqualTo(SoundState.TEMPORARY_SILENCE)
    }

    @Test
    fun `silent with permission and no failures is recoverable`() {
        assertThat(evaluate(normalRinger = false)).isEqualTo(SoundState.RECOVERABLE_SILENCE)
    }

    @Test
    fun `dnd active without permission is unrecoverable silence`() {
        assertThat(
            evaluate(noDndFilter = false, dndGranted = false)
        ).isEqualTo(SoundState.UNRECOVERABLE_SILENCE)
    }

    @Test
    fun `if last enforce failed it is unrecoverable silence`() {
        assertThat(
            evaluate(normalRinger = false, lastEnforceFailed = true)
        ).isEqualTo(SoundState.UNRECOVERABLE_SILENCE)
    }

    @Test
    fun `dnd active with permission but recovery failed evaluates to unrecoverable silence`() {
        // T-142: On Android 15+, DND access is granted but user-enabled DND rule cannot be cleared.
        assertThat(
            evaluate(normalRinger = true, noDndFilter = false, dndGranted = true, lastEnforceFailed = true)
        ).isEqualTo(SoundState.UNRECOVERABLE_SILENCE)
    }

    @Test
    fun `previous failure does not alert if phone currently rings`() {
        assertThat(evaluate(lastEnforceFailed = true)).isEqualTo(SoundState.NORMAL)
    }

    @Test
    fun `unrecoverable silence always alerts caregiver`() {
        assertThat(
            AudioRecovery.warningForCaregiver(SoundState.UNRECOVERABLE_SILENCE, dndGranted = true, isDeviceOwner = false)
        ).isEqualTo(SilenceWarning.MUTED_NO_RECOVERY)
    }

    @Test
    fun `missing permission in device owner warns preventively`() {
        assertThat(
            AudioRecovery.warningForCaregiver(SoundState.NORMAL, dndGranted = false, isDeviceOwner = true)
        ).isEqualTo(SilenceWarning.MUTE_RISK)
    }

    @Test
    fun `missing permission in standard mode does not duplicate setup requirements warning`() {
        assertThat(
            AudioRecovery.warningForCaregiver(SoundState.NORMAL, dndGranted = false, isDeviceOwner = false)
        ).isNull()
    }

    @Test
    fun `when all in order there is no warning`() {
        assertThat(
            AudioRecovery.warningForCaregiver(SoundState.NORMAL, dndGranted = true, isDeviceOwner = true)
        ).isNull()
        assertThat(
            AudioRecovery.warningForCaregiver(SoundState.RECOVERABLE_SILENCE, dndGranted = true, isDeviceOwner = true)
        ).isNull()
    }
}
