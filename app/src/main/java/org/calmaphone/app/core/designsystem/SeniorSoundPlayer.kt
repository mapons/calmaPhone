package org.calmaphone.app.core.designsystem

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import androidx.annotation.VisibleForTesting
import org.calmaphone.app.R

/**
 * Global audio feedback player for senior buttons and interactive tiles (S-18 / T-205).
 *
 * Plays a subtle, gentle click sound via [SoundPool] configured for system sonification
 * ([AudioAttributes.USAGE_ASSISTANCE_SONIFICATION], corresponding to [android.media.AudioManager.STREAM_SYSTEM]).
 *
 * Feedback is gated by:
 * - Caregiver preference ([isEnabled]), default ON.
 * - Active phone calls ([isCallActive]), to avoid disrupting ongoing conversations.
 */
object SeniorSoundPlayer {
    private const val TAG = "SeniorSoundPlayer"

    @Volatile
    var isEnabled: Boolean = true

    @Volatile
    var isCallActive: Boolean = false

    @Volatile
    private var soundPool: SoundPool? = null

    @Volatile
    private var clickSoundId: Int = 0

    @Volatile
    private var isLoaded: Boolean = false

    @VisibleForTesting
    var playCountForTesting: Int = 0

    /**
     * Initializes the [SoundPool] and loads the click sound asset.
     * Safe to call multiple times (idempotent).
     */
    @Suppress("TooGenericExceptionCaught")
    fun init(context: Context) {
        if (soundPool != null) return
        try {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val pool = SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(attributes)
                .build()

            pool.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0 && sampleId == clickSoundId) {
                    isLoaded = true
                }
            }

            clickSoundId = pool.load(context.applicationContext, R.raw.senior_click, 1)
            soundPool = pool
        } catch (e: Exception) {
            Log.w(TAG, "Failed to initialize SoundPool", e)
        }
    }

    /**
     * Plays the senior button click sound if enabled and no call is active.
     */
    fun playClick() {
        if (!isEnabled || isCallActive) return
        playCountForTesting++
        val pool = soundPool ?: return
        val id = clickSoundId
        if (id != 0) {
            try {
                pool.play(id, 1f, 1f, 1, 0, 1f)
            } catch (ignored: Exception) {
                Log.d(TAG, "Error playing click sound", ignored)
            }
        }
    }

    @VisibleForTesting
    fun resetForTesting(
        enabled: Boolean = true,
        callActive: Boolean = false
    ) {
        isEnabled = enabled
        isCallActive = callActive
        playCountForTesting = 0
    }
}
