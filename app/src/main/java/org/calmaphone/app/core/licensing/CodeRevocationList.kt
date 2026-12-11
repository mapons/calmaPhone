package org.calmaphone.app.core.licensing

import android.content.Context
import android.util.Log
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

/**
 * T-192 / SEC-09: the serials of revoked activation codes, shipped as a bundled asset so each app
 * update (Play or OTA) carries the current list. To kill a leaked code, add its serial to
 * [ASSET_PATH] and release; [ActivationCodeVerifier] then rejects the stored code on the next
 * entitlement evaluation.
 *
 * An unreadable or malformed list loads as empty: the kill switch failing must never expire a
 * legitimately issued code. Play purchases are unaffected either way — only code grants consult
 * this list.
 */
object CodeRevocationList {

    const val ASSET_PATH = "licensing/revoked_serials.json"

    fun load(context: Context): Set<String> =
        try {
            val json = context.assets.open(ASSET_PATH).bufferedReader().use { it.readText() }
            val serials = JSONObject(json).getJSONArray("revoked_serials")
            buildSet {
                for (i in 0 until serials.length()) {
                    serials.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        } catch (e: IOException) {
            Log.e(TAG, "Could not read $ASSET_PATH; treating the revocation list as empty", e)
            emptySet()
        } catch (e: JSONException) {
            Log.e(TAG, "Could not parse $ASSET_PATH; treating the revocation list as empty", e)
            emptySet()
        }

    private const val TAG = "CodeRevocationList"
}
