package org.calmaphone.app.core.settings

import android.util.Log
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import org.json.JSONArray
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Declaration of a SINGLE setting: its key, type, default value, and remote manageability.
 *
 * Each setting is declared once, deriving typed reading, writing, JSON serialization,
 * and remote input validation.
 *
 * `isRemote` and `isSensitive` define security boundaries:
 * - `isSensitive` (PIN, API keys) never leaves the device.
 * - `!isRemote` settings cannot be overwritten from external configuration payloads
 *   (e.g., launch counters, onboarding state).
 */
sealed class Setting<T>(
    val key: String,
    val defaultValue: T,
    val isRemote: Boolean,
    val isSensitive: Boolean
) {
    /** Stored value, or default value. Cross-setting invariants are handled in [SettingsInvariants]. */
    abstract fun readRaw(p: Preferences): T

    abstract fun write(p: MutablePreferences, value: T)

    /** Converts a JSON value to the setting's type, or `null` if invalid. */
    abstract fun fromJson(raw: Any?): T?

    /** Serializable representation. */
    open fun toJson(value: T): Any? = value

    /** Bounds checking and invalid value correction. Applied during both read and write. */
    open fun sanitize(value: T): T = value

    /**
     * Effective sanitized value of this setting.
     *
     * RB-07: [readRaw] is an unchecked cast underneath. `Preferences.Key` equality is by name only,
     * so a value stored under this key with another type -- an older build that declared the key
     * differently, a future key-type change, a hand-edited file -- comes back as the wrong class and
     * the ClassCastException surfaces at the first typed use. In a settings flow that killed the
     * collector, and several of those run unguarded at startup: a latent crash loop.
     *
     * Now only this one setting falls back to its default; every other key in the same snapshot
     * still reads normally. The stored value is left untouched, and the next write of this setting
     * replaces it with one of the right type.
     */
    fun read(p: Preferences): T = try {
        sanitize(readRaw(p))
    } catch (e: ClassCastException) {
        // Once per key and process: this runs on every emission of every collector of the key.
        if (reportedTypeMismatches.add(key)) {
            Log.w(TAG, "Stored value of setting '$key' has an unexpected type; using its default", e)
        }
        sanitize(defaultValue)
    }

    override fun toString(): String = key

    private companion object {
        const val TAG = "Setting"

        // Not ConcurrentHashMap.newKeySet(): that is API 24, and minSdk is 23.
        val reportedTypeMismatches: MutableSet<String> =
            Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    }
}

class BooleanSetting(
    key: String,
    defaultValue: Boolean,
    isRemote: Boolean = true,
    isSensitive: Boolean = false
) : Setting<Boolean>(key, defaultValue, isRemote, isSensitive) {
    private val prefKey = booleanPreferencesKey(key)
    override fun readRaw(p: Preferences): Boolean = p[prefKey] ?: defaultValue
    override fun write(p: MutablePreferences, value: Boolean) { p[prefKey] = value }
    override fun fromJson(raw: Any?): Boolean? = raw as? Boolean
}

class IntSetting(
    key: String,
    defaultValue: Int,
    isRemote: Boolean = true,
    isSensitive: Boolean = false,
    private val sanitizer: (Int) -> Int = { it }
) : Setting<Int>(key, defaultValue, isRemote, isSensitive) {
    private val prefKey = intPreferencesKey(key)
    override fun readRaw(p: Preferences): Int = p[prefKey] ?: defaultValue
    override fun write(p: MutablePreferences, value: Int) { p[prefKey] = value }
    override fun fromJson(raw: Any?): Int? = (raw as? Number)?.toInt()
    override fun sanitize(value: Int): Int = sanitizer(value)
}

/**
 * Integer setting that can be unconfigured. `null` does not mean zero;
 * for volumes, it signifies "caregiver has not chosen a custom level", falling back to system max.
 */
class OptionalIntSetting(
    key: String,
    isRemote: Boolean = true,
    isSensitive: Boolean = false
) : Setting<Int?>(key, null, isRemote, isSensitive) {
    private val prefKey = intPreferencesKey(key)
    override fun readRaw(p: Preferences): Int? = p[prefKey]
    override fun write(p: MutablePreferences, value: Int?) {
        if (value != null) p[prefKey] = value else p.remove(prefKey)
    }
    override fun fromJson(raw: Any?): Int? = (raw as? Number)?.toInt()
}

