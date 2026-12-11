package org.calmaphone.app.core.policy

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Diagnostics for partially granted or revoked permissions.
 *
 * Catches scenarios where Android reports granted in UI temporarily
 * (e.g. "Only this time" or Android 14+ "Select photos").
 */
object PermissionQuality {

    /**
     * X-12: the record of what was once granted has to OUTLIVE the process.
     *
     * This used to be `private val seenGranted = mutableSetOf<String>()`, a plain in-memory set.
     * Revoking a runtime permission -- in Settings, or by Android 11's own auto-reset after 90
     * days -- makes the platform kill the app with SIGKILL. The set therefore started empty in
     * the restarted process, every currently-granted permission looked newly seen, and `revoked`
     * was permanently empty. The one mechanism meant to notice a permission disappearing could
     * never notice one.
     *
     * The caller supplies the durable store, so this stays a pure policy object with no
     * dependency on DataStore.
     */
    fun interface GrantedHistory {
        /** Reads the set persisted last time, and writes the new one. Returns the previous set. */
        fun exchange(current: Set<String>): Set<String>
    }

    private val defaultHistory = GrantedHistory { emptySet() }

    fun check(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
        history: GrantedHistory = defaultHistory
    ): PermissionQualityReport {
        val fromCatalog = PermissionCatalog.coreRuntime(sdkInt)
        val granted = fromCatalog.filter { isGranted(context, it) }.toSet()

        val previouslyGranted = history.exchange(granted)
        // Only permissions this build still asks for: one dropped from the catalog (SEND_SMS, for
        // instance) is not a revocation the caregiver should be chased about.
        val revoked = previouslyGranted.filter { it in fromCatalog && it !in granted }.sorted()

        val partialPhotos = sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            isGranted(context, PERMISSION_SELECTED_PHOTOS) &&
            !isGranted(context, Manifest.permission.READ_MEDIA_IMAGES)

        return PermissionQualityReport(partialPhotos, revoked)
    }

    private fun isGranted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private const val PERMISSION_SELECTED_PHOTOS = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
}

data class PermissionQualityReport(
    /** User chose "Select photos" instead of granting full gallery access. */
    val partialPhotos: Boolean,
    /** Permissions that were granted on a previous run and are not any more. */
    val revoked: List<String>
) {
    val hasWarnings: Boolean get() = partialPhotos || revoked.isNotEmpty()
}
