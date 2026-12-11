package org.calmaphone.app.core.audio

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAudioManager

/**
 * T-217 (R-06): on a POCO F3 the ring and notification volumes are one control. Enforcement wrote
 * the notification level after the ring level, so the phone rang at the notification level --
 * 1/15 -- whatever the caregiver had set for the ring.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [VolumeLockManagerLinkedStreamsTest.LinkedRingAndNotification::class])
class VolumeLockManagerLinkedStreamsTest {

    /** What MIUI does: a write to either stream moves both. */
    @Implements(AudioManager::class)
    class LinkedRingAndNotification : ShadowAudioManager() {
        @Implementation
        override fun setStreamVolume(streamType: Int, index: Int, flags: Int) {
            super.setStreamVolume(streamType, index, flags)
            when (streamType) {
                AudioManager.STREAM_RING -> super.setStreamVolume(AudioManager.STREAM_NOTIFICATION, index, flags)
                AudioManager.STREAM_NOTIFICATION -> super.setStreamVolume(AudioManager.STREAM_RING, index, flags)
            }
        }
    }

    private lateinit var context: Context
    private lateinit var audioManager: AudioManager
    private lateinit var volumeLockManager: VolumeLockManager

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        context.dataStore.edit { it.clear() }
        audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        volumeLockManager = VolumeLockManager(
            context,
            ComponentName(context, LauncherDeviceAdminReceiver::class.java),
            null
        )
    }

    @After
    fun tearDown() = runBlocking {
        volumeLockManager.stopEnforcement()
        context.dataStore.edit { it.clear() }
        Unit
    }

    @Test
    fun `a quiet notification level does not pull the ringer down with it`() {
        val ring = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING) * 4 / 5
        volumeLockManager.updateConfiguredVolumes(ring = ring, notif = 1)

        volumeLockManager.enforceVolume()

        assertThat(audioManager.getStreamVolume(AudioManager.STREAM_RING)).isEqualTo(ring)
    }
}
