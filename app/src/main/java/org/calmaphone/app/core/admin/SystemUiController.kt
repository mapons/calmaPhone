package org.calmaphone.app.core.admin

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowManager
import android.util.Log
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.calmaphone.app.core.contracts.ISystemUiController

class SystemUiController : ISystemUiController {

    companion object {
        private const val TAG = "SystemUiController"
    }

    override fun applyImmersiveMode(activity: Activity) {
        val window: Window = activity.window
        val decorView = window.decorView

        try {
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                // Android 15+ (targetSdk 35+) is edge-to-edge with transparent bars by decree and
                // ignores these setters; below that they are what makes the bars transparent.
                @Suppress("DEPRECATION")
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                @Suppress("DEPRECATION")
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
                window.isStatusBarContrastEnforced = false
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }

            // Edge-to-edge. A no-op from Android 15 on, where it is the only layout there is.
            WindowCompat.setDecorFitsSystemWindows(window, false)

            val insetsController = WindowCompat.getInsetsController(window, decorView)
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())

            @Suppress("DEPRECATION")
            decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
        } catch (e: Exception) {
            Log.d(TAG, "Failed to apply immersive mode (possibly test environment or unattached view)", e)
        }
    }

    override fun handleWindowFocusChanged(activity: Activity, hasFocus: Boolean, secondsSinceUnlock: Long) {
        if (hasFocus) {
            applyImmersiveMode(activity)
        } else {
            collapseStatusBar(activity)
        }
    }

    /**
     * Best-effort notification panel collapse. Honest about how little it can do.
     *
     * K-03: both mechanisms were broken in different ways.
     *
     * `collapsePanels()` requires `android.permission.EXPAND_STATUS_BAR`, which was never
     * declared -- so on every Android version the reflective call threw SecurityException and was
     * swallowed. The permission is normal-level (granted at install, no dialog) and is now
     * declared, which makes this work up to Android 11. From 12 the method is on the blocked
     * hidden-API list and nothing can be done about it.
     *
     * `ACTION_CLOSE_SYSTEM_DIALOGS` was deprecated for third-party apps in Android 12: the system
     * ignores it and logs a warning. Sending it there is noise, so it is skipped.
     *
     * On Android 12+ the only real containment is screen pinning (see PinningPolicy) or, with
     * Device Owner, setStatusBarDisabled.
     */
    @android.annotation.SuppressLint("MissingPermission", "WrongConstant")
    override fun collapseStatusBar(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return

        try {
            @Suppress("DEPRECATION")
            context.sendBroadcast(Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS))
        } catch (e: Exception) {
            Log.d(TAG, "Failed to broadcast ACTION_CLOSE_SYSTEM_DIALOGS", e)
        }

        try {
            val statusBarService = context.getSystemService("statusbar")
            val statusBarManager = Class.forName("android.app.StatusBarManager")
            val collapse = statusBarManager.getMethod("collapsePanels")
            collapse.invoke(statusBarService)
        } catch (e: Exception) {
            Log.d(TAG, "Failed to invoke collapsePanels via reflection", e)
        }
    }
}
