package org.calmaphone.app.core.audio

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver
import org.calmaphone.app.core.policy.SoundState
import org.calmaphone.app.core.settings.SettingsStore
import androidx.datastore.preferences.core.edit
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VolumeLockManagerTest {

    private lateinit var context: Context
    private lateinit var adminComponent: ComponentName
    private lateinit var audioManager: AudioManager
    private lateinit var volumeLockManager: VolumeLockManager

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        context.dataStore.edit { it.clear() }
        adminComponent = ComponentName(context, LauncherDeviceAdminReceiver::class.java)
        audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        // C-30: pinSecurityManager = null on purpose. Passing a real one starts three DataStore
        // collectors, so every assertion about a target volume then depends on an emission landing
        // on the main looper first -- flaky, and irrelevant to what these tests are about. Targets
        // are driven through the public updateConfiguredVolumes instead.
        volumeLockManager = VolumeLockManager(context, adminComponent, null)
    }

    @After
    fun tearDown() = runTest {
        volumeLockManager.stopEnforcement()
        volumeLockManager.cancelTemporarySilence()
        context.dataStore.edit { it.clear() }
    }

    @Test
    fun `after enforcement the phone can always ring`() {
        // The guarantee this whole class exists for: a senior must never be left with a phone that
        // cannot make a sound. This failed before the fix -- a configured ring volume of 0 was
        // applied verbatim, so enforcement itself muted STREAM_RING while leaving ringerMode at
        // NORMAL: the phone reported itself as ringing and made no sound.
        volumeLockManager.updateConfiguredVolumes(ring = 0)

        volumeLockManager.enforceVolume()

        assertThat(audioManager.ringerMode).isEqualTo(AudioManager.RINGER_MODE_NORMAL)
        assertThat(audioManager.getStreamVolume(AudioManager.STREAM_RING)).isAtLeast(1)
    }

    @Test
    fun `a configured ring volume is applied`() {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING)
        val target = (max / 2).coerceAtLeast(1)

        volumeLockManager.updateConfiguredVolumes(ring = target)
        volumeLockManager.enforceVolume()

        assertThat(audioManager.getStreamVolume(AudioManager.STREAM_RING)).isEqualTo(target)
    }

    @Test
    fun `a ring volume above the device maximum is clamped, not rejected`() {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING)

        volumeLockManager.updateConfiguredVolumes(ring = max + 50)
        volumeLockManager.enforceVolume()

        assertThat(audioManager.getStreamVolume(AudioManager.STREAM_RING)).isEqualTo(max)
    }

    @Test
    fun `the in-call stream is never muted either`() {
        volumeLockManager.updateConfiguredVolumes(voice = 0)

        volumeLockManager.enforceVolume()

        // A muted earpiece is the same failure as a silent ringtone: the call connects and the
        // senior hears nothing.
        assertThat(audioManager.getStreamVolume(AudioManager.STREAM_VOICE_CALL)).isAtLeast(1)
    }

    @Test
    fun `enforcement restores a phone the user managed to silence`() {
        volumeLockManager.updateConfiguredVolumes(ring = 5)
        audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT

        volumeLockManager.enforceVolume()

        assertThat(audioManager.ringerMode).isEqualTo(AudioManager.RINGER_MODE_NORMAL)
    }

    @Test
    fun `enforcement stands down during an authorised temporary silence`() {
        volumeLockManager.updateConfiguredVolumes(ring = 5)
        volumeLockManager.enforceVolume()
        assertThat(volumeLockManager.isTemporarySilenceActive()).isFalse()

        // The caregiver's own silence window is the one case enforcement must not fight.
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        org.robolectric.Shadows.shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)
        val result = volumeLockManager.silenceTemporarily(15)
        assertThat(result).isTrue()
        audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT

        volumeLockManager.enforceVolume()

        assertThat(volumeLockManager.isTemporarySilenceActive()).isTrue()
        assertThat(audioManager.ringerMode).isEqualTo(AudioManager.RINGER_MODE_SILENT)
    }

    @Test
    fun `AUDIT-INT-02 - silenceTemporarily fails and does not arm when DND access is not granted`() {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        org.robolectric.Shadows.shadowOf(notificationManager).setNotificationPolicyAccessGranted(false)

        val result = volumeLockManager.silenceTemporarily(15)

        assertThat(result).isFalse()
        assertThat(volumeLockManager.isTemporarySilenceActive()).isFalse()
        assertThat(volumeLockManager.temporarySilenceRemainingMinutes.value).isNull()

        // enforceVolume continues to work and does not believe silence is active
        volumeLockManager.updateConfiguredVolumes(ring = 5)
        volumeLockManager.enforceVolume()
        assertThat(audioManager.ringerMode).isEqualTo(AudioManager.RINGER_MODE_NORMAL)
    }

    @Test
    fun `AUDIT-INT-02 - silenceTemporarily succeeds and arms when DND access is granted`() {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        org.robolectric.Shadows.shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)

        val result = volumeLockManager.silenceTemporarily(15)

        assertThat(result).isTrue()
        assertThat(volumeLockManager.isTemporarySilenceActive()).isTrue()
        assertThat(volumeLockManager.temporarySilenceRemainingMinutes.value).isEqualTo(15)

        // Cancel cleans up
        volumeLockManager.cancelTemporarySilence()
        assertThat(volumeLockManager.isTemporarySilenceActive()).isFalse()
        assertThat(volumeLockManager.temporarySilenceRemainingMinutes.value).isNull()
    }

    @Test
    fun `startEnforcement is idempotent and leaves the lock active`() {
        volumeLockManager.startEnforcement()
        volumeLockManager.startEnforcement()

        assertThat(volumeLockManager.isLockActive).isTrue()
    }


    /**
     * F-11: media is kept audible, not kept at maximum.
     *
     * Enforcement used to raise STREAM_MUSIC to the same percentage as the ringer -- 100% by
     * default -- every time it ran. Media is not the reachability tenet; nobody misses a call
     * because a video was quiet. What it did instead was make every WhatsApp voice note play at
     * full volume with no way to turn it down, because the lock put it straight back.
     */
    @Test
    fun `enforcement does not put media back to maximum`() {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val chosen = (max * 2 / 3).coerceAtLeast(1)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, chosen, 0)

        volumeLockManager.enforceVolume()

        assertThat(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)).isEqualTo(chosen)
    }

    /** But silent media is still lifted: a voice note from family must not play silently. */
    @Test
    fun `enforcement lifts media off zero so a voice note can be heard`() {
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)

        volumeLockManager.enforceVolume()

        assertThat(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)).isAtLeast(1)
    }

    @Test
    fun `the media floor leaves room to turn it down`() {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)

        volumeLockManager.enforceVolume()

        // Audible, and well below the maximum, or there would be nothing to lower.
        assertThat(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)).isLessThan(max)
    }

    @Test
    fun `temporary silence persists across simulated process death`() = runTest {
        val store = SettingsStore(context)
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        org.robolectric.Shadows.shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)

        var simulatedTime = 1_000_000L
        val scope1 = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default + kotlinx.coroutines.SupervisorJob())
        val manager1 = VolumeLockManager(
            context = context,
            adminComponent = adminComponent,
            pinSecurityManager = null,
            settingsStore = store,
            clock = { simulatedTime },
            coroutineScope = scope1
        )

        // Start 15 minute silence
        val started = manager1.silenceTemporarily(15)
        assertThat(started).isTrue()
        assertThat(manager1.isTemporarySilenceActive()).isTrue()
        assertThat(manager1.temporarySilenceRemainingMinutes.value).isEqualTo(15)

        manager1.awaitPersistence()
        assertThat(store.now(org.calmaphone.app.core.settings.SettingsCatalog.TEMPORARY_SILENCE_UNTIL)).isGreaterThan(0L)

        // Simulate process death: process 1 is killed, canceling its scope
        scope1.cancel()

        // 5 minutes elapse
        simulatedTime += 5 * 60_000L

        // Process death -> manager recreated in new process/scope
        val scope2 = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default + kotlinx.coroutines.SupervisorJob())
        val manager2 = VolumeLockManager(
            context = context,
            adminComponent = adminComponent,
            pinSecurityManager = null,
            settingsStore = store,
            clock = { simulatedTime },
            coroutineScope = scope2
        )

        // Silence is still active with 10 minutes remaining
        assertThat(manager2.isTemporarySilenceActive()).isTrue()
        assertThat(manager2.temporarySilenceRemainingMinutes.value).isEqualTo(10)

        // Clean up
        manager2.cancelTemporarySilence()
        manager2.awaitPersistence()
        assertThat(manager2.isTemporarySilenceActive()).isFalse()
        assertThat(store.now(org.calmaphone.app.core.settings.SettingsCatalog.TEMPORARY_SILENCE_UNTIL)).isEqualTo(0L)
        scope2.cancel()
    }

    @Test
    fun `expired persisted temporary silence restores sound and clears key on startup`() = runTest {
        val store = SettingsStore(context)
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        org.robolectric.Shadows.shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)

        var simulatedTime = 1_000_000L
        val expiredDeadline = simulatedTime - 5 * 60_000L
        store.set(org.calmaphone.app.core.settings.SettingsCatalog.TEMPORARY_SILENCE_UNTIL, expiredDeadline)
        audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE

        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default + kotlinx.coroutines.SupervisorJob())
        // Process death and restart
        val manager = VolumeLockManager(
            context = context,
            adminComponent = adminComponent,
            pinSecurityManager = null,
            settingsStore = store,
            clock = { simulatedTime },
            coroutineScope = scope
        )

        // Silence should be expired, sound restored, and key cleared
        assertThat(manager.isTemporarySilenceActive()).isFalse()
        assertThat(manager.temporarySilenceRemainingMinutes.value).isNull()
        assertThat(audioManager.ringerMode).isEqualTo(AudioManager.RINGER_MODE_NORMAL)
        manager.awaitPersistence()
        assertThat(store.now(org.calmaphone.app.core.settings.SettingsCatalog.TEMPORARY_SILENCE_UNTIL)).isEqualTo(0L)
        scope.cancel()
    }

    @Test
    fun `device owner restriction is re-applied when restored silence ends`() = runTest {
        val store = SettingsStore(context)
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as android.app.admin.DevicePolicyManager
        val shadowDpm = org.robolectric.Shadows.shadowOf(dpm)
        shadowDpm.setDeviceOwner(adminComponent)

        val userManager = context.getSystemService(Context.USER_SERVICE) as android.os.UserManager
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        org.robolectric.Shadows.shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)

        var simulatedTime = 1_000_000L
        val deadline = simulatedTime + 10 * 60_000L
        store.set(org.calmaphone.app.core.settings.SettingsCatalog.TEMPORARY_SILENCE_UNTIL, deadline)

        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default + kotlinx.coroutines.SupervisorJob())
        // Manager created with persisted silence active
        val manager = VolumeLockManager(
            context = context,
            adminComponent = adminComponent,
            pinSecurityManager = null,
            settingsStore = store,
            clock = { simulatedTime },
            coroutineScope = scope
        )

        assertThat(manager.isTemporarySilenceActive()).isTrue()
        // During silence, restriction is lifted
        assertThat(userManager.hasUserRestriction(android.os.UserManager.DISALLOW_ADJUST_VOLUME)).isFalse()

        // Cancel silence -> restriction must be re-applied
        manager.cancelTemporarySilence()
        manager.awaitPersistence()
        assertThat(manager.isTemporarySilenceActive()).isFalse()
        assertThat(userManager.hasUserRestriction(android.os.UserManager.DISALLOW_ADJUST_VOLUME)).isTrue()
        scope.cancel()
    }

    @Test
    fun `when DND access is granted openDndSettings targets ZEN_MODE_PRIORITY_SETTINGS`() {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        org.robolectric.Shadows.shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)

        volumeLockManager.openDndSettings()

        val nextIntent = org.robolectric.Shadows.shadowOf(context as android.app.Application).nextStartedActivity
        assertThat(nextIntent).isNotNull()
        assertThat(nextIntent.action).isEqualTo(android.provider.Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS)
    }

    @Test
    fun `when DND access is not granted openDndSettings targets NOTIFICATION_POLICY_ACCESS_SETTINGS`() {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        org.robolectric.Shadows.shadowOf(notificationManager).setNotificationPolicyAccessGranted(false)

        volumeLockManager.openDndSettings()

        val nextIntent = org.robolectric.Shadows.shadowOf(context as android.app.Application).nextStartedActivity
        assertThat(nextIntent).isNotNull()
        assertThat(nextIntent.action).isEqualTo(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
    }
}
