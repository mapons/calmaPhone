package org.calmaphone.app.core.tts

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import org.calmaphone.app.R
import org.calmaphone.app.core.policy.Distribution
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Text-To-Speech engine manager tuned for senior clarity.
 *
 * Configures playback through the NOTIFICATION audio stream and adopts the active system locale.
 *
 * T-302: when [enabled] is false (the default follows [Distribution.TTS_ENABLED]) the manager is
 * inert: the platform [TextToSpeech] engine is never created or bound, nothing is ever spoken, and
 * [speak] / [speakAlert] still invoke `onDone` immediately so the X-09 contract ("the done
 * callback always fires") holds for every caller that gates UI on it.
 */
class SeniorTtsManager @JvmOverloads constructor(
    private val context: Context,
    private val enabled: Boolean = Distribution.TTS_ENABLED
) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager

    /**
     * X-08: speaking without audio focus meant the message was read OVER whatever was already
     * playing -- the radio, a WhatsApp voice note, or the ringtone of the very call that is
     * arriving. For a senior with hearing loss two overlapping voices are not one message plus
     * background noise, they are nothing intelligible at all.
     *
     * Transient-may-duck is the right grade: other apps lower their volume for a few seconds and
     * come back on their own, which is what reading a short SMS deserves.
     */
    private var audioFocusRequest: Any? = null

    /**
     * The stream the assistant reads on (F-11).
     *
     * It read on STREAM_NOTIFICATION, which is the stream this app pins high so the phone can
     * always be heard ringing. Reading a message therefore came out at alert volume, with no way
     * to make it quieter that did not also risk the senior missing a call -- the two things share
     * one control.
     *
     * STREAM_ACCESSIBILITY exists from Android 8 for exactly this, and matches the
     * USAGE_ASSISTANCE_ACCESSIBILITY attributes the focus request already declares. Below that it
     * falls back to the media stream, which is at least separate from the ringer.
     */
    private fun readingStream(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            android.media.AudioManager.STREAM_ACCESSIBILITY
        } else {
            android.media.AudioManager.STREAM_MUSIC
        }

    private fun requestAudioFocus() {
        val manager = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attributes = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val request = android.media.AudioFocusRequest.Builder(
                    android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                ).setAudioAttributes(attributes).build()
                audioFocusRequest = request
                manager.requestAudioFocus(request)
            } else {
                @Suppress("DEPRECATION")
                manager.requestAudioFocus(
                    null,
                    readingStream(),
                    android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not take audio focus; speaking anyway", e)
        }
    }

    private fun abandonAudioFocus() {
        val manager = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                (audioFocusRequest as? android.media.AudioFocusRequest)?.let { manager.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                manager.abandonAudioFocus(null)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not release audio focus", e)
        } finally {
            audioFocusRequest = null
        }
    }
    private var isInitialized = false
    private var pendingSpeech: String? = null
    private var currentOnDone: (() -> Unit)? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeakingFlow: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    val isSpeaking: Boolean
        get() = _isSpeaking.value || tts?.isSpeaking == true

    init {
        if (enabled) {
            tts = TextToSpeech(context, this)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val currentLocale = Locale.getDefault()
            val result = tts?.setLanguage(currentLocale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                val langOnly = Locale(currentLocale.language)
                val fallbackResult = tts?.setLanguage(langOnly)
                if (fallbackResult == TextToSpeech.LANG_MISSING_DATA || fallbackResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale.ENGLISH)
                }
            }

            // Slightly slower speech rate for maximum clarity for senior users
            tts?.setSpeechRate(0.88f)
            tts?.setPitch(1.0f)

            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    Log.d(TAG, "TTS playback started: $utteranceId")
                    _isSpeaking.value = true
                }

                override fun onDone(utteranceId: String?) {
                    Log.d(TAG, "TTS playback completed: $utteranceId")
                    _isSpeaking.value = false
                    abandonAudioFocus()
                    currentOnDone?.invoke()
                    currentOnDone = null
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    Log.e(TAG, "TTS error on utterance: $utteranceId")
                    _isSpeaking.value = false
                    abandonAudioFocus()
                    // X-09: the callback is INVOKED, not merely dropped. Clearing it without
                    // calling it left anything waiting on "speech finished" waiting forever --
                    // a missing voice for the locale is enough to trigger it -- so a screen
                    // gated on the callback never re-enabled its button.
                    val pending = currentOnDone
                    currentOnDone = null
                    pending?.invoke()
                }
            })

            isInitialized = true
            pendingSpeech?.let {
                speak(it, currentOnDone)
                pendingSpeech = null
            }
            Log.d(TAG, "SeniorTtsManager successfully initialized")
        } else {
            Log.e(TAG, "Failed to initialize TextToSpeech: status $status")
        }
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        if (!enabled) {
            // X-09: never leave a caller waiting for a "finished" that cannot come.
            onDone?.invoke()
            return
        }
        if (!isInitialized) {
            pendingSpeech = text
            currentOnDone = onDone
            return
        }

        currentOnDone = onDone
        requestAudioFocus()
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, readingStream())
        }
        val utteranceId = "utterance_${System.currentTimeMillis()}"
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
    }

    fun speakAlert(senderName: String, messageText: String, onDone: (() -> Unit)? = null) {
        if (!enabled) {
            onDone?.invoke()
            return
        }
        val announcement = context.getString(R.string.tts_new_message_alert, senderName, messageText)
        speak(announcement, onDone)
    }

    fun stop() {
        if (isInitialized) {
            tts?.stop()
        }
        _isSpeaking.value = false
        abandonAudioFocus()
        currentOnDone = null
    }

    fun shutdown() {
        abandonAudioFocus()
        tts?.stop()
        tts?.shutdown()
        tts = null
        isInitialized = false
    }

    companion object {
        private const val TAG = "SeniorTtsManager"
    }
}
