package org.calmaphone.app.core.update

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.calmaphone.app.core.admin.PinSecurityManager
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppUpdateManagerTest {

    private lateinit var context: Context
    private lateinit var pinSecurityManager: PinSecurityManager
    private lateinit var appUpdateManager: AppUpdateManager
    private lateinit var keyPair: KeyPair
    private lateinit var otaManifestVerifier: OtaManifestVerifier
    private lateinit var settingsStore: SettingsStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        pinSecurityManager = mockk(relaxed = true)
        keyPair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val pubKeyB64 = Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)
        otaManifestVerifier = OtaManifestVerifier(pubKeyB64)
        settingsStore = SettingsStore(context)
        appUpdateManager = createManager()
    }

    private val testDispatcher = kotlinx.coroutines.test.UnconfinedTestDispatcher()

    private fun createManager(
        targetContext: Context = context,
        silentInstaller: SilentInstaller = SilentInstaller(targetContext),
        targetStore: SettingsStore = settingsStore,
        targetVerifier: OtaManifestVerifier = otaManifestVerifier,
        targetClient: OkHttpClient = AppUpdateManager.createDefaultOkHttpClient(),
        deviceIdProvider: () -> String = { "device-12345" }
    ): AppUpdateManager {
        return AppUpdateManager(
            context = targetContext,
            silentInstaller = silentInstaller,
            settingsStore = targetStore,
            otaManifestVerifier = targetVerifier,
            ioDispatcher = testDispatcher,
            mainDispatcher = testDispatcher,
            client = targetClient,
            deviceIdProvider = deviceIdProvider
        )
    }

    @Test
    fun testNormalizeGoogleDriveUrl_fileIdUrlConvertedToDirectDownload() {
        val driveUrl = "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQrStUvWxYz123456/view?usp=sharing"
        val expected = "https://drive.usercontent.google.com/download?id=1AbCdEfGhIjKlMnOpQrStUvWxYz123456&export=download&confirm=t"

        val result = appUpdateManager.normalizeGoogleDriveUrl(driveUrl)

        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun testNormalizeGoogleDriveUrl_openIdUrlConvertedToDirectDownload() {
        val driveUrl = "https://drive.google.com/open?id=1AbCdEfGhIjKlMnOpQrStUvWxYz123456"
        val expected = "https://drive.usercontent.google.com/download?id=1AbCdEfGhIjKlMnOpQrStUvWxYz123456&export=download&confirm=t"

        val result = appUpdateManager.normalizeGoogleDriveUrl(driveUrl)

        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun testNormalizeGoogleDriveUrl_alreadyDirectDownloadUrlRemainsUnchanged() {
        val driveUrl = "https://drive.usercontent.google.com/download?id=1AbCdEfGhIjKlMnOpQrStUvWxYz123456&export=download&confirm=t"
        val expected = driveUrl

        val result = appUpdateManager.normalizeGoogleDriveUrl(driveUrl)

        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun testNormalizeGoogleDriveUrl_directUrlRemainsUnchanged() {
        val directUrl = "https://example.com/downloads/launcher.apk"
        val result = appUpdateManager.normalizeGoogleDriveUrl(directUrl)

        assertThat(result).isEqualTo(directUrl)
    }

    @Test
    fun testValidateDownloadedApk_rejectsHtmlFile() {
        val htmlFile = File.createTempFile("fake_update", ".apk")
        htmlFile.writeText("<!DOCTYPE html><html><body>Google Drive - Virus scan warning</body></html>")

        val result = appUpdateManager.validateDownloadedApk(htmlFile)

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).contains("HTML")
        htmlFile.delete()
    }

    @Test
    fun testValidateDownloadedApk_rejectsZipThatIsNotAnApk() {
        val zipFile = File.createTempFile("fake_zip", ".apk")
        java.util.zip.ZipOutputStream(zipFile.outputStream()).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("dummy.txt"))
            zos.write("content".toByteArray())
            zos.closeEntry()
        }

        val result = appUpdateManager.validateDownloadedApk(zipFile)

        assertThat(result.isFailure).isTrue()
        zipFile.delete()
    }

    @Test
    fun testValidateDownloadedApk_rejectsEmptyFile() {
        val emptyFile = File.createTempFile("empty", ".apk")

        val result = appUpdateManager.validateDownloadedApk(emptyFile)

        assertThat(result.isFailure).isTrue()
        emptyFile.delete()
    }

    @Test
    fun testValidateDownloadedApk_foreignPackageRejected() {
        val foreignFile = File.createTempFile("foreign", ".apk")
        foreignFile.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04) + ByteArray(64))

        val result = appUpdateManager.validateDownloadedApk(foreignFile)

        assertThat(result.isFailure).isTrue()
        foreignFile.delete()
    }

    @Test
    fun testValidateDownloadedApk_googleDriveHtmlRejectedBeforeSignature() {
        val html = File.createTempFile("interstitial", ".apk")
        html.writeText("<!DOCTYPE html><html><body>Google Drive - Cannot scan</body></html>")

        val result = appUpdateManager.validateDownloadedApk(html)

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).contains("HTML")
        html.delete()
    }

    @Test
    fun testValidateDownloadedApk_emptyFileRejectedWithoutException() {
        val empty = File.createTempFile("empty", ".apk")

        val result = appUpdateManager.validateDownloadedApk(empty)

        assertThat(result.isFailure).isTrue()
        empty.delete()
    }

    /**
     * X-02: the signature check must fail CLOSED when reading the certificates throws.
     *
     * C-25 fixed the "signatures came back empty" branch and left the catch behind, so any
     * exception -- a corrupt archive, a PackageManager that rejects the file -- skipped the only
     * certificate check this app performs and let the APK reach a Device Owner install session.
     */
    @Test
    fun testValidateSignatureMatches_readerThrowsIsRefusedNotAccepted() {
        val apk = File.createTempFile("update", ".apk")

        val result = appUpdateManager.validateSignatureMatches(
            apkFile = apk,
            readInstalledSignatures = { throw IllegalStateException("PackageManager exploded") },
            readDownloadedSignatures = { setOf("AA") }
        )

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()?.message).contains("signature")
        apk.delete()
    }

    @Test
    fun testValidateSignatureMatches_mismatchedCertificatesRefused() {
        val apk = File.createTempFile("update", ".apk")

        val result = appUpdateManager.validateSignatureMatches(
            apkFile = apk,
            readInstalledSignatures = { setOf("AA") },
            readDownloadedSignatures = { setOf("BB") }
        )

        assertThat(result.isFailure).isTrue()
        apk.delete()
    }

    @Test
    fun testValidateSignatureMatches_identicalCertificatesAccepted() {
        val apk = File.createTempFile("update", ".apk")

        val result = appUpdateManager.validateSignatureMatches(
            apkFile = apk,
            readInstalledSignatures = { setOf("AA") },
            readDownloadedSignatures = { setOf("AA") }
        )

        assertThat(result.isSuccess).isTrue()
        apk.delete()
    }

    @Test
    fun testSanitizeVersionName_validVersionKept() {
        val sanitized = AppUpdateManager.sanitizeVersionName("1.2.3-beta_01")
        assertThat(sanitized).isEqualTo("1.2.3-beta_01")
    }

    @Test
    fun testSanitizeVersionName_pathTraversalStripped() {
        val sanitized = AppUpdateManager.sanitizeVersionName("../../etc/passwd")
        assertThat(sanitized).isEqualTo("....etcpasswd")
        assertThat(sanitized).doesNotContain("/")
        assertThat(sanitized).doesNotContain("\\")
    }

    @Test
    fun testSanitizeVersionName_specialCharactersFiltered() {
        val sanitized = AppUpdateManager.sanitizeVersionName("v1.0.0;rm -rf /")
        assertThat(sanitized).isEqualTo("v1.0.0rm-rf")
    }

    @Test
    fun testSanitizeVersionName_emptyOrAllFilteredYieldsUnknown() {
        val sanitized = AppUpdateManager.sanitizeVersionName("???///$$$")
        assertThat(sanitized).isEqualTo("unknown")
    }

    @Test
    fun testCheckStorageSpace_sufficientSpace_succeeds() {
        // Checking for a small file should easily pass
        val result = appUpdateManager.checkStorageSpace(1024L)
        assertThat(result.isSuccess).isTrue()
    }

    @Test
    fun testCheckStorageSpace_insufficientSpace_failsWithInsufficientStorageException() {
        // Checking for an astronomically large file must fail preflight
        val result = appUpdateManager.checkStorageSpace(Long.MAX_VALUE / 4)
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(InsufficientStorageException::class.java)
        assertThat(result.exceptionOrNull()?.message).contains("Insufficient disk space")
    }

    @Test
    fun testDownloadAndInstallApk_blockedWhenInstallInProgress() = kotlinx.coroutines.test.runTest {
        val mockInstaller = mockk<SilentInstaller>()
        io.mockk.every { mockInstaller.isInstallInProgress() } returns true

        val manager = createManager(silentInstaller = mockInstaller)
        val update = UpdateInfo(
            versionCode = 999,
            versionName = "9.9.9",
            apkUrl = "https://example.com/app.apk",
            releaseNotes = "Notes"
        )

        val result = manager.downloadAndInstallApk(update) {}

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)
        assertThat(result.exceptionOrNull()?.message).contains("already active")
    }

    private fun issueSignedManifest(
        privateKey: PrivateKey = keyPair.private,
        seq: Long = 1L,
        versionCode: Int = 100,
        versionName: String = "1.0.0",
        apkUrl: String = "https://mapons.github.io/calmaPhone/app.apk",
        apkSha256: String = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
        sizeBytes: Long = 25000000L,
        flavor: String = "deviceOwner",
        minSupportedVersionCode: Int = 0,
        notes: String = "Release notes",
        killSwitch: Boolean = false,
        killSwitchVersionCode: Int? = null,
        rolloutPercent: Int = 100
    ): String {
        val killSwitchVal = killSwitchVersionCode ?: killSwitch
        val payload = """{"seq":$seq,"versionCode":$versionCode,"versionName":"$versionName","apkUrl":"$apkUrl","apkSha256":"$apkSha256","sizeBytes":$sizeBytes,"flavor":"$flavor","minSupportedVersionCode":$minSupportedVersionCode,"notes":"$notes","killSwitch":$killSwitchVal,"rolloutPercent":$rolloutPercent}"""
        val payloadB64 = Base64.encodeToString(
            payload.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
        val signature = Signature.getInstance(OtaManifestVerifier.SIGNATURE_ALGORITHM).run {
            initSign(privateKey)
            update(payloadB64.toByteArray(Charsets.US_ASCII))
            sign()
        }
        val sigB64 = Base64.encodeToString(
            signature,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
        return "$payloadB64.$sigB64"
    }

    private fun createMockHttpClient(
        responseBody: String,
        responseCode: Int = 200,
        contentType: String = "application/json"
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(responseCode)
                    .message("OK")
                    .body(responseBody.toResponseBody(contentType.toMediaType()))
                    .build()
            }
            .build()
    }

    @Test
    fun testCheckUpdate_insecureHttpUrlRejectedWithSecurityException() = runTest {
        val result = appUpdateManager.checkUpdate("http://insecure.mapons.github.io/calmaPhone/manifest")
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(SecurityException::class.java)
        assertThat(result.exceptionOrNull()?.message).contains("Insecure HTTP protocol is forbidden")
    }

    @Test
    fun testCheckUpdate_unsignedManifestRejectedWithSecurityException() = runTest {
        val rawJson = """{"seq":1,"versionCode":999,"versionName":"9.9.9","apkUrl":"https://example.com/app.apk"}"""
        val mockClient = createMockHttpClient(rawJson)
        val manager = createManager(targetClient = mockClient)

        val result = manager.checkUpdate("https://updates.example.com/manifest")
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(SecurityException::class.java)
        assertThat(result.exceptionOrNull()?.message).contains("OTA manifest verification failed")
    }

    @Test
    fun testCheckUpdate_invalidSignatureRejectedWithSecurityException() = runTest {
        val foreignKeyPair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val signedToken = issueSignedManifest(privateKey = foreignKeyPair.private)
        val mockClient = createMockHttpClient(signedToken)
        val manager = createManager(targetClient = mockClient)

        val result = manager.checkUpdate("https://updates.example.com/manifest")
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(SecurityException::class.java)
        assertThat(result.exceptionOrNull()?.message).contains("OTA manifest verification failed")
    }

    @Test
    fun testCheckUpdate_manifestSeqReplayRejectedWithSecurityException() = runTest {
        settingsStore.set(SettingsCatalog.OTA_LAST_MANIFEST_SEQ, 50L)
        val signedToken = issueSignedManifest(seq = 50L)
        val mockClient = createMockHttpClient(signedToken)
        val manager = createManager(targetClient = mockClient)

        val result = manager.checkUpdate("https://updates.example.com/manifest")
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(SecurityException::class.java)
        assertThat(result.exceptionOrNull()?.message).contains("Manifest sequence replay rejected: received seq 50, expected > 50")
    }

    @Test
    fun testCheckUpdate_manifestKillSwitchActiveReturnsNull() = runTest {
        val signedToken = issueSignedManifest(seq = 10L, killSwitch = true)
        val mockClient = createMockHttpClient(signedToken)
        val manager = createManager(targetClient = mockClient)

        val result = manager.checkUpdate("https://updates.example.com/manifest")
        assertThat(result.isSuccess).isTrue()
        assertThat(result.getOrNull()).isNull()
    }

    @Test
    fun testCheckUpdate_manifestWrongFlavorRejectedWithSecurityException() = runTest {
        val signedToken = issueSignedManifest(flavor = "play")
        val mockClient = createMockHttpClient(signedToken)
        val manager = createManager(targetClient = mockClient)

        val result = manager.checkUpdate("https://updates.example.com/manifest")
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(SecurityException::class.java)
    }

    @Test
    fun testCheckUpdate_validNewerUpdateReturnsUpdateInfo() = runTest {
        val signedToken = issueSignedManifest(
            seq = 100L,
            versionCode = 9999,
            versionName = "99.9.9",
            apkUrl = "https://example.com/app.apk",
            apkSha256 = "d23ec4ca219e3f7deaf35e632548246e3569dfa90efb3bfd487d0f9761591304",
            flavor = "deviceOwner",
            notes = "Test update"
        )
        val mockClient = createMockHttpClient(signedToken)
        val manager = createManager(targetClient = mockClient)

        val result = manager.checkUpdate("https://updates.example.com/manifest")
        assertThat(result.isSuccess).isTrue()
        val update = result.getOrNull()
        assertThat(update).isNotNull()
        assertThat(update?.versionCode).isEqualTo(9999)
        assertThat(update?.versionName).isEqualTo("99.9.9")
        assertThat(update?.apkSha256).isEqualTo("d23ec4ca219e3f7deaf35e632548246e3569dfa90efb3bfd487d0f9761591304")
        assertThat(update?.flavor).isEqualTo("deviceOwner")
    }

    @Test
    fun testSetOtaManifestUrl_rejectsInsecureHttp() = runTest {
        val result = appUpdateManager.setOtaManifestUrl("http://insecure.example.com/manifest")
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun testSetOtaManifestUrl_acceptsHttpsAndPersists() = runTest {
        val url = "https://custom.updates.com/ota.json"
        val result = appUpdateManager.setOtaManifestUrl(url)
        assertThat(result.isSuccess).isTrue()
        assertThat(appUpdateManager.getOtaManifestUrl()).isEqualTo(url)
    }

    @Test
    fun testSetOtaManifestUrl_emptyStringResetsToDefault() = runTest {
        appUpdateManager.setOtaManifestUrl("https://temp.com")
        val resetResult = appUpdateManager.setOtaManifestUrl("")
        assertThat(resetResult.isSuccess).isTrue()
        assertThat(appUpdateManager.getOtaManifestUrl()).isEqualTo(AppUpdateManager.DEFAULT_OTA_URL)
    }

    @Test
    fun testCalculateFileSha256_computesAccurateHash() {
        val file = File.createTempFile("sha_test", ".txt")
        file.writeText("Calma Launcher OTA")
        val expected = "d23ec4ca219e3f7deaf35e632548246e3569dfa90efb3bfd487d0f9761591304"
        val actual = AppUpdateManager.calculateFileSha256(file)
        assertThat(actual).isEqualTo(expected)
        file.delete()
    }

    @Test
    fun testDownloadAndInstallApk_hashMismatchRejectedWithSecurityException() = runTest {
        val dummyApkBytes = "PK\u0003\u0004not-a-real-apk-content"
        val mockClient = createMockHttpClient(dummyApkBytes, contentType = "application/vnd.android.package-archive")
        val manager = createManager(targetClient = mockClient)

        val update = UpdateInfo(
            versionCode = 999,
            versionName = "9.9.9",
            apkUrl = "https://example.com/app.apk",
            releaseNotes = "Notes",
            apkSha256 = "0000000000000000000000000000000000000000000000000000000000000000"
        )

        val result = manager.downloadAndInstallApk(update) {}

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(SecurityException::class.java)
        assertThat(result.exceptionOrNull()?.message).contains("Downloaded APK hash mismatch")
    }

    @Test
    fun testValidateDownloadedApk_wrongFlavorMetadataRejectedWithSecurityException() {
        val apkFile = File.createTempFile("play_flavor", ".apk")
        apkFile.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04) + ByteArray(64))

        val mockPm = mockk<PackageManager>()
        val packageInfo = PackageInfo().apply {
            packageName = context.packageName
            applicationInfo = ApplicationInfo().apply {
                metaData = Bundle().apply {
                    putString("org.calmaphone.app.distribution", "play")
                }
            }
        }
        every { mockPm.getPackageArchiveInfo(apkFile.absolutePath, any<Int>()) } returns packageInfo

        val contextWrapper = object : ContextWrapper(context) {
            override fun getPackageManager(): PackageManager = mockPm
        }

        val manager = createManager(targetContext = contextWrapper)
        val result = manager.validateDownloadedApk(apkFile)

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(SecurityException::class.java)
        assertThat(result.exceptionOrNull()?.message).contains("invalid distribution flavor: 'play'")
        apkFile.delete()
    }

    @Test
    fun testValidateDownloadedApk_missingFlavorMetadataRejectedWithSecurityException() {
        val apkFile = File.createTempFile("no_flavor", ".apk")
        apkFile.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04) + ByteArray(64))

        val mockPm = mockk<PackageManager>()
        val packageInfo = PackageInfo().apply {
            packageName = context.packageName
            applicationInfo = ApplicationInfo().apply {
                metaData = Bundle()
            }
        }
        every { mockPm.getPackageArchiveInfo(apkFile.absolutePath, any<Int>()) } returns packageInfo

        val contextWrapper = object : ContextWrapper(context) {
            override fun getPackageManager(): PackageManager = mockPm
        }

        val manager = createManager(targetContext = contextWrapper)
        val result = manager.validateDownloadedApk(apkFile)

        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isInstanceOf(SecurityException::class.java)
        assertThat(result.exceptionOrNull()?.message).contains("invalid distribution flavor: 'null'")
        apkFile.delete()
    }

    @Test
    fun testValidateSignatureMatches_rotatedLineageAcceptedViaLineageCallback() {
        val apk = File.createTempFile("rotated", ".apk")
        val result = appUpdateManager.validateSignatureMatches(
            apkFile = apk,
            readInstalledSignatures = { setOf("OldCertHash") },
            readDownloadedSignatures = { setOf("NewRotatedCertHash") },
            checkCertificateLineage = { true }
        )
        assertThat(result.isSuccess).isTrue()
        apk.delete()
    }

    @Test
    fun testValidateSignatureMatches_differentCertificatesWithoutLineageRefused() {
        val apk = File.createTempFile("mismatched", ".apk")
        val result = appUpdateManager.validateSignatureMatches(
            apkFile = apk,
            readInstalledSignatures = { setOf("CertA") },
            readDownloadedSignatures = { setOf("CertB") },
            checkCertificateLineage = { false }
        )
        assertThat(result.isFailure).isTrue()
        apk.delete()
    }

    @Test
    fun testIsDeviceInRollout_deterministicAndConsistent() {
        // Rollout boundaries
        assertThat(AppUpdateManager.isDeviceInRollout("any-device", 0)).isFalse()
        assertThat(AppUpdateManager.isDeviceInRollout("any-device", 100)).isTrue()

        // Determinism: same device yields same result
        val devA = "device-alpha"
        val devB = "device-beta"
        val bucketA = Math.floorMod(devA.hashCode(), 100)
        val bucketB = Math.floorMod(devB.hashCode(), 100)

        assertThat(AppUpdateManager.isDeviceInRollout(devA, bucketA + 1)).isTrue()
        assertThat(AppUpdateManager.isDeviceInRollout(devA, bucketA)).isFalse()

        assertThat(AppUpdateManager.isDeviceInRollout(devB, bucketB + 1)).isTrue()
        assertThat(AppUpdateManager.isDeviceInRollout(devB, bucketB)).isFalse()
    }

    @Test
    fun testCheckUpdate_stagedRollout_skipsWhenDeviceNotInBucket() = runTest {
        // Find device id where hash % 100 >= 10
        val outOfBucketDevice = "device-out-of-bucket"
        val bucket = Math.floorMod(outOfBucketDevice.hashCode(), 100)
        val rolloutPercent = if (bucket > 0) bucket else 1

        val token = issueSignedManifest(
            seq = 10L,
            versionCode = 9999,
            versionName = "99.9.9",
            rolloutPercent = rolloutPercent
        )
        val mockClient = createMockHttpClient(token)
        val manager = createManager(
            targetClient = mockClient,
            deviceIdProvider = { outOfBucketDevice }
        )

        // force = false: respects rolloutPercent
        val result = manager.checkUpdate("https://updates.example.com/manifest", force = false)
        assertThat(result.isSuccess).isTrue()
        assertThat(result.getOrNull()).isNull()
    }

    @Test
    fun testCheckUpdate_stagedRollout_includedWhenInBucket() = runTest {
        val inBucketDevice = "device-in-bucket"
        val bucket = Math.floorMod(inBucketDevice.hashCode(), 100)
        val rolloutPercent = (bucket + 1).coerceAtMost(100)

        val token = issueSignedManifest(
            seq = 10L,
            versionCode = 9999,
            versionName = "99.9.9",
            rolloutPercent = rolloutPercent
        )
        val mockClient = createMockHttpClient(token)
        val manager = createManager(
            targetClient = mockClient,
            deviceIdProvider = { inBucketDevice }
        )

        val result = manager.checkUpdate("https://updates.example.com/manifest", force = false)
        assertThat(result.isSuccess).isTrue()
        assertThat(result.getOrNull()).isNotNull()
        assertThat(result.getOrNull()?.versionCode).isEqualTo(9999)
    }

    @Test
    fun testCheckUpdate_stagedRollout_bypassedWhenForceIsTrue() = runTest {
        val outOfBucketDevice = "device-out-of-bucket"
        val bucket = Math.floorMod(outOfBucketDevice.hashCode(), 100)
        val rolloutPercent = if (bucket > 0) bucket else 1

        val token = issueSignedManifest(
            seq = 10L,
            versionCode = 9999,
            versionName = "99.9.9",
            rolloutPercent = rolloutPercent
        )
        val mockClient = createMockHttpClient(token)
        val manager = createManager(
            targetClient = mockClient,
            deviceIdProvider = { outOfBucketDevice }
        )

        // force = true (e.g. manual admin override) bypasses staged rollout
        val result = manager.checkUpdate("https://updates.example.com/manifest", force = true)
        assertThat(result.isSuccess).isTrue()
        assertThat(result.getOrNull()).isNotNull()
        assertThat(result.getOrNull()?.versionCode).isEqualTo(9999)
    }

    @Test
    fun testCheckUpdate_killSwitchVersionCode_stopsOfferingVersion() = runTest {
        val token = issueSignedManifest(
            seq = 10L,
            versionCode = 9999,
            versionName = "99.9.9",
            killSwitchVersionCode = 9999
        )
        val mockClient = createMockHttpClient(token)
        val manager = createManager(targetClient = mockClient)

        val result = manager.checkUpdate("https://updates.example.com/manifest")
        assertThat(result.isSuccess).isTrue()
        assertThat(result.getOrNull()).isNull()
    }

    @Test
    fun testDownloadAndInstallApk_resumesPartialDownload() = runTest {
        val fullData = "Complete APK binary payload for Calma Launcher test"
        val halfLength = fullData.length / 2
        val part1 = fullData.substring(0, halfLength)
        val part2 = fullData.substring(halfLength)

        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val sha256Hex = digest.digest(fullData.toByteArray()).joinToString("") { "%02x".format(it) }

        // Pre-stage part file in ota dir
        val otaDir = File(context.filesDir, "ota").apply { mkdirs() }
        val partFile = File(otaDir, "calmaphone_v9.9.9.apk.part")
        partFile.writeText(part1)

        var rangeHeaderSeen = false
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val range = req.header("Range")
                if (range != null && range.startsWith("bytes=$halfLength-")) {
                    rangeHeaderSeen = true
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(206)
                        .message("Partial Content")
                        .addHeader("Content-Range", "bytes $halfLength-${fullData.length - 1}/${fullData.length}")
                        .body(part2.toResponseBody("application/vnd.android.package-archive".toMediaType()))
                        .build()
                } else {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(fullData.toResponseBody("application/vnd.android.package-archive".toMediaType()))
                        .build()
                }
            }
            .build()

        val mockInstaller = mockk<SilentInstaller>(relaxed = true)
        io.mockk.coEvery { mockInstaller.installApk(any()) } returns Result.success(Unit)

        val manager = createManager(
            silentInstaller = mockInstaller,
            targetClient = mockClient
        )

        val update = UpdateInfo(
            versionCode = 999,
            versionName = "9.9.9",
            apkUrl = "https://example.com/app.apk",
            releaseNotes = "Notes",
            apkSha256 = sha256Hex,
            sizeBytes = fullData.length.toLong()
        )

        // Inject valid validation
        val result = manager.downloadAndInstallApk(update) {}

        assertThat(rangeHeaderSeen).isTrue()
        // Final verification
        assertThat(partFile.exists()).isFalse()
    }
}
