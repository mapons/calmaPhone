package org.calmaphone.app.features.calmawa.audio

import android.content.Context
import android.content.Intent
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.FileProvider
import org.calmaphone.app.core.provider.CalmaFileProvider
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Manages audio recording using MediaRecorder and prepares shareable audio files
 * for WhatsApp with optimal format compatibility (AAC audio in .m4a container).
 */
class AudioRecorderHelper(private val context: Context) {

    private var mediaRecorder: MediaRecorder? = null
    private var activeAudioFile: File? = null
    private var recordingStartTime = 0L
    private var lastRecordedDurationMs = 0L

    var isRecording: Boolean = false
        private set

    fun startRecording(): Result<File> {
        return try {
            stopAndRelease()

            val audiosDir = File(context.cacheDir, "calma_wa_audios").apply {
                if (!exists()) mkdirs()
            }

            // SEC-13 / T-183: Clean up stale audio files and expired grants
            cleanupStaleAudiosAndGrants(context)

            val extension = "m4a"
            val file = File(audiosDir, "calma_audio_${System.currentTimeMillis()}.$extension")

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            try {
                recorder.apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setAudioSamplingRate(44100)
                    setAudioEncodingBitRate(96000)
                    setOutputFile(file.absolutePath)
                    prepare()
                    start()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Standard audio recording parameters failed, retrying with device defaults", e)
                recorder.reset()
                recorder.apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setOutputFile(file.absolutePath)
                    prepare()
                    start()
                }
            }

            mediaRecorder = recorder
            activeAudioFile = file
            recordingStartTime = System.currentTimeMillis()
            lastRecordedDurationMs = 0L
            isRecording = true

            Log.i(TAG, "Audio recording started: ${file.name}")
            Result.success(file)
        } catch (e: Exception) {
            Log.e(TAG, "Error starting audio recording", e)
            stopAndRelease()
            Result.failure(e)
        }
    }

    fun stopRecording(): File? {
        if (!isRecording) return null
        lastRecordedDurationMs = System.currentTimeMillis() - recordingStartTime
        return try {
            mediaRecorder?.stop()
            val file = activeAudioFile
            stopAndRelease()
            file
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping audio recording", e)
            cancelRecording()
            null
        }
    }

    fun cancelRecording() {
        try {
            mediaRecorder?.stop()
        } catch (e: Exception) {
            Log.d(TAG, "MediaRecorder stop failed (possibly not started or empty)", e)
        }
        stopAndRelease()
        lastRecordedDurationMs = 0L
        activeAudioFile?.delete()
        activeAudioFile = null
    }

    /**
     * Resets recording state after sending without deleting the generated audio file,
     * allowing WhatsApp asynchronous access to read and transmit it.
     */
    fun releaseAfterSend() {
        stopAndRelease()
        lastRecordedDurationMs = 0L
        activeAudioFile = null
    }

    fun getRecordingDurationMs(): Long {
        if (isRecording) {
            return System.currentTimeMillis() - recordingStartTime
        }
        return lastRecordedDurationMs
    }

    /**
     * Reads current amplitude (0 to 32767) normalized to a 0.0f - 1.0f range.
     */
    fun getNormalizedAmplitude(): Float {
        if (!isRecording) return 0f
        return try {
            val max = mediaRecorder?.maxAmplitude ?: 0
            (max / 32767f).coerceIn(0.05f, 1f)
        } catch (e: Exception) {
            0.05f
        }
    }

    private fun stopAndRelease() {
        try {
            mediaRecorder?.release()
        } catch (e: Exception) {
            Log.d(TAG, "MediaRecorder release failed", e)
        }
        mediaRecorder = null
        isRecording = false
    }

    companion object {
        private const val TAG = "AudioRecorderHelper"

        fun isWhatsAppInstalled(context: Context): Boolean {
            return isPackageInstalled(context, "com.whatsapp") || isPackageInstalled(context, "com.whatsapp.w4b")
        }

        fun getInstalledWhatsAppPackage(context: Context): String? {
            return when {
                isPackageInstalled(context, "com.whatsapp") -> "com.whatsapp"
                isPackageInstalled(context, "com.whatsapp.w4b") -> "com.whatsapp.w4b"
                else -> null
            }
        }

        /**
         * Digits of [phone] in international form, for the WhatsApp `jid` extra.
         *
         * A-06b: the country code comes from the SIM, not from a hardcoded "34". A national number
         * used to be prefixed with Spain's code on every device, so a French or German caregiver's
         * contact was addressed as a Spanish number and the voice note went to the wrong jid --
         * or to nobody. [PhoneNumberUtils.formatNumberToE164] does the same job against the
         * network's country, and the old rule stays only as the fallback for when there is no SIM
         * to ask (an emulator, airplane mode at boot), where the previous behaviour is the best
         * guess available.
         */
        fun normalizePhoneNumber(phone: String?, defaultRegion: String? = null): String {
            if (phone.isNullOrBlank()) return ""
            var digits = phone.filter { it.isDigit() }
            if (digits.startsWith("00")) {
                digits = digits.removePrefix("00")
            }
            val region = defaultRegion?.takeIf { it.isNotBlank() }?.uppercase()
                ?: java.util.Locale.getDefault().country.takeIf { it.isNotBlank() }?.uppercase()
            if (region != null) {
                // Resolves a national number against that country and leaves an already
                // international one alone. Returns null when the pair does not make a valid
                // number, which is exactly when the fallback below should decide.
                val e164 = try {
                    android.telephony.PhoneNumberUtils.formatNumberToE164(digits, region)
                } catch (e: Exception) {
                    null
                }
                if (!e164.isNullOrBlank()) {
                    return e164.filter { it.isDigit() }
                }
            }

            // No usable region, or a number that country does not recognise: keep the historical
            // Spanish assumption for the national mobile and landline ranges.
            Log.d(TAG, "E.164 fallback engaged: defaulting to country code 34 for national digits: $digits (region: $region)")
            return if (digits.length == 9 && digits.first() in '6'..'9') "34$digits" else digits
        }

        /** ISO country of the SIM's network, or system Locale country when there is no SIM to ask. */
        private fun networkRegion(context: Context): String? = try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
            (tm?.networkCountryIso ?: "").takeIf { it.isNotBlank() }
                ?: tm?.simCountryIso?.takeIf { it.isNotBlank() }
                ?: java.util.Locale.getDefault().country.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            java.util.Locale.getDefault().country.takeIf { it.isNotBlank() }
        }

        data class ActiveUriGrant(
            val uri: Uri,
            val targetPackage: String,
            val grantedAtMs: Long
        )

        const val GRANT_EXPIRATION_MS = 10 * 60 * 1000L // 10 minutes
        const val AUDIO_EXPIRATION_MS = 30 * 60 * 1000L // 30 minutes

        private val activeGrants = CopyOnWriteArrayList<ActiveUriGrant>()

        internal fun trackUriGrant(
            uri: Uri,
            targetPackage: String,
            grantedAtMs: Long = System.currentTimeMillis()
        ) {
            activeGrants.add(ActiveUriGrant(uri, targetPackage, grantedAtMs))
        }

        @VisibleForTesting
        internal fun getActiveGrants(): List<ActiveUriGrant> = activeGrants.toList()

        @VisibleForTesting
        internal fun clearActiveGrantsForTesting() {
            activeGrants.clear()
        }

        fun createShareIntent(context: Context, audioFile: File, phoneE164: String?): Intent {
            // A-06a: no setReadable(true, false). Marking the recording world-readable put the
            // senior's private voice note within reach of every app on the device, and it was
            // never needed: the FileProvider URI below carries FLAG_GRANT_READ_URI_PERMISSION
            // and an explicit grantUriPermission to the resolved target package.
            val uri: Uri = CalmaFileProvider.getUriForFile(context, audioFile)

            val targetPackage = getInstalledWhatsAppPackage(context)

            val mimeType = if (audioFile.name.endsWith(".ogg", ignoreCase = true)) {
                "audio/ogg"
            } else {
                "audio/mp4"
            }

            // SEC-13 / T-183: Explicitly grant read URI permissions ONLY to the resolved target package
            if (targetPackage != null) {
                try {
                    context.grantUriPermission(targetPackage, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    trackUriGrant(uri, targetPackage)
                } catch (e: Exception) {
                    Log.w(TAG, "Could not grant explicit URI permission to $targetPackage", e)
                }
            }

            val clip = android.content.ClipData(
                android.content.ClipDescription("CalmaWA Audio", arrayOf(mimeType, "audio/*")),
                android.content.ClipData.Item(uri)
            )

            return Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                if (targetPackage != null) {
                    setPackage(targetPackage)
                }
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

                val cleanDigits = normalizePhoneNumber(phoneE164, networkRegion(context))
                if (cleanDigits.isNotBlank()) {
                    putExtra("jid", "$cleanDigits@s.whatsapp.net")
                }
                // NOTE: DO NOT add putExtra(Intent.EXTRA_TEXT, "")!
                // WhatsApp fails or cancels media sharing if an empty or conflicting text extra is passed with audio.
            }
        }

        fun createFallbackShareIntent(context: Context, audioFile: File): Intent {
            // A-06a: see createShareIntent. The chooser receives a granted content:// URI.
            val uri: Uri = CalmaFileProvider.getUriForFile(context, audioFile)

            val mimeType = if (audioFile.name.endsWith(".ogg", ignoreCase = true)) {
                "audio/ogg"
            } else {
                "audio/mp4"
            }

            val clip = android.content.ClipData(
                android.content.ClipDescription("CalmaWA Audio", arrayOf(mimeType, "audio/*")),
                android.content.ClipData.Item(uri)
            )

            return Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        /**
         * SEC-13 / T-183: Deterministically cleans up stale audio recordings (>30 min old),
         * revokes expired URI grants (>= 10 min old), and deletes residue from cache/contact_photos.
         * Safe to call on a background thread (e.g. from MainActivity.onResume or startRecording).
         */
        fun cleanupStaleAudiosAndGrants(
            context: Context,
            nowMs: Long = System.currentTimeMillis()
        ) {
            // 1. Revoke grants that have passed the handoff window (>= 10 minutes)
            val expiredGrants = activeGrants.filter { nowMs - it.grantedAtMs >= GRANT_EXPIRATION_MS }
            for (grant in expiredGrants) {
                revokeGrant(context, grant.targetPackage, grant.uri)
            }
            if (expiredGrants.isNotEmpty()) {
                activeGrants.removeAll(expiredGrants.toSet())
            }

            // 2. Clean up stale audio files older than 30 minutes and revoke any associated grants
            try {
                val audiosDir = File(context.cacheDir, "calma_wa_audios")
                if (audiosDir.exists()) {
                    audiosDir.listFiles()?.forEach { file ->
                        if (nowMs - file.lastModified() > AUDIO_EXPIRATION_MS) {
                            try {
                                val fileUri = CalmaFileProvider.getUriForFile(context, file)
                                context.revokeUriPermission(fileUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                val matchingGrants = activeGrants.filter { it.uri == fileUri }
                                if (matchingGrants.isNotEmpty()) {
                                    activeGrants.removeAll(matchingGrants.toSet())
                                }
                            } catch (e: Exception) {
                                Log.d(TAG, "Failed to revoke uri permission for stale audio file", e)
                            }
                            file.delete()
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error cleaning stale audio files", e)
            }

            // 3. Clean up contact_photos residue
            try {
                val contactPhotosDir = File(context.cacheDir, "contact_photos")
                if (contactPhotosDir.exists()) {
                    contactPhotosDir.listFiles()?.forEach { file ->
                        try {
                            file.delete()
                        } catch (e: Exception) {
                            Log.d(TAG, "Failed to delete stale contact photo file", e)
                        }
                    }
                    try {
                        contactPhotosDir.delete()
                    } catch (e: Exception) {
                        Log.d(TAG, "Failed to delete contactPhotosDir", e)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error cleaning contact_photos residue", e)
            }
        }

        private fun revokeGrant(context: Context, targetPackage: String, uri: Uri) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    try {
                        context.revokeUriPermission(targetPackage, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } catch (e: NoSuchMethodError) {
                        context.revokeUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                } else {
                    context.revokeUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to revoke URI permission for $uri to $targetPackage", e)
            }
        }

        fun isPackageInstalled(context: Context, packageName: String): Boolean {
            return try {
                context.packageManager.getPackageInfo(packageName, 0)
                true
            } catch (e: Exception) {
                false
            }
        }
    }
}
