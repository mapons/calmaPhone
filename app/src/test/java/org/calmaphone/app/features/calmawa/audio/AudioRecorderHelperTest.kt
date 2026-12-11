package org.calmaphone.app.features.calmawa.audio

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.provider.CalmaFileProvider
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioRecorderHelperTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        org.calmaphone.app.testing.FileProviderTestHelper.resetFileProviderCache()
        AudioRecorderHelper.clearActiveGrantsForTesting()
        File(context.cacheDir, "calma_wa_audios").deleteRecursively()
        File(context.cacheDir, "contact_photos").deleteRecursively()
    }

    @After
    fun tearDown() {
        AudioRecorderHelper.clearActiveGrantsForTesting()
        File(context.cacheDir, "calma_wa_audios").deleteRecursively()
        File(context.cacheDir, "contact_photos").deleteRecursively()
    }

    private fun getAudioFile(name: String): File {
        val dir = File(context.cacheDir, "calma_wa_audios").apply { mkdirs() }
        return File(dir, name).apply { writeText("dummy") }
    }

    @Test
    fun normalizePhoneNumber_spanishNationalNumber_prependsCountryCode() {
        val normalized = AudioRecorderHelper.normalizePhoneNumber("612345678")
        assertThat(normalized).isEqualTo("34612345678")
    }

    @Test
    fun normalizePhoneNumber_alreadyWithCountryCode_preservesDigits() {
        val normalized = AudioRecorderHelper.normalizePhoneNumber("+34612345678")
        assertThat(normalized).isEqualTo("34612345678")
    }

    @Test
    fun normalizePhoneNumber_internationalDoubleZero_convertsProperly() {
        val normalized = AudioRecorderHelper.normalizePhoneNumber("0033123456789")
        assertThat(normalized).isEqualTo("33123456789")
    }

    @Test
    fun normalizePhoneNumber_blankOrNull_returnsEmpty() {
        assertThat(AudioRecorderHelper.normalizePhoneNumber(null)).isEmpty()
        assertThat(AudioRecorderHelper.normalizePhoneNumber("   ")).isEmpty()
    }

    @Test
    fun createFallbackShareIntent_setsActionAndMimeType() {
        val tempFile = getAudioFile("test_fallback.m4a")

        val intent = AudioRecorderHelper.createFallbackShareIntent(context, tempFile)

        assertThat(intent.action).isEqualTo(Intent.ACTION_SEND)
        assertThat(intent.type).isEqualTo("audio/mp4")
        assertThat(intent.clipData).isNotNull()
        assertThat(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION).isNotEqualTo(0)
    }

    @Test
    fun createShareIntent_oggFile_setsOggMimeTypeAndJid() {
        val tempFile = getAudioFile("test_audio.ogg")

        val intent = AudioRecorderHelper.createShareIntent(context, tempFile, "+34612345678")

        assertThat(intent.action).isEqualTo(Intent.ACTION_SEND)
        assertThat(intent.type).isEqualTo("audio/ogg")
        assertThat(intent.getStringExtra("jid")).isEqualTo("34612345678@s.whatsapp.net")
    }

    @Test
    fun createShareIntent_standardWhatsAppInstalled_grantsOnlyToWhatsApp() {
        val pm = shadowOf(context.packageManager)
        pm.installPackage(PackageInfo().apply { packageName = "com.whatsapp" })
        val tempFile = getAudioFile("test_wa.m4a")

        val intent = AudioRecorderHelper.createShareIntent(context, tempFile, "+34612345678")

        assertThat(intent.`package`).isEqualTo("com.whatsapp")
        val grants = AudioRecorderHelper.getActiveGrants()
        assertThat(grants).hasSize(1)
        assertThat(grants.first().targetPackage).isEqualTo("com.whatsapp")
        assertThat(grants.first().uri).isEqualTo(CalmaFileProvider.getUriForFile(context, tempFile))
    }

    @Test
    fun createShareIntent_w4bInstalledOnly_grantsOnlyToW4b() {
        val pm = shadowOf(context.packageManager)
        pm.removePackage("com.whatsapp")
        pm.installPackage(PackageInfo().apply { packageName = "com.whatsapp.w4b" })
        val tempFile = getAudioFile("test_w4b.m4a")

        val intent = AudioRecorderHelper.createShareIntent(context, tempFile, "+34612345678")

        assertThat(intent.`package`).isEqualTo("com.whatsapp.w4b")
        val grants = AudioRecorderHelper.getActiveGrants()
        assertThat(grants).hasSize(1)
        assertThat(grants.first().targetPackage).isEqualTo("com.whatsapp.w4b")
        assertThat(grants.first().uri).isEqualTo(CalmaFileProvider.getUriForFile(context, tempFile))
    }

    @Test
    fun createShareIntent_neitherInstalled_grantsToNeither() {
        val pm = shadowOf(context.packageManager)
        pm.removePackage("com.whatsapp")
        pm.removePackage("com.whatsapp.w4b")
        val tempFile = getAudioFile("test_none.m4a")

        val intent = AudioRecorderHelper.createShareIntent(context, tempFile, "+34612345678")

        assertThat(intent.`package`).isNull()
        val grants = AudioRecorderHelper.getActiveGrants()
        assertThat(grants).isEmpty()
    }

    @Test
    fun cleanupStaleAudiosAndGrants_removesStaleNotesAndSparesRecent() {
        val now = 1_000_000_000L
        val audiosDir = File(context.cacheDir, "calma_wa_audios").apply { mkdirs() }
        val staleFile = File(audiosDir, "calma_stale.m4a").apply {
            writeText("stale_audio")
            setLastModified(now - 35 * 60 * 1000L) // 35 min old (> 30 min)
        }
        val recentFile = File(audiosDir, "calma_recent.m4a").apply {
            writeText("recent_audio")
            setLastModified(now - 5 * 60 * 1000L) // 5 min old (< 30 min)
        }

        AudioRecorderHelper.cleanupStaleAudiosAndGrants(context, nowMs = now)

        assertThat(staleFile.exists()).isFalse()
        assertThat(recentFile.exists()).isTrue()
    }

    @Test
    fun cleanupStaleAudiosAndGrants_revokesStaleGrantsAndSparesRecent() {
        val now = 2_000_000_000L
        val staleUri = Uri.parse("content://${context.packageName}.fileprovider/cache/calma_wa_audios/stale.m4a")
        val recentUri = Uri.parse("content://${context.packageName}.fileprovider/cache/calma_wa_audios/recent.m4a")

        AudioRecorderHelper.trackUriGrant(staleUri, "com.whatsapp", grantedAtMs = now - 15 * 60 * 1000L) // 15 min old (> 10 min)
        AudioRecorderHelper.trackUriGrant(recentUri, "com.whatsapp", grantedAtMs = now - 3 * 60 * 1000L) // 3 min old (< 10 min)

        AudioRecorderHelper.cleanupStaleAudiosAndGrants(context, nowMs = now)

        val remainingGrants = AudioRecorderHelper.getActiveGrants()
        assertThat(remainingGrants).hasSize(1)
        assertThat(remainingGrants.first().uri).isEqualTo(recentUri)
    }

    @Test
    fun cleanupStaleAudiosAndGrants_removesContactPhotosResidue() {
        val contactPhotosDir = File(context.cacheDir, "contact_photos").apply { mkdirs() }
        val residuePhoto = File(contactPhotosDir, "contact_12345.jpg").apply {
            writeText("dummy photo data")
        }

        AudioRecorderHelper.cleanupStaleAudiosAndGrants(context)

        assertThat(residuePhoto.exists()).isFalse()
    }

    @Test
    fun calmaFileProvider_helperMethodsWorkCorrectly() {
        assertThat(CalmaFileProvider.getAuthority(context)).isEqualTo("${context.packageName}.fileprovider")
        val tempFile = getAudioFile("test_prov.m4a")
        val uri = CalmaFileProvider.getUriForFile(context, tempFile)
        assertThat(uri.authority).isEqualTo("${context.packageName}.fileprovider")
        assertThat(uri.path).contains("calma_wa_audios")
    }
}