class FloatSetting(
    key: String,
    defaultValue: Float,
    isRemote: Boolean = true,
    isSensitive: Boolean = false,
    private val sanitizer: (Float) -> Float = { it }
) : Setting<Float>(key, defaultValue, isRemote, isSensitive) {
    private val prefKey = floatPreferencesKey(key)
    override fun readRaw(p: Preferences): Float = p[prefKey] ?: defaultValue
    override fun write(p: MutablePreferences, value: Float) { p[prefKey] = value }
    override fun fromJson(raw: Any?): Float? = (raw as? Number)?.toFloat()
    override fun sanitize(value: Float): Float = sanitizer(value)
}

class LongSetting(
    key: String,
    defaultValue: Long,
    isRemote: Boolean = true,
    isSensitive: Boolean = false
) : Setting<Long>(key, defaultValue, isRemote, isSensitive) {
    private val prefKey = longPreferencesKey(key)
    override fun readRaw(p: Preferences): Long = p[prefKey] ?: defaultValue
    override fun write(p: MutablePreferences, value: Long) { p[prefKey] = value }
    override fun fromJson(raw: Any?): Long? = (raw as? Number)?.toLong()
}

class StringSetting(
    key: String,
    defaultValue: String,
    isRemote: Boolean = true,
    isSensitive: Boolean = false,
    private val sanitizer: (String) -> String = { it }
) : Setting<String>(key, defaultValue, isRemote, isSensitive) {
    private val prefKey = stringPreferencesKey(key)
    override fun readRaw(p: Preferences): String = p[prefKey] ?: defaultValue
    override fun write(p: MutablePreferences, value: String) { p[prefKey] = value }
    override fun fromJson(raw: Any?): String? = raw as? String
    override fun sanitize(value: String): String = sanitizer(value)
}

class OptionalStringSetting(
    key: String,
    isRemote: Boolean = true,
    isSensitive: Boolean = false
) : Setting<String?>(key, null, isRemote, isSensitive) {
    private val prefKey = stringPreferencesKey(key)
    override fun readRaw(p: Preferences): String? = p[prefKey]
    override fun write(p: MutablePreferences, value: String?) {
        if (value != null) p[prefKey] = value else p.remove(prefKey)
    }
    override fun fromJson(raw: Any?): String? = raw as? String
}

/** Unordered set of package names (apps permitted by the administrator). */
class SetSetting(
    key: String,
    isRemote: Boolean = true,
    isSensitive: Boolean = false
) : Setting<Set<String>>(key, emptySet(), isRemote, isSensitive) {
    private val prefKey = stringSetPreferencesKey(key)
    override fun readRaw(p: Preferences): Set<String> = p[prefKey] ?: defaultValue
    override fun write(p: MutablePreferences, value: Set<String>) { p[prefKey] = value }
    override fun toJson(value: Set<String>): Any = JSONArray(value.toList())
    override fun fromJson(raw: Any?): Set<String>? = stringListFromJson(raw)?.toSet()
}

/**
 * ORDERED list of packages, stored as newline-delimited text.
 * The order represents screen layout order (left-to-right).
 */
class OrderedListSetting(
    key: String,
    isRemote: Boolean = true,
    isSensitive: Boolean = false
) : Setting<List<String>>(key, emptyList(), isRemote, isSensitive) {
    private val prefKey = stringPreferencesKey(key)
    override fun readRaw(p: Preferences): List<String> =
        p[prefKey]?.split("\n")?.filter { it.isNotBlank() }?.distinct() ?: defaultValue
    override fun write(p: MutablePreferences, value: List<String>) {
        p[prefKey] = value.distinct().joinToString("\n")
    }
    override fun sanitize(value: List<String>): List<String> = value.filter { it.isNotBlank() }.distinct()
    override fun toJson(value: List<String>): Any = JSONArray(value)
    override fun fromJson(raw: Any?): List<String>? = stringListFromJson(raw)
}

private fun stringListFromJson(raw: Any?): List<String>? = when (raw) {
    is JSONArray -> buildList {
        for (i in 0 until raw.length()) {
            val item = raw.opt(i)
            if (item !is String) return null
            add(item)
        }
    }
    is Collection<*> -> raw.map { it as? String ?: return null }
    else -> null
}
