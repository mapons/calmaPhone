package org.calmaphone.app.core.system

import android.app.Activity
import android.os.Build
import android.view.WindowManager

/**
 * Encapsulates Activity window flag manipulation for displaying over keyguard/lock screen.
 */
class LockScreenWindowFlagsController {

    fun updateFlags(activity: Activity, shouldShowOverLock: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            activity.setShowWhenLocked(shouldShowOverLock)
            activity.setTurnScreenOn(shouldShowOverLock)
        } else {
            @Suppress("DEPRECATION")
            if (shouldShowOverLock) {
                activity.window.addFlags(
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                )
            } else {
                activity.window.clearFlags(
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                )
            }
        }
    }
}
