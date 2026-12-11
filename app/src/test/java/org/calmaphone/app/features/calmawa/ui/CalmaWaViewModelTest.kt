package org.calmaphone.app.features.calmawa.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.features.calmawa.audio.AudioRecorderHelper
import org.calmaphone.app.features.calmawa.call.CallAutoHangupManager
import org.calmaphone.app.features.calmawa.data.CalmaWaRepository
import org.calmaphone.app.features.calmawa.model.WhatsAppContact
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalmaWaViewModelTest {

    @org.junit.Before
    fun setUp() {
        org.calmaphone.app.testing.FileProviderTestHelper.resetFileProviderCache()
    }

    @Test
    fun createOpenChatsIntent_hasExpectedActionPackageAndFlags() {
        val intent = CalmaWaViewModel.createOpenChatsIntent()

        assertThat(intent.action).isEqualTo(Intent.ACTION_VIEW)
        assertThat(intent.data.toString()).isEqualTo("whatsapp://app")
        assertThat(intent.`package`).isEqualTo("com.whatsapp")
        assertThat((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0).isTrue()
    }

    /**
     * X-01: recordings live in cache/calma_wa_audios/, which is the one cache subdirectory the
     * FileProvider exposes. These tests used to drop files in the cache root and passed only
     * because the provider mapped the whole root -- the very configuration X-01 removed.
     */
    private fun audioFile(context: Context, name: String, bytes: ByteArray): File {
        val dir = File(context.cacheDir, "calma_wa_audios").apply { mkdirs() }
        return File(dir, name).apply { writeBytes(bytes) }
    }

    @Test
    fun createShareIntent_generatesValidIntentsForOggAndM4a() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val oggFile = audioFile(context, "test_audio.ogg", byteArrayOf(1, 2, 3, 4))
        val oggIntent = AudioRecorderHelper.createShareIntent(context, oggFile, "+34612345678")

        assertThat(oggIntent.action).isEqualTo(Intent.ACTION_SEND)
        assertThat(oggIntent.type).isEqualTo("audio/ogg")
        assertThat(oggIntent.clipData).isNotNull()
        assertThat(oggIntent.getStringExtra("jid")).isEqualTo("34612345678@s.whatsapp.net")
        assertThat(oggIntent.hasExtra(Intent.EXTRA_TEXT)).isFalse()
        assertThat((oggIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0).isTrue()
        assertThat((oggIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0).isTrue()

        val m4aFile = audioFile(context, "test_audio.m4a", byteArrayOf(1, 2, 3, 4))
        val m4aIntent = AudioRecorderHelper.createShareIntent(context, m4aFile, null)

        assertThat(m4aIntent.action).isEqualTo(Intent.ACTION_SEND)
        assertThat(m4aIntent.type).isEqualTo("audio/mp4")
        assertThat(m4aIntent.clipData).isNotNull()
        assertThat(m4aIntent.hasExtra("jid")).isFalse()
        assertThat(m4aIntent.hasExtra(Intent.EXTRA_TEXT)).isFalse()
    }

    @Test
    fun normalizePhoneNumber_handlesNationalAndInternationalFormats() {
        assertThat(AudioRecorderHelper.normalizePhoneNumber("+34 612 34 56 78")).isEqualTo("34612345678")
        // 9-digit Spanish mobile/landline without country code
        assertThat(AudioRecorderHelper.normalizePhoneNumber("612345678")).isEqualTo("34612345678")
        assertThat(AudioRecorderHelper.normalizePhoneNumber("712345678")).isEqualTo("34712345678")
        assertThat(AudioRecorderHelper.normalizePhoneNumber("912345678")).isEqualTo("34912345678")
        // Leading 00 international prefix
        assertThat(AudioRecorderHelper.normalizePhoneNumber("0034612345678")).isEqualTo("34612345678")
        // Other international number
        assertThat(AudioRecorderHelper.normalizePhoneNumber("+1 202 555 0123")).isEqualTo("12025550123")
        // Blank or null
        assertThat(AudioRecorderHelper.normalizePhoneNumber("")).isEqualTo("")
        assertThat(AudioRecorderHelper.normalizePhoneNumber(null)).isEqualTo("")
    }

    /**
     * A-06b: a national number takes the country code of the SIM's network, not a hardcoded "34".
     * Prefixing every 9-digit number with Spain's code addressed a French or German contact as a
     * Spanish one, so the voice note reached the wrong jid or nobody.
     */
    @Test
    fun normalizePhoneNumber_usesTheNetworkRegionForNationalNumbers() {
        assertThat(AudioRecorderHelper.normalizePhoneNumber("612345678", "ES")).isEqualTo("34612345678")
        assertThat(AudioRecorderHelper.normalizePhoneNumber("612345678", "FR")).isEqualTo("33612345678")
        assertThat(AudioRecorderHelper.normalizePhoneNumber("15112345678", "DE")).isEqualTo("4915112345678")

        // An already-international number is untouched whatever the region says.
        assertThat(AudioRecorderHelper.normalizePhoneNumber("+34 612 34 56 78", "FR")).isEqualTo("34612345678")

        // No SIM to ask: the historical Spanish assumption remains the best guess available.
        assertThat(AudioRecorderHelper.normalizePhoneNumber("612345678", null)).isEqualTo("34612345678")
    }

    @Test
    fun createFallbackShareIntent_createsGenericShareIntentWithoutPackage() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val m4aFile = audioFile(context, "fallback_test.m4a", byteArrayOf(1, 2, 3))
        val fallback = AudioRecorderHelper.createFallbackShareIntent(context, m4aFile)

        assertThat(fallback.action).isEqualTo(Intent.ACTION_SEND)
        assertThat(fallback.type).isEqualTo("audio/mp4")
        assertThat(fallback.`package`).isNull()
        assertThat(fallback.clipData).isNotNull()
        assertThat(fallback.hasExtra("jid")).isFalse()
        assertThat(fallback.hasExtra(Intent.EXTRA_TEXT)).isFalse()
        assertThat((fallback.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0).isTrue()
    }

    @Test
    fun calmaFileProvider_resolvesGuaranteedMimeTypes() {
        val provider = org.calmaphone.app.core.provider.CalmaFileProvider()

        val m4aUri = android.net.Uri.parse("content://org.calmaphone.app.fileprovider/cache/calma_audio.m4a")
        assertThat(provider.getType(m4aUri)).isEqualTo("audio/mp4")

        val oggUri = android.net.Uri.parse("content://org.calmaphone.app.fileprovider/cache/calma_audio.ogg")
        assertThat(provider.getType(oggUri)).isEqualTo("audio/ogg")

        val apkUri = android.net.Uri.parse("content://org.calmaphone.app.fileprovider/files/update.apk")
        assertThat(provider.getType(apkUri)).isEqualTo("application/vnd.android.package-archive")
    }

    @Test
    fun callAutoHangupManager_marksCallStartedAndTracksState() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val manager = CallAutoHangupManager(context)

        assertThat(manager.callWasStartedByUs).isFalse()
        manager.markCallStarted()
        assertThat(manager.callWasStartedByUs).isTrue()
        assertThat(manager.callStartTime).isGreaterThan(0L)
    }

    @Test
    fun createCallIntents_w4bTarget_usesW4bMimeAndPackage() {
        val audioIntent = CalmaWaViewModel.createAudioCallIntent("com.whatsapp.w4b", 501L)
        assertThat(audioIntent.action).isEqualTo(Intent.ACTION_VIEW)
        assertThat(audioIntent.`package`).isEqualTo("com.whatsapp.w4b")
        assertThat(audioIntent.type).isEqualTo(CalmaWaRepository.MIME_W4B_VOIP_CALL)
        assertThat(audioIntent.data.toString()).isEqualTo("content://com.android.contacts/data/501")

        val videoIntent = CalmaWaViewModel.createVideoCallIntent("com.whatsapp.w4b", 502L)
        assertThat(videoIntent.action).isEqualTo(Intent.ACTION_VIEW)
        assertThat(videoIntent.`package`).isEqualTo("com.whatsapp.w4b")
        assertThat(videoIntent.type).isEqualTo(CalmaWaRepository.MIME_W4B_VIDEO_CALL)
        assertThat(videoIntent.data.toString()).isEqualTo("content://com.android.contacts/data/502")
    }

    @Test
    fun createCallIntents_standardTarget_usesWhatsAppMimeAndPackage() {
        val audioIntent = CalmaWaViewModel.createAudioCallIntent("com.whatsapp", 301L)
        assertThat(audioIntent.action).isEqualTo(Intent.ACTION_VIEW)
        assertThat(audioIntent.`package`).isEqualTo("com.whatsapp")
        assertThat(audioIntent.type).isEqualTo(CalmaWaRepository.MIME_WHATSAPP_VOIP_CALL)
        assertThat(audioIntent.data.toString()).isEqualTo("content://com.android.contacts/data/301")

        val videoIntent = CalmaWaViewModel.createVideoCallIntent("com.whatsapp", 302L)
        assertThat(videoIntent.action).isEqualTo(Intent.ACTION_VIEW)
        assertThat(videoIntent.`package`).isEqualTo("com.whatsapp")
        assertThat(videoIntent.type).isEqualTo(CalmaWaRepository.MIME_WHATSAPP_VIDEO_CALL)
        assertThat(videoIntent.data.toString()).isEqualTo("content://com.android.contacts/data/302")
    }

    /**
     * T-181 / WA-01: In a w4b-only environment, launchAudioCall and launchVideoCall resolve
     * w4b package, w4b row id, and w4b MIME type.
     */
    @Test
    fun launchCalls_w4bOnlyEnvironment_usesW4bPackageMimeAndRowId() {
        val app = ApplicationProvider.getApplicationContext<CalmaLauncherApp>()
        val pm = shadowOf(app.packageManager)

        // Ensure com.whatsapp is NOT installed, and com.whatsapp.w4b IS installed
        pm.removePackage("com.whatsapp")
        val w4bPackageInfo = PackageInfo().apply { packageName = "com.whatsapp.w4b" }
        pm.installPackage(w4bPackageInfo)

        val waContainer = org.calmaphone.app.features.calmawa.di.CalmaWaContainer.getInstance(app)
        val viewModel = CalmaWaViewModel(
            application = app,
            repository = waContainer.repository,
            callAutoHangupManager = waContainer.callAutoHangupManager,
            pinSecurityManager = app.container.pinSecurityManager
        )

        val contact = WhatsAppContact(
            contactId = "c-w4b",
            name = "Business Contact",
            phoneNumber = "+34611223344",
            phoneE164 = "34611223344",
            voipCallDataRowId = 101L,
            videoCallDataRowId = 102L,
            w4bVoipCallDataRowId = 201L,
            w4bVideoCallDataRowId = 202L
        )

        val shadowApp = shadowOf(app)

        viewModel.launchAudioCall(app, contact)
        val startedAudio = shadowApp.nextStartedActivity
        assertThat(startedAudio).isNotNull()
        assertThat(startedAudio.`package`).isEqualTo("com.whatsapp.w4b")
        assertThat(startedAudio.type).isEqualTo(CalmaWaRepository.MIME_W4B_VOIP_CALL)
        assertThat(startedAudio.data.toString()).isEqualTo("content://com.android.contacts/data/201")

        viewModel.launchVideoCall(app, contact)
        val startedVideo = shadowApp.nextStartedActivity
        assertThat(startedVideo).isNotNull()
        assertThat(startedVideo.`package`).isEqualTo("com.whatsapp.w4b")
        assertThat(startedVideo.type).isEqualTo(CalmaWaRepository.MIME_W4B_VIDEO_CALL)
        assertThat(startedVideo.data.toString()).isEqualTo("content://com.android.contacts/data/202")
    }

    /**
     * T-181 / WA-04: On a SIM-less device, E.164 national formatting falls back to the system
     * Locale before defaulting to Spain ("34").
     */
    @Test
    fun normalizePhoneNumber_simLessNonSpanishLocale_derivesCountryFromLocale() {
        val originalLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.FRANCE)
            // French national format: 06 12 34 56 78
            assertThat(AudioRecorderHelper.normalizePhoneNumber("0612345678", null)).isEqualTo("33612345678")
            assertThat(AudioRecorderHelper.normalizePhoneNumber("612345678", null)).isEqualTo("33612345678")

            Locale.setDefault(Locale.GERMANY)
            // German national format: 0151 12345678
            assertThat(AudioRecorderHelper.normalizePhoneNumber("015112345678", null)).isEqualTo("4915112345678")
            assertThat(AudioRecorderHelper.normalizePhoneNumber("15112345678", null)).isEqualTo("4915112345678")
        } finally {
            Locale.setDefault(originalLocale)
        }
    }
}
