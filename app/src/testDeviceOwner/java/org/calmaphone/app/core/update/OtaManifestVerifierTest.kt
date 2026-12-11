package org.calmaphone.app.core.update

import android.util.Base64
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OtaManifestVerifierTest {

    private lateinit var keyPair: KeyPair
    private lateinit var verifier: OtaManifestVerifier

    @Before
    fun setUp() {
        keyPair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()

        val publicKeyB64 = Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)
        verifier = OtaManifestVerifier(publicKeyB64)
    }

    private fun issueManifest(
        privateKey: PrivateKey = keyPair.private,
        seq: Long = 1L,
        versionCode: Int = 100,
        versionName: String = "1.0.0",
        apkUrl: String = "https://mapons.github.io/calmaPhone/app.apk",
        apkSha256: String = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
        sizeBytes: Long = 25000000L,
        flavor: String = "deviceOwner",
        minSupportedVersionCode: Int = 0,
        notes: String = "Test release notes",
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

    @Test
    fun testValidSignedManifest_isAccepted() {
        val token = issueManifest(
            seq = 42,
            versionCode = 105,
            versionName = "1.0.5",
            apkUrl = "https://example.com/calma.apk",
            apkSha256 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            sizeBytes = 12345678L,
            flavor = "deviceOwner",
            notes = "Performance improvements",
            killSwitch = false
        )

        val result = verifier.verify(token)

        assertThat(result).isInstanceOf(OtaManifestVerifier.Result.Valid::class.java)
        val manifest = (result as OtaManifestVerifier.Result.Valid).manifest
        assertThat(manifest.seq).isEqualTo(42L)
        assertThat(manifest.versionCode).isEqualTo(105)
        assertThat(manifest.versionName).isEqualTo("1.0.5")
        assertThat(manifest.apkUrl).isEqualTo("https://example.com/calma.apk")
        assertThat(manifest.apkSha256).isEqualTo("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef")
        assertThat(manifest.sizeBytes).isEqualTo(12345678L)
        assertThat(manifest.flavor).isEqualTo("deviceOwner")
        assertThat(manifest.notes).isEqualTo("Performance improvements")
        assertThat(manifest.killSwitch).isFalse()
    }

    @Test
    fun testValidSignedManifest_inJsonContainer_isAccepted() {
        val token = issueManifest(seq = 5)
        val parts = token.split(".")
        val container = """{"payload":"${parts[0]}","signature":"${parts[1]}"}"""

        val result = verifier.verify(container)

        assertThat(result).isInstanceOf(OtaManifestVerifier.Result.Valid::class.java)
        val manifest = (result as OtaManifestVerifier.Result.Valid).manifest
        assertThat(manifest.seq).isEqualTo(5L)
    }

    @Test
    fun testUnsignedRawJson_isRejected() {
        val rawJson = """{"seq":1,"versionCode":100,"versionName":"1.0.0","apkUrl":"https://example.com/app.apk","apkSha256":"e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855","flavor":"deviceOwner"}"""

        val result = verifier.verify(rawJson)

        assertThat(result).isInstanceOf(OtaManifestVerifier.Result.Invalid::class.java)
        val invalid = result as OtaManifestVerifier.Result.Invalid
        assertThat(invalid.reason).isEqualTo(OtaManifestVerifier.Reason.UNSIGNED)
    }

    @Test
    fun testTamperedPayload_isRejectedWithBadSignature() {
        val token = issueManifest(seq = 1)
        val parts = token.split(".")
        // Tamper with payload by changing base64 string
        val tamperedPayload = parts[0] + "AA"
        val tamperedToken = "$tamperedPayload.${parts[1]}"

        val result = verifier.verify(tamperedToken)

        assertThat(result).isInstanceOf(OtaManifestVerifier.Result.Invalid::class.java)
        val invalid = result as OtaManifestVerifier.Result.Invalid
        assertThat(invalid.reason).isAnyOf(
            OtaManifestVerifier.Reason.BAD_SIGNATURE,
            OtaManifestVerifier.Reason.MALFORMED
        )
    }

    @Test
    fun testSignatureFromDifferentKey_isRejected() {
        val foreignKeyPair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()

        val token = issueManifest(privateKey = foreignKeyPair.private)

        val result = verifier.verify(token)

        assertThat(result).isInstanceOf(OtaManifestVerifier.Result.Invalid::class.java)
        val invalid = result as OtaManifestVerifier.Result.Invalid
        assertThat(invalid.reason).isEqualTo(OtaManifestVerifier.Reason.BAD_SIGNATURE)
    }

    @Test
    fun testInsecureHttpApkUrl_isRejected() {
        val token = issueManifest(apkUrl = "http://mapons.github.io/calmaPhone/app.apk")

        val result = verifier.verify(token)

        assertThat(result).isInstanceOf(OtaManifestVerifier.Result.Invalid::class.java)
        val invalid = result as OtaManifestVerifier.Result.Invalid
        assertThat(invalid.reason).isEqualTo(OtaManifestVerifier.Reason.INSECURE_URL)
    }

    @Test
    fun testWrongFlavor_isRejected() {
        val token = issueManifest(flavor = "play")

        val result = verifier.verify(token)

        assertThat(result).isInstanceOf(OtaManifestVerifier.Result.Invalid::class.java)
        val invalid = result as OtaManifestVerifier.Result.Invalid
        assertThat(invalid.reason).isEqualTo(OtaManifestVerifier.Reason.WRONG_FLAVOR)
    }

    @Test
    fun testInvalidSha256Length_isRejected() {
        val token = issueManifest(apkSha256 = "tooshort")

        val result = verifier.verify(token)

        assertThat(result).isInstanceOf(OtaManifestVerifier.Result.Invalid::class.java)
        val invalid = result as OtaManifestVerifier.Result.Invalid
        assertThat(invalid.reason).isEqualTo(OtaManifestVerifier.Reason.INVALID_HASH)
    }

    @Test
    fun testInvalidSha256NonHex_isRejected() {
        val nonHex = "g".repeat(64)
        val token = issueManifest(apkSha256 = nonHex)

        val result = verifier.verify(token)

        assertThat(result).isInstanceOf(OtaManifestVerifier.Result.Invalid::class.java)
        val invalid = result as OtaManifestVerifier.Result.Invalid
        assertThat(invalid.reason).isEqualTo(OtaManifestVerifier.Reason.INVALID_HASH)
    }

    @Test
    fun testNonPositiveSeq_isRejected() {
        val token = issueManifest(seq = 0L)

        val result = verifier.verify(token)

        assertThat(result).isInstanceOf(OtaManifestVerifier.Result.Invalid::class.java)
        val invalid = result as OtaManifestVerifier.Result.Invalid
        assertThat(invalid.reason).isEqualTo(OtaManifestVerifier.Reason.MALFORMED)
    }

    @Test
    fun testEmptyManifest_isRejected() {
        val result = verifier.verify("   ")

        assertThat(result).isInstanceOf(OtaManifestVerifier.Result.Invalid::class.java)
        val invalid = result as OtaManifestVerifier.Result.Invalid
        assertThat(invalid.reason).isEqualTo(OtaManifestVerifier.Reason.MALFORMED)
    }

    @Test
    fun testVerifierWithNoPublicKey_rejectsWithNoPublicKey() {
        val unkeyedVerifier = OtaManifestVerifier(null)
        val token = issueManifest()

        val result = unkeyedVerifier.verify(token)

        assertThat(result).isInstanceOf(OtaManifestVerifier.Result.Invalid::class.java)
        val invalid = result as OtaManifestVerifier.Result.Invalid
        assertThat(invalid.reason).isEqualTo(OtaManifestVerifier.Reason.NO_PUBLIC_KEY)
    }

    @Test
    fun testManifestWithRolloutPercent_parsesCorrectly() {
        val token = issueManifest(rolloutPercent = 25)
        val result = verifier.verify(token)

        assertThat(result).isInstanceOf(OtaManifestVerifier.Result.Valid::class.java)
        val manifest = (result as OtaManifestVerifier.Result.Valid).manifest
        assertThat(manifest.rolloutPercent).isEqualTo(25)
    }

    @Test
    fun testManifestWithKillSwitchVersionCode_parsesCorrectly() {
        val token = issueManifest(versionCode = 105, killSwitchVersionCode = 105)
        val result = verifier.verify(token)

        assertThat(result).isInstanceOf(OtaManifestVerifier.Result.Valid::class.java)
        val manifest = (result as OtaManifestVerifier.Result.Valid).manifest
        assertThat(manifest.killSwitch).isTrue()
        assertThat(manifest.killSwitchVersionCode).isEqualTo(105)
    }
}
