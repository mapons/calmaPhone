package org.calmaphone.app.manifest

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayManifestPermissionTest {

    private val forbiddenPermissions = setOf(
        "android.permission.INTERNET",
        "android.permission.READ_CALL_LOG",
        "android.permission.READ_SMS",
        "android.permission.RECEIVE_SMS",
        "android.permission.SEND_SMS",
        "android.permission.REQUEST_INSTALL_PACKAGES",
        "android.permission.QUERY_ALL_PACKAGES",
        "android.permission.MANAGE_OWN_CALLS",
        "android.permission.CHANGE_WIFI_STATE",
        "android.permission.DISABLE_KEYGUARD",
        "com.android.vending.BILLING"
    )

    private val allowedPermissionsOnSdk34 = setOf(
        "android.permission.ACCESS_NETWORK_STATE",
        "android.permission.ACCESS_NOTIFICATION_POLICY",
        "android.permission.ACCESS_WIFI_STATE",
        "android.permission.ANSWER_PHONE_CALLS",
        "android.permission.CALL_PHONE",
        "android.permission.CAMERA",
        "android.permission.EXPAND_STATUS_BAR",
        "android.permission.MODIFY_AUDIO_SETTINGS",
        "android.permission.POST_NOTIFICATIONS",
        "android.permission.READ_CONTACTS",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
        "android.permission.READ_PHONE_STATE",
        "android.permission.RECEIVE_BOOT_COMPLETED",
        "android.permission.RECORD_AUDIO",
        "android.permission.REQUEST_DELETE_PACKAGES",
        "android.permission.SYSTEM_ALERT_WINDOW",
        "android.permission.USE_FULL_SCREEN_INTENT",
        "android.permission.VIBRATE",
        "android.permission.WAKE_LOCK",
        "android.permission.WRITE_CONTACTS",
        "org.calmaphone.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
    )

    @Test
    fun mergedPlayManifest_containsNoForbiddenPermissions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val permissions = packageInfo.requestedPermissions?.toSet() ?: emptySet()

        for (forbidden in forbiddenPermissions) {
            assertThat(permissions).doesNotContain(forbidden)
        }
    }

    @Test
    fun mergedPlayManifest_matchesAllowedPermissionSet() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val permissions = packageInfo.requestedPermissions?.toSet() ?: emptySet()

        // Every requested permission must be in the allowlist
        val unexpected = permissions - allowedPermissionsOnSdk34
        assertThat(unexpected).isEmpty()

        // Every allowlist permission must be present
        val missing = allowedPermissionsOnSdk34 - permissions
        assertThat(missing).isEmpty()
    }

    @Test
    fun manifestAllowlist_failsIfInternetPresent() {
        val simulatedPermissionsWithInternet = allowedPermissionsOnSdk34 + "android.permission.INTERNET"
        val forbiddenFound = simulatedPermissionsWithInternet.intersect(forbiddenPermissions)
        assertThat(forbiddenFound).contains("android.permission.INTERNET")
        val unexpected = simulatedPermissionsWithInternet - allowedPermissionsOnSdk34
        assertThat(unexpected).contains("android.permission.INTERNET")
    }
}
