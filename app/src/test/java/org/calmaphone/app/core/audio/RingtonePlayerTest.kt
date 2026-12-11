package org.calmaphone.app.core.audio

import android.content.Context
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RingtonePlayerTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    /**
     * B-02 (2baeff50): `startCallRinging` used to read the ringer mode BEFORE asking
     * [VolumeLockManager] whether the temporary silence was still active. Asking IS what restores
     * `RINGER_MODE_NORMAL` once the deadline has passed (see [VolumeLockManager.isTemporarySilenceActive]
     * -> `cancelTemporarySilence` -> `enforceVolume`) -- so when the deadline passed while the
     * phone dozed, reading the ringer mode first saw the stale `VIBRATE` value and the whole call
     * only vibrated. The order is now reversed: ask first, then read.
     *
     * This uses a REAL [VolumeLockManager] (not a fake) so the exact side effect the commit
     * message describes -- asking restores the ringer -- is the thing under test, not an assumed
     * contract.
     */
    @Test
    fun b02_callAfterExpiredSilence_ringsAudibly_insteadOfOnlyVibrating() {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        // What silenceTemporarily() left the ringer at while the phone dozed through the deadline.
        audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE

        val adminComponent = LauncherDeviceAdminReceiver.getComponentName(context)
        val volumeLockManager = VolumeLockManager(context, adminComponent, pinSecurityManager = null)
        setPastDeadline(volumeLockManager)

        ShadowLog.clear()
        val player = RingtonePlayer(context, pinSecurityManager = null, volumeLockManager = volumeLockManager)
        player.startCallRinging()

        // The early-return path logs exactly this line when it (wrongly) decides not to ring.
        val silencedLog = ShadowLog.getLogsForTag("RingtonePlayer").any {
            it.msg?.contains("without audible ring") == true
        }
        assertThat(silencedLog).isFalse()

        // And the reason why: asking about the silence corrected the stale VIBRATE mode before it
        // was read, so the call was judged against the real, current ringer mode.
        assertThat(audioManager.ringerMode).isEqualTo(AudioManager.RINGER_MODE_NORMAL)
    }

    /** Same order fix in `playNotificationTone` (SMS / alerts), per the commit message. */
    @Test
    fun b02_notificationAfterExpiredSilence_playsAudibly_insteadOfOnlyVibrating() {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE

        val adminComponent = LauncherDeviceAdminReceiver.getComponentName(context)
        val volumeLockManager = VolumeLockManager(context, adminComponent, pinSecurityManager = null)
        setPastDeadline(volumeLockManager)

        val player = RingtonePlayer(context, pinSecurityManager = null, volumeLockManager = volumeLockManager)
        player.playNotificationTone()

        assertThat(audioManager.ringerMode).isEqualTo(AudioManager.RINGER_MODE_NORMAL)
    }

    /** Reflection: there is no production seam to inject an already-expired deadline. */
    private fun setPastDeadline(manager: VolumeLockManager) {
        val field = VolumeLockManager::class.java.getDeclaredField("temporarySilenceDeadline")
        field.isAccessible = true
        field.set(manager, System.currentTimeMillis() - 1_000L)
    }
}
