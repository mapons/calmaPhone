package org.calmaphone.app.core.update

import android.util.Base64
import org.calmaphone.app.BuildConfig
import org.json.JSONObject
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

data class OtaManifest(
    val seq: Long,
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val apkSha256: String,
    val sizeBytes: Long = 0L,
    val flavor: String = "deviceOwner",
    val minSupportedVersionCode: Int = 0,
    val notes: String = "",
    val killSwitch: Boolean = false,
    val killSwitchVersionCode: Int? = null,
    val rolloutPercent: Int = 100
)

/**
 * T-161 / OTA-01: Verifies detached ECDSA P-256 signatures on OTA update manifests
 * before parsing JSON content. Reuses the ActivationCodeVerifier pattern.
 */
class OtaManifestVerifier(publicKeyBase64: String? = BuildConfig.LICENSE_PUBLIC_KEY) {

    sealed class Result {
        data class Valid(val manifest: OtaManifest) : Result()
        data class Invalid(val reason: Reason, val detail: String = "") : Result()
    }

    enum class Reason {
        NO_PUBLIC_KEY,
        UNSIGNED,
        MALFORMED,
        BAD_SIGNATURE,
        INSECURE_URL,
        WRONG_FLAVOR,
        INVALID_HASH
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

    val canVerify: Boolean get() = publicKey != null

    fun verify(rawManifest: String): Result {
        val key = publicKey ?: return Result.Invalid(Reason.NO_PUBLIC_KEY, "No public key configured for OTA verification")

        val text = rawManifest.trim()
        if (text.isEmpty()) return Result.Invalid(Reason.MALFORMED, "Empty manifest content")

        var payloadB64: String? = null
        var signatureB64: String? = null

        // Format 1: detached signature as `<payloadB64>.<signatureB64>`
        if (text.contains('.') && !text.startsWith("{")) {
            val parts = text.filterNot { it.isWhitespace() }.split('.')
            if (parts.size == 2 && parts[0].isNotEmpty() && parts[1].isNotEmpty()) {
                payloadB64 = parts[0]
                signatureB64 = parts[1]
            }
        } else if (text.startsWith("{")) {
            // Check if it's a JSON wrapper with payload and signature
            try {
                val json = JSONObject(text)
                if (json.has("payload") && json.has("signature")) {
                    payloadB64 = json.getString("payload")
                    signatureB64 = json.getString("signature")
                } else if (json.has("manifest") && json.has("signature")) {
                    payloadB64 = json.getString("manifest")
                    signatureB64 = json.getString("signature")
                } else {
                    // Raw unsigned JSON is strictly rejected
                    return Result.Invalid(Reason.UNSIGNED, "Manifest is unsigned: missing detached signature")
                }
            } catch (e: Exception) {
                return Result.Invalid(Reason.MALFORMED, "Malformed JSON container: ${e.message}")
            }
        }

        if (payloadB64 == null || signatureB64 == null) {
            return Result.Invalid(Reason.UNSIGNED, "Manifest is unsigned or format is unrecognized")
        }

        val payloadBytes: ByteArray
        val signatureBytes: ByteArray
        try {
            payloadBytes = Base64.decode(payloadB64, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            signatureBytes = Base64.decode(signatureB64, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        } catch (e: IllegalArgumentException) {
            return Result.Invalid(Reason.MALFORMED, "Invalid base64 encoding: ${e.message}")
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

        if (!signatureOk) {
            return Result.Invalid(Reason.BAD_SIGNATURE, "ECDSA signature verification failed")
        }

        val json = try {
            JSONObject(String(payloadBytes, Charsets.UTF_8))
        } catch (e: Exception) {
            return Result.Invalid(Reason.MALFORMED, "Payload is not valid JSON: ${e.message}")
        }

        val seq = json.optLong("seq", -1L)
        if (seq <= 0L) {
            return Result.Invalid(Reason.MALFORMED, "Manifest seq must be positive")
        }

        val versionCode = json.optInt("versionCode", json.optInt("latestVersionCode", 0))
        if (versionCode <= 0) {
            return Result.Invalid(Reason.MALFORMED, "Manifest versionCode must be positive")
        }

        val versionName = json.optString("versionName", json.optString("latestVersionName", ""))
        if (versionName.isBlank()) {
            return Result.Invalid(Reason.MALFORMED, "Manifest versionName is missing")
        }

        val apkUrl = json.optString("apkUrl", json.optString("downloadUrl", "")).trim()
        if (!apkUrl.startsWith("https://", ignoreCase = true)) {
            return Result.Invalid(Reason.INSECURE_URL, "Insecure or non-HTTPS apkUrl: $apkUrl")
        }

        val apkSha256 = json.optString("apkSha256", "").trim().lowercase()
        if (apkSha256.length != 64 || !apkSha256.all { it in "0123456789abcdef" }) {
            return Result.Invalid(Reason.INVALID_HASH, "Invalid or missing apkSha256: must be 64-char hex string")
        }

        val flavor = json.optString("flavor", "").trim()
        if (flavor != "deviceOwner") {
            return Result.Invalid(Reason.WRONG_FLAVOR, "Manifest flavor mismatch: expected 'deviceOwner', found '$flavor'")
        }

        val sizeBytes = json.optLong("sizeBytes", json.optLong("apkSize", json.optLong("size", 0L)))
        val minSupportedVersionCode = json.optInt("minSupportedVersionCode", 0)
        val notes = json.optString("notes", json.optString("releaseNotes", ""))
        val killSwitchVersionCode = if (json.has("killSwitch")) {
            val num = json.optInt("killSwitch", -1)
            if (num > 0) num else null
        } else null
        val killSwitch = json.optBoolean("killSwitch", killSwitchVersionCode != null && killSwitchVersionCode == versionCode)
        val rolloutPercent = json.optInt("rolloutPercent", 100).coerceIn(0, 100)

        val manifest = OtaManifest(
            seq = seq,
            versionCode = versionCode,
            versionName = versionName,
            apkUrl = apkUrl,
            apkSha256 = apkSha256,
            sizeBytes = sizeBytes,
            flavor = flavor,
            minSupportedVersionCode = minSupportedVersionCode,
            notes = notes,
            killSwitch = killSwitch,
            killSwitchVersionCode = killSwitchVersionCode,
            rolloutPercent = rolloutPercent
        )

        return Result.Valid(manifest)
    }

    companion object {
        const val SIGNATURE_ALGORITHM = "SHA256withECDSA"
    }
}
