package org.calmaphone.app.core.licensing

import android.util.Base64
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * Issues activation codes in tests, the way `tools/licensing/sign_activation_code.sh` does.
 *
 * Kept deliberately independent of the production verifier: it builds the payload and signs it
 * with `java.security`, so a test that passes proves the verifier reads what an issuer writes.
 */
object TestLicenseIssuer {

    fun newKeyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    /** The public key as the app embeds it: base64 of the X.509 SubjectPublicKeyInfo. */
    fun publicKeyBase64(keyPair: KeyPair): String = Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)

    fun issue(
        privateKey: PrivateKey,
        device: String = ActivationCodeVerifier.ANY_DEVICE,
        expiresAtSeconds: Long = 0L,
        serial: String = "TEST",
        version: Int = ActivationCodeVerifier.SUPPORTED_VERSION,
        tier: String = ActivationCodeVerifier.TIER_PREMIUM
    ): String {
        val payload = """{"v":$version,"tier":"$tier","dev":"$device","exp":$expiresAtSeconds,"sn":"$serial"}"""
        val payloadB64 = base64Url(payload.toByteArray(Charsets.UTF_8))
        val signature = Signature.getInstance(ActivationCodeVerifier.SIGNATURE_ALGORITHM).run {
            initSign(privateKey)
            update(payloadB64.toByteArray(Charsets.US_ASCII))
            sign()
        }
        return "$payloadB64.${base64Url(signature)}"
    }

    private fun base64Url(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
}
