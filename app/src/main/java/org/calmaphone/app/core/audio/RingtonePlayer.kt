package org.calmaphone.app.core.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import org.calmaphone.app.core.contracts.IPinSecurityManager
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Call ringtone and notification tone player.
 *
 * Essential: Android Telecom delegates ringtone playback to Calma Launcher when it is the default dialer.
 * Uses the ringtone and tone chosen in Admin Settings with fallback to system defaults.
 * Respects ringer mode (silent/vibrate) and temporary silence.
 */
class RingtonePlayer(
    private val context: Context,
    private val pinSecurityManager: IPinSecurityManager? = null,
    private val volumeLockManager: VolumeLockManager? = null
) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    @Suppress("DEPRECATION")
    private val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    private val coroutineScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    /**
     * C-16: all MediaPlayer setup runs here, never on the caller's thread.
     *
     * setDataSource(context, uri) opens a ContentResolver AssetFileDescriptor: it cold-starts
     * MediaProvider and can touch the SD card, and prepare() then decodes a header. Both were on
     * the main thread, on the path that answers an incoming call. A deleted or slow-to-open
     * ringtone stalled the very frame that has to draw the answer button.
     *
     * Single-threaded on purpose: it serialises setup against teardown, so a stop can never race a
     * half-built player.
     */
    private val audioExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "RingtonePlayer").apply { isDaemon = true }
    }

    /**
     * Bumped by every start and every stop. Setup captures it and re-checks before starting, so a
     * stopCallRinging() arriving mid-setup releases the freshly built player instead of letting it
     * ring after the call is gone.
     */
    private val ringGeneration = AtomicInteger(0)

    private var callPlayer: MediaPlayer? = null

    /** AtomicBoolean, not @Volatile: "if not active, become active" is a check-then-act. */
    private val isRingingActive = AtomicBoolean(false)

    // Reactively cached preferences
    private var cachedRingtoneUri: String? = null
    private var cachedNotifToneUri: String? = null
    private var cachedVibrateOnNotifications = true

    init {
        pinSecurityManager?.let { psm ->
            coroutineScope.launch { psm.ringtoneUri.collect { cachedRingtoneUri = it } }
            coroutineScope.launch { psm.notificationToneUri.collect { cachedNotifToneUri = it } }
            coroutineScope.launch { psm.vibrateOnNotifications.collect { cachedVibrateOnNotifications = it } }
        }
    }

    /** Starts looping incoming call ringtone (idempotent). */
    fun startCallRinging() {
        if (!isRingingActive.compareAndSet(false, true)) return
        val generation = ringGeneration.incrementAndGet()

        // B-02: ask about the temporary silence first. When its deadline passed while the phone
        // dozed, this call is what restores the ringer, so reading the ringer mode before it saw the
        // stale VIBRATE and the call only vibrated.
        val silencedTemporarily = volumeLockManager?.isTemporarySilenceActive() == true
        val ringerMode = try { audioManager.ringerMode } catch (e: Exception) { AudioManager.RINGER_MODE_NORMAL }

        // Vibrate whenever not in complete silence
        if (ringerMode != AudioManager.RINGER_MODE_SILENT) {
            startVibrationLoop()
        }

        // Play audible ringtone only in normal mode without active temporary silence
        if (silencedTemporarily || ringerMode != AudioManager.RINGER_MODE_NORMAL) {
            Log.i(TAG, "Incoming call without audible ring (ringerMode=$ringerMode, tempSilence=$silencedTemporarily)")
            return
        }

        val uri = resolveUri(cachedRingtoneUri, RingtoneManager.TYPE_RINGTONE)
        if (uri == null) {
            Log.e(TAG, "Could not resolve any ringtone URI")
            return
        }

        audioExecutor.execute {
            // The synchronous fallback chain is preserved exactly: if the caregiver's chosen tone
            // cannot be opened we fall back to the system ringtone, so an incoming call is never
            // left silent. (Going async via prepareAsync would have moved failures to
            // setOnErrorListener and quietly dropped this.)
            try {
                startPlayer(uri, generation)
                Log.i(TAG, "Call ringing started with URI: $uri")
            } catch (e: Exception) {
                Log.e(TAG, "Error playing custom ringtone, falling back to system ringtone", e)
                releaseCallPlayer()
                try {
                    startPlayer(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), generation)
                } catch (e2: Exception) {
                    Log.e(TAG, "Error playing fallback system ringtone", e2)
                }
            }
        }
    }

    /** Builds and starts the looping player. Runs on [audioExecutor]. */
    private fun startPlayer(uri: Uri?, generation: Int) {
        val player = MediaPlayer()
        player.setDataSource(context, uri ?: throw IllegalStateException("No ringtone URI"))
        player.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        player.isLooping = true
        player.prepare()

        // The call may have been answered or cancelled while we were opening the file.
        if (generation != ringGeneration.get() || !isRingingActive.get()) {
            try { player.release() } catch (e: Exception) { Log.d(TAG, "Failed to release early player", e) }
            Log.d(TAG, "Ringing was cancelled during setup; player released without starting")
            return
        }
        callPlayer = player
        player.start()
    }

    /** Stops ringtone and vibration (idempotent, safe to call from any state). */
    fun stopCallRinging() {
        if (!isRingingActive.get() && callPlayer == null) return
        isRingingActive.set(false)
        // Invalidate any setup still in flight, then release on the same thread that builds
        // players: MediaPlayer is not thread-safe, and the single-threaded executor guarantees the
        // release runs after the creation it is cancelling.
        ringGeneration.incrementAndGet()
        audioExecutor.execute { releaseCallPlayer() }
        try {
            vibrator?.cancel()
        } catch (e: Exception) {
            Log.d(TAG, "Failed to cancel vibrator", e)
        }
        Log.d(TAG, "Call ringing stopped")
    }

    /** Plays notification tone once (SMS/alerts), respecting silence mode. */
    fun playNotificationTone() {
        val silencedTemporarily = volumeLockManager?.isTemporarySilenceActive() == true
        val ringerMode = try { audioManager.ringerMode } catch (e: Exception) { AudioManager.RINGER_MODE_NORMAL }

        // Short alert vibration (if enabled and not in total silence)
        if (cachedVibrateOnNotifications && ringerMode != AudioManager.RINGER_MODE_SILENT) {
            vibrateOnce()
        }

        if (silencedTemporarily || ringerMode != AudioManager.RINGER_MODE_NORMAL) {
            return
        }

        val uri = resolveUri(cachedNotifToneUri, RingtoneManager.TYPE_NOTIFICATION) ?: return
        audioExecutor.execute { playNotificationToneBlocking(uri) }
    }

    /** Runs on [audioExecutor]: setDataSource and prepare both block. */
    private fun playNotificationToneBlocking(uri: Uri) {
        try {
            val player = MediaPlayer()
            player.setDataSource(context, uri)
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            player.setOnCompletionListener { mp ->
                try { mp.release() } catch (e: Exception) { Log.d(TAG, "Failed to release notification player", e) }
            }
            player.prepare()
            player.start()
        } catch (e: Exception) {
            Log.e(TAG, "Error playing notification tone", e)
        }
    }

    private fun resolveUri(preferred: String?, type: Int): Uri? {
        return try {
            preferred?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                ?: RingtoneManager.getActualDefaultRingtoneUri(context, type)
                ?: RingtoneManager.getDefaultUri(type)
        } catch (e: Exception) {
            try {
                RingtoneManager.getDefaultUri(type)
            } catch (e2: Exception) {
                Log.w(TAG, "Failed to resolve default URI for type $type", e2)
                null
            }
        }
    }

    private fun startVibrationLoop() {
        try {
            val pattern = longArrayOf(0, 1000, 1000)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(pattern, 0)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error starting call vibration", e)
        }
    }

    private fun vibrateOnce() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(400)
            }
        } catch (e: Exception) {
            Log.d(TAG, "Failed to vibrate once", e)
        }
    }

    private fun releaseCallPlayer() {
        try {
            callPlayer?.stop()
        } catch (e: Exception) {
            Log.d(TAG, "Failed to stop callPlayer", e)
        }
        try {
            callPlayer?.release()
        } catch (e: Exception) {
            Log.d(TAG, "Failed to release callPlayer", e)
        }
        callPlayer = null
    }

    companion object {
        private const val TAG = "RingtonePlayer"
    }
}
