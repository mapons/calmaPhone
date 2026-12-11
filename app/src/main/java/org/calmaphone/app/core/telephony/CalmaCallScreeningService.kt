package org.calmaphone.app.core.telephony

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log
import androidx.annotation.RequiresApi

/**
 * System Call Screening Service for Calma Launcher (Android 7.0+ / API 24+).
 *
 * Allows filtering, screening, and rejecting unwanted/spam/non-contact calls
 * without requiring Calma Launcher to be the default dialer (via ROLE_CALL_SCREENING
 * on Android 10+ or default dialer binding).
 */
@RequiresApi(Build.VERSION_CODES.N)
class CalmaCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        // C-11: on API 29+ the framework also delivers OUTGOING calls to the default dialer's
        // screening service. This filter is inbound-only, so never let it judge a call we placed.
        // Belt-and-braces next to the CalmaInCallService guard: the framework may ignore
        // setDisallowCall on an outgoing call, but relying on that is not a safety argument.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            callDetails.callDirection == Call.Details.DIRECTION_OUTGOING
        ) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val handle = callDetails.handle
        val number = handle?.schemeSpecificPart?.trim() ?: ""

        // N-07: onScreenCall runs on the main thread too.
        val allowed = CallFilterGate.allows(this, number)

        Log.d(TAG, "onScreenCall: number present=${number.isNotBlank()} -> allowed=$allowed")

        if (!allowed) {
            val response = CallResponse.Builder()
                .setDisallowCall(true)
                .setRejectCall(true)
                .setSkipNotification(true)
                .setSkipCallLog(false)
                .build()
            respondToCall(callDetails, response)
            Log.i(TAG, "Rejected an incoming call via CallScreeningService")
        } else {
            val response = CallResponse.Builder().build()
            respondToCall(callDetails, response)
        }
    }

    companion object {
        private const val TAG = "CalmaCallScreening"

        @androidx.annotation.VisibleForTesting
        var isCallScreeningRoleHeldOverride: Boolean?
            get() = CallScreeningHelper.isCallScreeningRoleHeldOverride
            set(value) { CallScreeningHelper.isCallScreeningRoleHeldOverride = value }

        @androidx.annotation.VisibleForTesting
        var isCallScreeningRoleAvailableOverride: Boolean?
            get() = CallScreeningHelper.isCallScreeningRoleAvailableOverride
            set(value) { CallScreeningHelper.isCallScreeningRoleAvailableOverride = value }

        @androidx.annotation.VisibleForTesting
        var displacedAppsOverride: List<String>?
            get() = CallScreeningHelper.displacedAppsOverride
            set(value) { CallScreeningHelper.displacedAppsOverride = value }

        @androidx.annotation.VisibleForTesting
        fun resetOverridesForTesting() = CallScreeningHelper.resetOverridesForTesting()

        fun isCallScreeningRoleHeld(context: Context): Boolean = CallScreeningHelper.isCallScreeningRoleHeld(context)
        fun isCallScreeningRoleAvailable(context: Context): Boolean = CallScreeningHelper.isCallScreeningRoleAvailable(context)
        fun createRequestRoleIntent(context: Context): Intent? = CallScreeningHelper.createRequestRoleIntent(context)
        fun getOtherCallScreeningApps(context: Context): List<String> = CallScreeningHelper.getOtherCallScreeningApps(context)
    }
}

/**
 * Role and inspection utilities for Call Screening (usable from any API level, with safe runtime guards).
 */
object CallScreeningHelper {
    @androidx.annotation.VisibleForTesting
    internal var isCallScreeningRoleHeldOverride: Boolean? = null

    @androidx.annotation.VisibleForTesting
    internal var isCallScreeningRoleAvailableOverride: Boolean? = null

    @androidx.annotation.VisibleForTesting
    internal var displacedAppsOverride: List<String>? = null

    /**
     * Checks whether Calma Launcher holds ROLE_CALL_SCREENING (Android 10+ / API 29+).
     * On pre-Android 10 devices, ROLE_CALL_SCREENING does not exist.
     */
    fun isCallScreeningRoleHeld(context: Context): Boolean {
        isCallScreeningRoleHeldOverride?.let { return it }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
            return roleManager?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
        }
        return false
    }

    /**
     * Checks whether ROLE_CALL_SCREENING is available on this device (Android 10+ / API 29+).
     */
    fun isCallScreeningRoleAvailable(context: Context): Boolean {
        isCallScreeningRoleAvailableOverride?.let { return it }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
            return roleManager?.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) == true
        }
        return false
    }

    /**
     * Creates an intent to request ROLE_CALL_SCREENING on Android 10+.
     * Returns null if not supported or if the role is already held.
     */
    fun createRequestRoleIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
            if (roleManager?.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) == true &&
                !roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
            ) {
                return roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
            }
        }
        return null
    }

    /**
     * Returns user-visible labels of any other installed apps declaring a CallScreeningService.
     * Used to notify the caregiver when taking ROLE_CALL_SCREENING displaces carrier or OEM spam filters.
     */
    fun getOtherCallScreeningApps(context: Context): List<String> {
        displacedAppsOverride?.let { return it }
        val pm = context.packageManager
        val intent = Intent("android.telecom.CallScreeningService")
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentServices(intent, 0)
        }
        return resolveInfos
            .mapNotNull { it.serviceInfo?.packageName }
            .filter { it != context.packageName }
            .map { pkg ->
                try {
                    val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getApplicationInfo(pkg, 0)
                    }
                    pm.getApplicationLabel(appInfo).toString()
                } catch (e: Exception) {
                    pkg
                }
            }
            .distinct()
    }

    @androidx.annotation.VisibleForTesting
    fun resetOverridesForTesting() {
        isCallScreeningRoleHeldOverride = null
        isCallScreeningRoleAvailableOverride = null
        displacedAppsOverride = null
    }
}
