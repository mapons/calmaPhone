package org.calmaphone.app.core.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.util.Log
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val releaseNotes: String,
    val sizeBytes: Long = 0L,
    val seq: Long = 0L,
    val apkSha256: String = "",
    val flavor: String = "deviceOwner",
    val minSupportedVersionCode: Int = 0,
    val killSwitch: Boolean = false,
    val killSwitchVersionCode: Int? = null,
    val rolloutPercent: Int = 100
)

class AppUpdateManager(
    private val context: Context,
    private val silentInstaller: SilentInstaller = SilentInstaller(context),
    private val settingsStore: SettingsStore = SettingsStore(context),
    private val otaManifestVerifier: OtaManifestVerifier = OtaManifestVerifier(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val client: OkHttpClient = createDefaultOkHttpClient(),
    private val deviceIdProvider: () -> String = { org.calmaphone.app.core.licensing.DeviceIdentity.of(context) }
) {

    fun getOtaManifestUrl(): String {
        val configured = settingsStore.now(SettingsCatalog.OTA_MANIFEST_URL)?.trim()
        return if (!configured.isNullOrBlank()) configured else DEFAULT_OTA_URL
    }

    suspend fun setOtaManifestUrl(url: String): Result<Unit> {
        val trimmed = url.trim()
        if (trimmed.isNotBlank() && !trimmed.startsWith("https://", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("OTA update URL must use HTTPS"))
        }
        settingsStore.set(SettingsCatalog.OTA_MANIFEST_URL, trimmed)
        return Result.success(Unit)
    }

    fun getCurrentVersionCode(): Int {
        return try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode
            }
        } catch (e: Exception) {
            1
        }
    }

    fun getCurrentVersionName(): String {
        return try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            pInfo.versionName ?: "1.0.0"
        } catch (e: Exception) {
            "1.0.0"
        }
    }

    fun normalizeGoogleDriveUrl(url: String): String {
        val trimmed = url.trim()
        if (!trimmed.contains("drive.google.com") && !trimmed.contains("drive.usercontent.google.com")) return trimmed

        // Extract file ID from Google Drive link formats
        val fileId = Pattern.compile("/file/d/([a-zA-Z0-9_-]+)").matcher(trimmed).let {
            if (it.find()) it.group(1) else null
        } ?: Pattern.compile("[?&]id=([a-zA-Z0-9_-]+)").matcher(trimmed).let {
            if (it.find()) it.group(1) else null
        } ?: return trimmed

        // Modern direct download endpoint avoiding interstitial pages in most cases
        return "https://drive.usercontent.google.com/download?id=$fileId&export=download&confirm=t"
    }

    /**
     * Executes download request handling Google Drive HTML interstitials:
     * - "Cannot scan for viruses" confirmation page: parses form and retries with confirm parameters.
     * - Login page: file is not public -> throws descriptive error.
     */
    private fun executeDriveAwareRequest(
        url: String,
        headers: Map<String, String> = emptyMap()
    ): okhttp3.Response {
        val reqBuilder = Request.Builder().url(url)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        val response = client.newCall(reqBuilder.build()).execute()
        val contentType = response.header("Content-Type") ?: ""
        if (!contentType.contains("text/html", ignoreCase = true)) {
            return response
        }

        // Drive returned HTML instead of binary APK: diagnose
        val html = try {
            response.peekBody(512 * 1024).string()
        } finally {
            response.close()
        }

        if (html.contains("accounts.google.com") || html.contains("ServiceLogin")) {
            throw Exception(
                "Google Drive file is not public. In Drive: Share -> General access -> 'Anyone with the link'."
            )
        }
        if (html.contains("Quota exceeded", ignoreCase = true) || html.contains("cuota", ignoreCase = true)) {
            throw Exception("Google Drive download quota exceeded for this file. Please try again later.")
        }

        // Confirmation form for large file virus warning
        val action = Regex("action=\"([^\"]+)\"").find(html)?.groupValues?.get(1)
        val hiddenInputs = Regex("<input[^>]+name=\"([^\"]+)\"[^>]*value=\"([^\"]*)\"")
            .findAll(html)
            .associate { it.groupValues[1] to it.groupValues[2] }

        if (action != null && hiddenInputs.containsKey("id")) {
            val retryUrl = buildString {
                append(action.replace("&amp;", "&"))
                append(if (action.contains('?')) '&' else '?')
                append(hiddenInputs.entries.joinToString("&") { (k, v) ->
                    "${java.net.URLEncoder.encode(k, "UTF-8")}=${java.net.URLEncoder.encode(v, "UTF-8")}"
                })
            }
            Log.i(TAG, "Drive interstitial detected; retrying confirmed download: $retryUrl")
            val retryBuilder = Request.Builder().url(retryUrl)
            headers.forEach { (k, v) -> retryBuilder.header(k, v) }
            val retry = client.newCall(retryBuilder.build()).execute()
            val retryType = retry.header("Content-Type") ?: ""
            if (retryType.contains("text/html", ignoreCase = true)) {
                retry.close()
                throw Exception("Google Drive returned HTML instead of the file. Verify link is public.")
            }
            return retry
        }

        throw Exception("Google Drive returned a web page instead of APK. Verify file sharing is set to 'Anyone with the link'.")
    }

    suspend fun checkUpdate(
        rawJsonUrl: String = "",
        force: Boolean = false
    ): Result<UpdateInfo?> = withContext(ioDispatcher) {
        try {
            val urlToUse = when {
                rawJsonUrl.isNotBlank() -> rawJsonUrl.trim()
                else -> getOtaManifestUrl()
            }

            // T-161 / SEC-12: Enforce HTTPS only; reject insecure HTTP
            if (urlToUse.startsWith("http://", ignoreCase = true)) {
                return@withContext Result.failure(
                    SecurityException("Insecure HTTP protocol is forbidden for OTA updates: $urlToUse")
                )
            }

            val directUrl = normalizeGoogleDriveUrl(urlToUse)
            Log.d(TAG, "Checking for updates at: $directUrl")

            val responseBody = executeDriveAwareRequest(directUrl).use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP Error ${response.code}: ${response.message}"))
                }
                response.body?.string() ?: return@withContext Result.failure(Exception("Empty response body"))
            }
            Log.d(TAG, "Update manifest received: $responseBody")

            // T-161 / OTA-01: Verify detached ECDSA signature before parsing JSON
            val verifyResult = otaManifestVerifier.verify(responseBody)
            if (verifyResult is OtaManifestVerifier.Result.Invalid) {
                return@withContext Result.failure(
                    SecurityException("OTA manifest verification failed (${verifyResult.reason}): ${verifyResult.detail}")
                )
            }
            val manifest = (verifyResult as OtaManifestVerifier.Result.Valid).manifest

            // T-161 / OTA-01: Replay protection - seq must be strictly increasing
            val lastSeq = settingsStore.read(SettingsCatalog.OTA_LAST_MANIFEST_SEQ)
            if (manifest.seq <= lastSeq) {
                return@withContext Result.failure(
                    SecurityException("Manifest sequence replay rejected: received seq ${manifest.seq}, expected > $lastSeq")
                )
            }

            // T-161 / T-163 / OTA-08: Kill switch check (manifest killSwitch: versionCode -> that version stops offering itself)
            if (manifest.killSwitch || (manifest.killSwitchVersionCode != null && manifest.killSwitchVersionCode == manifest.versionCode)) {
                Log.w(TAG, "Manifest killSwitch active for versionCode ${manifest.versionCode}")
                return@withContext Result.success(null)
            }

            // T-161 / OTA-02: Manifest flavor check
            if (manifest.flavor != "deviceOwner") {
                return@withContext Result.failure(
                    SecurityException("Manifest flavor mismatch: expected 'deviceOwner', found '${manifest.flavor}'")
                )
            }

            // T-163 / OTA-08: Staged rollout bucketing (hash(DeviceIdentity) % 100 < rolloutPercent)
            if (!force && manifest.rolloutPercent < 100) {
                val deviceId = deviceIdProvider()
                if (!isDeviceInRollout(deviceId, manifest.rolloutPercent)) {
                    Log.i(TAG, "Device $deviceId not in staged rollout (${manifest.rolloutPercent}%). Skipping update.")
                    return@withContext Result.success(null)
                }
            }

            val info = UpdateInfo(
                versionCode = manifest.versionCode,
                versionName = manifest.versionName,
                apkUrl = normalizeGoogleDriveUrl(manifest.apkUrl),
                releaseNotes = manifest.notes,
                sizeBytes = manifest.sizeBytes,
                seq = manifest.seq,
                apkSha256 = manifest.apkSha256,
                flavor = manifest.flavor,
                minSupportedVersionCode = manifest.minSupportedVersionCode,
                killSwitch = manifest.killSwitch,
                killSwitchVersionCode = manifest.killSwitchVersionCode,
                rolloutPercent = manifest.rolloutPercent
            )

            val currentCode = getCurrentVersionCode()
            if (info.versionCode > currentCode) {
                Result.success(info)
            } else {
                Result.success(null) // Already on latest version
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.e(TAG, "Error checking updates", e)
            Result.failure(e)
        }
    }

    /**
     * Checks whether filesDir has enough usable space (at least [factor] * [sizeBytes]) (T-162 / OTA-05).
     */
    fun checkStorageSpace(sizeBytes: Long, factor: Long = STORAGE_REQUIREMENT_FACTOR): Result<Unit> {
        if (sizeBytes <= 0L) return Result.success(Unit)
        val requiredBytes = sizeBytes * factor
        val availableBytes = context.filesDir.usableSpace
        if (availableBytes < requiredBytes) {
            val neededMb = (requiredBytes / (1024 * 1024)).coerceAtLeast(1)
            val availableMb = (availableBytes / (1024 * 1024)).coerceAtLeast(0)
            val msg = "Insufficient disk space: at least ${neededMb}MB required, but only ${availableMb}MB available"
            Log.e(TAG, msg)
            return Result.failure(InsufficientStorageException(msg))
        }
        return Result.success(Unit)
    }

    suspend fun downloadAndInstallApk(
        updateInfo: UpdateInfo,
        onProgress: (Float) -> Unit
    ): Result<Unit> = withContext(ioDispatcher) {
        try {
            // T-162 / OTA-06: Block duplicate attempt while an installation session is active
            if (silentInstaller.isInstallInProgress()) {
                return@withContext Result.failure(
                    IllegalStateException("An installation session is already active. Please wait for it to complete.")
                )
            }

            // T-162 / OTA-05: Pre-flight storage check before downloading if size is known
            if (updateInfo.sizeBytes > 0L) {
                val preflight = checkStorageSpace(updateInfo.sizeBytes)
                if (preflight.isFailure) {
                    return@withContext preflight
                }
            }

            // C-25: stage inside filesDir, never external storage. On API 23-28 the external path
            // is world-readable and predictable, so any co-installed app could poison or swap the
            // APK between download, validation and commit -- a durable OTA denial of service
            // against a fleet device nobody can physically reach. filesDir is app-private on every
            // API level and, unlike cacheDir, cannot be evicted by the system mid-session.
            val destinationDir = File(context.filesDir, "ota").apply { mkdirs() }
            // T-162 / OTA-04: Sanitize remote versionName to prevent path traversal
            val safeVersionName = sanitizeVersionName(updateInfo.versionName)
            val partFile = File(destinationDir, "calmaphone_v$safeVersionName.apk.part")
            val apkFile = File(destinationDir, "calmaphone_v$safeVersionName.apk")

            run {
                val directApkUrl = normalizeGoogleDriveUrl(updateInfo.apkUrl)
                Log.d(TAG, "Downloading APK from: $directApkUrl")

                var existingBytes = if (partFile.exists()) partFile.length() else 0L
                if (updateInfo.sizeBytes > 0L && existingBytes > updateInfo.sizeBytes) {
                    partFile.delete()
                    existingBytes = 0L
                }

                val headers = mutableMapOf<String, String>()
                if (existingBytes > 0L) {
                    headers["Range"] = "bytes=$existingBytes-"
                    Log.d(TAG, "Resuming download from byte $existingBytes")
                }

                var response = executeDriveAwareRequest(directApkUrl, headers)
                if (response.code == 416) {
                    response.close()
                    Log.w(TAG, "416 Range Not Satisfiable: clearing partial file and restarting")
                    partFile.delete()
                    existingBytes = 0L
                    response = executeDriveAwareRequest(directApkUrl, emptyMap())
                }

                val downloadSuccess = response.use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) {
                        return@withContext Result.failure(Exception("Error downloading APK: ${resp.code}"))
                    }

                    val body = resp.body ?: return@withContext Result.failure(Exception("Empty download body"))
                    val isPartial = resp.code == 206
                    val appendMode = isPartial && existingBytes > 0L

                    if (!appendMode && partFile.exists()) {
                        partFile.delete()
                        existingBytes = 0L
                    }

                    val contentLength = body.contentLength()
                    val totalExpected = when {
                        updateInfo.sizeBytes > 0L -> updateInfo.sizeBytes
                        isPartial && contentLength > 0L -> existingBytes + contentLength
                        contentLength > 0L -> contentLength
                        else -> 0L
                    }

                    // T-162 / OTA-05: Storage check from Content-Length header or manifest size
                    if (totalExpected > 0L) {
                        val headerStorageCheck = checkStorageSpace(totalExpected)
                        if (headerStorageCheck.isFailure) {
                            return@withContext headerStorageCheck
                        }
                    }

                    try {
                        body.byteStream().use { inputStream ->
                            FileOutputStream(partFile, appendMode).use { outputStream ->
                                val buffer = ByteArray(8192)
                                var bytesRead: Int
                                var currentTotal = existingBytes
                                var lastDispatchedProgress = if (totalExpected > 0) (currentTotal.toFloat() / totalExpected) else 0f

                                while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                                    outputStream.write(buffer, 0, bytesRead)
                                    currentTotal += bytesRead
                                    if (totalExpected > 0) {
                                        val progress = (currentTotal.toFloat() / totalExpected.toFloat()).coerceIn(0f, 1f)
                                        if (progress - lastDispatchedProgress >= 0.02f) {
                                            lastDispatchedProgress = progress
                                            withContext(mainDispatcher) {
                                                onProgress(progress)
                                            }
                                        }
                                    }
                                }
                                outputStream.flush()
                            }
                        }
                        true
                    } catch (c: CancellationException) {
                        // T-163 / OTA-07: Keep partFile for resume!
                        throw c
                    } catch (e: Exception) {
                        Log.e(TAG, "Download error", e)
                        throw e
                    }
                }

                if (!downloadSuccess) {
                    return@withContext Result.failure(Exception("Failed to download APK file"))
                }

                withContext(mainDispatcher) {
                    onProgress(1.0f)
                }

                Log.d(TAG, "APK successfully downloaded to: ${partFile.absolutePath} (${partFile.length()} bytes)")

                // T-161 / OTA-01: Verify APK SHA-256 hash against signed manifest
                if (updateInfo.apkSha256.isNotBlank()) {
                    val actualSha256 = calculateFileSha256(partFile)
                    if (!actualSha256.equals(updateInfo.apkSha256, ignoreCase = true)) {
                        partFile.delete()
                        return@withContext Result.failure(
                            SecurityException("Downloaded APK hash mismatch: expected ${updateInfo.apkSha256}, got $actualSha256")
                        )
                    }
                }

                // Promote partFile to final apkFile
                if (apkFile.exists()) apkFile.delete()
                if (!partFile.renameTo(apkFile)) {
                    partFile.copyTo(apkFile, overwrite = true)
                    partFile.delete()
                }

                // Validate integrity before installation
                val validation = validateDownloadedApk(apkFile)
                if (validation.isFailure) {
                    apkFile.delete()
                    return@withContext Result.failure(
                        validation.exceptionOrNull() ?: Exception("Downloaded file is not a valid APK")
                    )
                }
            }

            val policyManager = org.calmaphone.app.core.admin.DeviceOwnerPolicyManager(context)
            if (policyManager.isDeviceOwner()) {
                Log.i(TAG, "Installing silent update via Device Owner...")
                val installResult = silentInstaller.installApk(apkFile)
                if (installResult.isFailure) {
                    apkFile.delete()
                    return@withContext Result.failure(
                        installResult.exceptionOrNull()
                            ?: Exception("Failed to install update in protected mode")
                    )
                }
                // T-161 / OTA-01: Update persisted seq upon successful install initiation
                if (updateInfo.seq > 0L) {
                    settingsStore.set(SettingsCatalog.OTA_LAST_MANIFEST_SEQ, updateInfo.seq)
                }
            } else {
                apkFile.delete()
                return@withContext Result.failure(playStoreUpdateError())
            }

            Result.success(Unit)
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.e(TAG, "Error downloading or installing APK", e)
            Result.failure(e)
        }
    }

    private fun playStoreUpdateError() = Exception(
        "This device receives updates from Google Play. Direct in-app installation is only available for provisioned Device Owner units."
    )

    /**
     * Validates that downloaded file is an installable Calma Launcher APK with higher version.
     */
    fun validateDownloadedApk(apkFile: File): Result<Unit> {
        return try {
            // 1. ZIP header check ("PK\x03\x04")
            val header = ByteArray(4)
            apkFile.inputStream().use { it.read(header) }
            val isZip = header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
            if (!isZip) {
                return Result.failure(Exception("Downloaded file is not an APK archive (possible HTML error page)"))
            }

            // 2. Parse as Android package with matching applicationId and metadata
            val flags = PackageManager.GET_META_DATA or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            })
            val info = context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, flags)
                ?: return Result.failure(Exception("Downloaded file is not a valid Android package"))

            if (info.packageName != context.packageName) {
                return Result.failure(Exception("Downloaded APK belongs to different package: ${info.packageName}"))
            }

            // T-161 / OTA-02: Check distribution flavor meta-data
            val metaData = info.applicationInfo?.metaData
            val distributionFlavor = metaData?.getString("org.calmaphone.app.distribution")
            if (distributionFlavor != "deviceOwner") {
                return Result.failure(
                    SecurityException("Downloaded APK has invalid distribution flavor: '$distributionFlavor' (expected 'deviceOwner')")
                )
            }

            // 3. Version must be greater than installed version
            @Suppress("DEPRECATION")
            val downloadedCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode.toInt()
            } else {
                info.versionCode
            }
            if (downloadedCode <= getCurrentVersionCode()) {
                return Result.failure(Exception("Downloaded APK (v$downloadedCode) is not newer than installed (v${getCurrentVersionCode()})"))
            }

            // 4. Signature must match installed certificate
            val signatureCheck = validateSignatureMatches(apkFile)
            if (signatureCheck.isFailure) return signatureCheck

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Verifies downloaded APK is signed with identical certificate as currently installed app,
     * or is part of the certified rotation lineage (T-161 / OTA-03).
     */
    internal fun validateSignatureMatches(
        apkFile: File,
        readInstalledSignatures: () -> Set<String> = {
            signaturesOf { flags -> context.packageManager.getPackageInfo(context.packageName, flags) }
        },
        readDownloadedSignatures: () -> Set<String> = {
            signaturesOf { flags -> context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, flags) }
        },
        checkCertificateLineage: (() -> Boolean)? = null
    ): Result<Unit> {
        return try {
            // T-161 / OTA-03: Lineage check for APK signature scheme v3 rotated keys
            if (checkCertificateLineage != null) {
                if (checkCertificateLineage()) {
                    return Result.success(Unit)
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val archiveInfo = context.packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                val signingInfo = archiveInfo?.signingInfo
                if (signingInfo != null) {
                    val downloadedSignatures = if (signingInfo.hasMultipleSigners()) {
                        signingInfo.apkContentsSigners
                    } else {
                        signingInfo.signingCertificateHistory
                    }
                    val lineageMatches = downloadedSignatures.any { cert ->
                        context.packageManager.hasSigningCertificate(
                            context.packageName,
                            cert.toByteArray(),
                            PackageManager.CERT_INPUT_RAW_X509
                        )
                    }
                    if (lineageMatches) {
                        return Result.success(Unit)
                    }
                }
            }

            val installedSignatures = readInstalledSignatures()
            val downloadedSignatures = readDownloadedSignatures()

            if (installedSignatures.isEmpty() || downloadedSignatures.isEmpty()) {
                // C-25: fail CLOSED. This used to continue on the grounds that PackageInstaller
                // enforces the same-certificate rule anyway -- but "we could not read the
                // signatures" is exactly the state an attacker-supplied or corrupt APK produces,
                // and it is the only certificate check this app performs. Refusing an update is
                // recoverable; installing an unverified one on a kiosk the caregiver cannot reach
                // is not.
                Log.e(TAG, "Could not read signatures for comparison; refusing the update")
                return Result.failure(
                    Exception("Could not verify the update's signature")
                )
            }

            if (installedSignatures != downloadedSignatures) {
                Log.e(TAG, "Incompatible signature: installed app does not originate from this update channel")
                return Result.failure(
                    Exception(
                        "Downloaded APK is signed with a different certificate than the installed app. Please update through original installation source."
                    )
                )
            }

            Result.success(Unit)
        } catch (e: Exception) {
            // Fail CLOSED, like the unreadable-signature branch above. C-25 fixed that branch and
            // left this one behind, so the whole check could still be skipped by anything that
            // throws -- a corrupt archive, a PackageManager that rejects the file, an OEM quirk.
            // That is exactly the state a tampered APK produces, and this is the only certificate
            // check the app performs before handing the file to a Device Owner install session.
            Log.e(TAG, "Exception while comparing signatures; refusing the update", e)
            Result.failure(Exception("Could not verify the update's signature", e))
        }
    }

    @Suppress("DEPRECATION")
    private fun signaturesOf(packageGetter: (Int) -> android.content.pm.PackageInfo?): Set<String> {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageGetter(android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            packageGetter(android.content.pm.PackageManager.GET_SIGNATURES)
        } ?: return emptySet()

        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signing = info.signingInfo ?: return emptySet()
            if (signing.hasMultipleSigners()) signing.apkContentsSigners else signing.signingCertificateHistory
        } else {
            info.signatures
        } ?: return emptySet()

        val digest = java.security.MessageDigest.getInstance("SHA-256")
        return signatures.filterNotNull()
            .map { digest.digest(it.toByteArray()).joinToString("") { b -> "%02X".format(b) } }
            .toSet()
    }

    companion object {
        private const val TAG = "AppUpdateManager"
        const val DEFAULT_OTA_URL = "https://mapons.github.io/calmaPhone/updates/latest.manifest"
        const val STORAGE_REQUIREMENT_FACTOR = 3L

        fun createDefaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        /**
         * Sanitizes a remote version name to prevent path traversal or invalid characters.
         * Allowlist: [A-Za-z0-9._-]
         */
        fun sanitizeVersionName(versionName: String): String {
            val sanitized = versionName.filter { it.isLetterOrDigit() || it == '.' || it == '_' || it == '-' }
            return sanitized.ifBlank { "unknown" }
        }

        /**
         * Computes lower-case SHA-256 hex string of a file (T-161 / OTA-01).
         */
        fun calculateFileSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { stream ->
                val buffer = ByteArray(8192)
                var bytesRead: Int
                while (stream.read(buffer).also { bytesRead = it } != -1) {
                    digest.update(buffer, 0, bytesRead)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        /**
         * T-163 / OTA-08: Staged rollout bucketing by device identity.
         * Device joins rollout if hash(DeviceIdentity) % 100 < rolloutPercent.
         */
        fun isDeviceInRollout(deviceId: String, rolloutPercent: Int): Boolean {
            if (rolloutPercent >= 100) return true
            if (rolloutPercent <= 0) return false
            val bucket = Math.floorMod(deviceId.hashCode(), 100)
            return bucket < rolloutPercent
        }
    }
}
