package org.calmaphone.app.core.dev

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Base64
import android.util.Log
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.settings.SettingsOrigin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Debug builds only: applies a settings document (the [org.calmaphone.app.core.settings.SettingsStore.export]
 * format) through `SettingsStore.importFrom`, so the same sanitising and invariants apply as to
 * any other import. Used by the store capture kit (T-223) to stage demo settings on an emulator.
 *
 * The document travels base64-encoded because `am broadcast` mangles quotes and non-ASCII text:
 *   adb shell am broadcast -a org.calmaphone.app.IMPORT_SETTINGS \
 *       -n org.calmaphone.app/.core.dev.ImportSettingsReceiver --es json_b64 <base64>
 */
class ImportSettingsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_IMPORT_SETTINGS) return
        val encoded = intent.getStringExtra("json_b64") ?: return
        val store = (context.applicationContext as? AppContainerProvider)?.container?.settingsStore ?: return

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val document = String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
                val result = store.importFrom(document, SettingsOrigin.LOCAL_BACKUP)
                val rejected = result.plan.rejections.joinToString { "${it.key}:${it.reason}" }
                Log.i(TAG, "Imported ${result.plan.changes.size} changes, rejected [$rejected]")
                pending.resultCode = if (result.plan.compatible) Activity.RESULT_OK else Activity.RESULT_CANCELED
                pending.resultData = "changes=${result.plan.changes.size} applied=${result.applied} rejected=[$rejected]"
            } catch (e: Exception) {
                Log.e(TAG, "Settings import failed", e)
                pending.resultCode = Activity.RESULT_CANCELED
                pending.resultData = "ERROR: ${e.message}"
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "ImportSettingsReceiver"
        const val ACTION_IMPORT_SETTINGS = "org.calmaphone.app.IMPORT_SETTINGS"
    }
}
