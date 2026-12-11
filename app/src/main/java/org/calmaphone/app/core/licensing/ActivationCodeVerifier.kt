package org.calmaphone.app.core.licensing

import android.util.Base64
import org.calmaphone.app.core.licensing.model.ActivationGrant
import org.json.JSONObject
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * Verifies activation codes offline, against the issuer's public key.
 *
 * A code is `<payload>.<signature>`, both base64url without padding. The payload is a JSON
 * document and the signature is SHA256withECDSA (P-256) over the payload's base64url text, so
 * there is no canonical-JSON question: what was signed is exactly what travels.
 *
 * Payload fields:
 * - `v`    schema version, must be [SUPPORTED_VERSION]
 * - `tier` must be `PREMIUM`; reserved for future tiers
 * - `dev`  the device this code is for, or `*` for a code that works on any device
 * - `exp`  expiry as epoch seconds, or 0 for an open-ended code
 * - `sn`   the issuer's serial (an order number)
 *
 * The private key never ships in the app: only `tools/licensing/` has it. An app with no public
 * key configured (`LICENSE_PUBLIC_KEY` absent from `local.properties`) rejects every code rather
 * than accepting any, because a build that cannot verify must not pretend it can.
 *
 * T-192 / SEC-09: [revokedSerials] is the leaked-code kill switch. Serials listed there (shipped
 * in app updates, see [CodeRevocationList]) are rejected even when the signature still verifies.
 * Stored codes are re-verified on every entitlement evaluation, so a revocation takes effect with
 * the update that carries it. It only ever affects code-based grants: Play purchases never pass
 * through this class.
 */
class ActivationCodeVerifier(
    publicKeyBase64: String?,
    private val revokedSerials: Set<String> = emptySet()
) {

    sealed class Result {
        data class Valid(val grant: ActivationGrant) : Result()
        data class Invalid(val reason: Reason) : Result()
    }

    enum class Reason {
        /** This build has no issuer key, so no code can ever be accepted. */
        NO_PUBLIC_KEY,
        MALFORMED,
        BAD_SIGNATURE,
        UNSUPPORTED_VERSION,
        /** Issued to a different device. */
        WRONG_DEVICE,
        EXPIRED,
        /** The issuer revoked this code's serial (leaked or refunded); signed but no longer honored. */
        REVOKED
    }

    private val publicKey: PublicKey? = publicKeyBase64
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let { encoded ->
            try {
                val der = Base64.decode(encoded, Base64.DEFAULT)
                KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(der))
            } catch (e: Exception) {
                null
            }
        }

    /** True when this build carries an issuer key and can therefore accept codes at all. */
    val canVerify: Boolean get() = publicKey != null

    /**
     * @param rawCode what the caregiver typed or pasted; surrounding whitespace and line breaks
     *   are forgiven, since codes travel by SMS and email.
     * @param deviceId this device's identity, compared against the code's `dev` field.
     * @param now epoch millis, for the expiry check.
     */
    fun verify(rawCode: String, deviceId: String, now: Long): Result {
        val key = publicKey ?: return Result.Invalid(Reason.NO_PUBLIC_KEY)

        val code = rawCode.filterNot { it.isWhitespace() }
        val parts = code.split('.')
        if (parts.size != 2 || parts.any { it.isEmpty() }) return Result.Invalid(Reason.MALFORMED)
        val (payloadB64, signatureB64) = parts

        val payloadBytes: ByteArray
        val signatureBytes: ByteArray
        try {
            payloadBytes = Base64.decode(payloadB64, URL_SAFE_NO_PADDING)
            signatureBytes = Base64.decode(signatureB64, URL_SAFE_NO_PADDING)
        } catch (e: IllegalArgumentException) {
            return Result.Invalid(Reason.MALFORMED)
        }

        val signatureOk = try {
            Signature.getInstance(SIGNATURE_ALGORITHM).run {
                initVerify(key)
                update(payloadB64.toByteArray(Charsets.US_ASCII))
                verify(signatureBytes)
            }
        } catch (e: Exception) {
            false
        }
        if (!signatureOk) return Result.Invalid(Reason.BAD_SIGNATURE)

        val payload = try {
            JSONObject(String(payloadBytes, Charsets.UTF_8))
        } catch (e: Exception) {
            return Result.Invalid(Reason.MALFORMED)
        }

        if (payload.optInt("v", -1) != SUPPORTED_VERSION) return Result.Invalid(Reason.UNSUPPORTED_VERSION)
        if (payload.optString("tier") != TIER_PREMIUM) return Result.Invalid(Reason.UNSUPPORTED_VERSION)

        val serial = payload.optString("sn", "")
        if (serial.isNotEmpty() && serial in revokedSerials) return Result.Invalid(Reason.REVOKED)

        // SEC-09 fail-closed: DeviceIdentity.UNKNOWN is the shared fallback of every device whose
        // ANDROID_ID lookup failed, so a device-bound code must never match it -- otherwise one
        // code issued against the fallback would unlock all such devices at once.
        val boundDevice = payload.optString("dev", ANY_DEVICE).takeIf { it != ANY_DEVICE }
        if (boundDevice != null && (deviceId == DeviceIdentity.UNKNOWN || boundDevice != deviceId)) {
            return Result.Invalid(Reason.WRONG_DEVICE)
        }

        val expSeconds = payload.optLong("exp", 0L)
        val expiresAt = if (expSeconds > 0L) expSeconds * 1000L else null
        if (expiresAt != null && now >= expiresAt) return Result.Invalid(Reason.EXPIRED)

        return Result.Valid(
            ActivationGrant(
                serial = serial,
                expiresAt = expiresAt,
                boundDeviceId = boundDevice
            )
        )
    }

    companion object {
        const val SUPPORTED_VERSION = 1
        const val TIER_PREMIUM = "PREMIUM"
        const val ANY_DEVICE = "*"
        const val SIGNATURE_ALGORITHM = "SHA256withECDSA"

        private const val URL_SAFE_NO_PADDING = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
    }
}
