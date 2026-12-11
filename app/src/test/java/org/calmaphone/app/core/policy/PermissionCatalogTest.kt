package org.calmaphone.app.core.policy

import android.Manifest
import android.os.Build
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The catalog is pure JVM (no Context), so Android version branches are tested
 * by passing the API level as a parameter, without needing a device for each version.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PermissionCatalogTest {

    @Test
    fun testIncludesPermissionsRequiredForPhoneOperation() {
        val permissions = PermissionCatalog.coreRuntime(
            Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            smsSupported = true,
            callLogSupported = true
        )

        // These four were previously missing from the short list used by screens:
        // without them the launcher declared itself configured without being able to announce calls or SMS.
        assertThat(permissions).containsAtLeast(
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.ANSWER_PHONE_CALLS,
            Manifest.permission.POST_NOTIFICATIONS
        )
        assertThat(permissions).containsAtLeast(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_SMS,
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
        )
    }

    /**
     * The Play distribution declares no SMS permission at all (Google Play restricts them to the
     * default SMS handler), so the catalog must not ask for them there: an undeclared runtime
     * permission is refused by the system without ever showing a dialog.
     */
    @Test
    fun testOmitsSmsPermissionsWhereTheDistributionDoesNotShipTheSmsApp() {
        for (sdk in listOf(Build.VERSION_CODES.M, Build.VERSION_CODES.TIRAMISU, Build.VERSION_CODES.UPSIDE_DOWN_CAKE)) {
            val permissions = PermissionCatalog.coreRuntime(sdk, smsSupported = false)
            assertThat(permissions).containsNoneOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)
            assertThat(permissions).contains(Manifest.permission.CALL_PHONE)
        }
    }

    /**
     * Google Play rejects READ_CALL_LOG for launcher/tool use cases; the Play distribution relies
     * on on-device call history recorded via InCallService and omits READ_CALL_LOG completely.
     */
    @Test
    fun testOmitsReadCallLogWhereSystemCallLogIsUnsupported() {
        for (sdk in listOf(Build.VERSION_CODES.M, Build.VERSION_CODES.TIRAMISU, Build.VERSION_CODES.UPSIDE_DOWN_CAKE)) {
            val permissions = PermissionCatalog.coreRuntime(sdk, smsSupported = false, callLogSupported = false)
            assertThat(permissions).doesNotContain(Manifest.permission.READ_CALL_LOG)
            assertThat(permissions).contains(Manifest.permission.CALL_PHONE)
        }
    }

    /**
     * A-05: SEND_SMS must stay out. The app has no send UI, Android restricts the permission to
     * the default SMS handler on Google Play, and requesting one the product never exercises is
     * both a review liability and a prompt the caregiver answers for nothing.
     */
    @Test
    fun testDoesNotRequestSendSmsBecauseTheAppNeverSendsOne() {
        for (sdk in listOf(Build.VERSION_CODES.M, Build.VERSION_CODES.O, Build.VERSION_CODES.TIRAMISU, Build.VERSION_CODES.UPSIDE_DOWN_CAKE)) {
            assertThat(PermissionCatalog.coreRuntime(sdk)).doesNotContain(Manifest.permission.SEND_SMS)
        }
    }

    /**
     * A-02: on API 28 and below, writing a photo into MediaStore needs WRITE_EXTERNAL_STORAGE.
     * It was declared in the manifest with maxSdkVersion="28" and never requested, so on Android
     * 6-9 the camera played its shutter sound and saved nothing. Scoped storage removes the need
     * from API 29, and the manifest cap means requesting it above 28 would fail anyway.
     */
    @Test
    fun testRequestsWriteStorageOnlyWhereItIsStillNeeded() {
        for (sdk in listOf(Build.VERSION_CODES.M, Build.VERSION_CODES.O, Build.VERSION_CODES.P)) {
            assertThat(PermissionCatalog.coreRuntime(sdk))
                .contains(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        for (sdk in listOf(Build.VERSION_CODES.Q, Build.VERSION_CODES.TIRAMISU, Build.VERSION_CODES.UPSIDE_DOWN_CAKE)) {
            assertThat(PermissionCatalog.coreRuntime(sdk))
                .doesNotContain(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    @Test
    fun testNoDuplicatePermissions() {
        val permissions = PermissionCatalog.coreRuntime(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        assertThat(permissions).containsNoDuplicates()
    }

    @Test
    fun testAndroid13OrHigherRequestsMediaAndNotificationsNotStorage() {
        val permissions = PermissionCatalog.coreRuntime(Build.VERSION_CODES.TIRAMISU)

        assertThat(permissions).contains(Manifest.permission.READ_MEDIA_IMAGES)
        assertThat(permissions).contains(Manifest.permission.POST_NOTIFICATIONS)
        // READ_EXTERNAL_STORAGE is scoped to maxSdkVersion=32 in manifest: requesting it here
        // would silently fail forever.
        assertThat(permissions).doesNotContain(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    @Test
    fun testBelowAndroid13RequestsStorageNotMedia() {
        val permissions = PermissionCatalog.coreRuntime(Build.VERSION_CODES.S)

        assertThat(permissions).contains(Manifest.permission.READ_EXTERNAL_STORAGE)
        assertThat(permissions).doesNotContain(Manifest.permission.READ_MEDIA_IMAGES)
        assertThat(permissions).doesNotContain(Manifest.permission.POST_NOTIFICATIONS)
    }

    @Test
    fun testAnswerPhoneCallsOnlyFromAndroid8() {
        assertThat(PermissionCatalog.coreRuntime(Build.VERSION_CODES.O))
            .contains(Manifest.permission.ANSWER_PHONE_CALLS)
        // Project minSdk is 23 (Android 6.0), where this permission does not exist yet.
        assertThat(PermissionCatalog.coreRuntime(Build.VERSION_CODES.M))
            .doesNotContain(Manifest.permission.ANSWER_PHONE_CALLS)
    }

    @Test
    fun testSupportedMinSdkReturnsUsableList() {
        val permissions = PermissionCatalog.coreRuntime(Build.VERSION_CODES.M)

        assertThat(permissions).isNotEmpty()
        assertThat(permissions).contains(Manifest.permission.CALL_PHONE)
        assertThat(permissions).containsNoDuplicates()
    }
}
