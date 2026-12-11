package org.calmaphone.app.core.policy

import android.Manifest
import android.os.Build

/**
 * SINGLE SOURCE OF TRUTH for runtime permissions required by Calma Launcher.
 *
 * Centralizes permission requirements to prevent discrepancies across setup wizards,
 * admin settings, and Device Owner auto-grant routines.
 * Accepts `sdkInt` as parameter to facilitate unit testing without device instrumentation.
 */
object PermissionCatalog {

    /**
     * Core runtime permissions that must be granted for basic phone functionality.
     *
     * [smsSupported] and [callLogSupported] follow the distribution: the Play build declares no
     * SMS or Call Log permissions (Google Play restricts them to default SMS/phone-only apps and
     * explicitly forbids launcher/tool use cases), and requesting an undeclared permission is
     * denied by the system without a dialog, which the wizard would report as a refusal forever.
     */
    fun coreRuntime(
        sdkInt: Int = Build.VERSION.SDK_INT,
        smsSupported: Boolean = Distribution.SMS_FEATURE_SUPPORTED,
        callLogSupported: Boolean = Distribution.SYSTEM_CALL_LOG_SUPPORTED
    ): List<String> = buildList {
        add(Manifest.permission.CALL_PHONE)
        add(Manifest.permission.READ_CONTACTS)
        add(Manifest.permission.WRITE_CONTACTS)
        if (callLogSupported) {
            add(Manifest.permission.READ_CALL_LOG)
        }
        if (smsSupported) {
            add(Manifest.permission.RECEIVE_SMS)
            add(Manifest.permission.READ_SMS)
        }
        add(Manifest.permission.CAMERA)
        add(Manifest.permission.RECORD_AUDIO)
        add(Manifest.permission.READ_PHONE_STATE)
        if (sdkInt >= Build.VERSION_CODES.O) {
            add(Manifest.permission.ANSWER_PHONE_CALLS)
        }
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
            add(Manifest.permission.READ_MEDIA_IMAGES)
        } else {
            // READ_EXTERNAL_STORAGE is capped at maxSdkVersion=32 in manifest:
            // superseded by READ_MEDIA_IMAGES on Android 13+.
            add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        if (sdkInt <= Build.VERSION_CODES.P) {
            // A-02: on API 28 and below, inserting into MediaStore requires WRITE. The permission
            // was declared in the manifest with maxSdkVersion="28" and then never requested, so
            // the camera on Android 6-9 played the shutter sound, logged an error and saved
            // nothing -- the senior takes a photo and it simply is not there. Scoped storage
            // makes it unnecessary from API 29 on, which is why it is capped here too.
            add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
}
