package org.calmaphone.app.core.contracts

import android.app.Activity
import android.content.Context

interface ISystemUiController {
    fun applyImmersiveMode(activity: Activity)
    fun handleWindowFocusChanged(activity: Activity, hasFocus: Boolean, secondsSinceUnlock: Long = 0)
    fun collapseStatusBar(context: Context)
}
