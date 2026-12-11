package org.calmaphone.app.core.update

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.startup.Initializer

/**
 * T-163: Automatically schedules background OTA WorkManager periodic checks
 * on deviceOwner startup, even in headless / safe-mode environments where MainActivity is never started.
 *
 * Initializers run during ContentProvider attach, BEFORE `Application.onCreate()`, so nothing here
 * may touch [org.calmaphone.app.CalmaLauncherApp.container] (or construct anything that does)
 * synchronously: the work is posted to the main looper, which drains only after `onCreate()`
 * finishes. Scheduling is also wrapped so a failure can never kill the process at startup —
 * this provider runs in every process start, including the launcher and the InCallService.
 */
class OtaStartupInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        if (Build.FINGERPRINT.contains("robolectric", ignoreCase = true)) return
        val appContext = context.applicationContext
        Handler(Looper.getMainLooper()).post {
            try {
                OtaUpdateScheduler.schedulePeriodic(appContext)
            } catch (e: Exception) {
                Log.e(OtaUpdateScheduler.TAG, "Deferred periodic OTA scheduling failed", e)
            }
        }
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
