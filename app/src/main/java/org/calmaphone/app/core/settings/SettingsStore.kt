package org.calmaphone.app.core.settings

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import org.calmaphone.app.core.di.AppContainerProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import kotlin.properties.ReadOnlyProperty
import kotlin.reflect.KProperty

/** Name of the one preferences file every setting lives in. A contract with deployed devices. */
internal const val SETTINGS_DATASTORE_NAME = "logical_phone_prefs"

private const val DATASTORE_TAG = "SettingsDataStore"

/**
 * The single Preferences DataStore repository for the application.
 * All settings reads and writes pass through here.
 *
 * T-132: this used to be `by preferencesDataStore(name, corruptionHandler)`. The delegate below is
 * the same thing -- one process-wide instance, created from the application context on first use,
 * over the same `logical_phone_prefs` file on the same IO scope -- written out so that the corruption
 * handler can reach a [Context] and leave the "settings were reset" marker (RB-05).
 */
val Context.dataStore: DataStore<Preferences> by SettingsDataStoreDelegate

private object SettingsDataStoreDelegate : ReadOnlyProperty<Context, DataStore<Preferences>> {
    private val instances = java.util.WeakHashMap<Context, DataStore<Preferences>>()

    override fun getValue(thisRef: Context, property: KProperty<*>): DataStore<Preferences> {
        val applicationContext = thisRef.applicationContext ?: thisRef
        return synchronized(this) {
            instances.getOrPut(applicationContext) {
                createSettingsDataStore(
                    resetMarker = SettingsResetMarker.forContext(applicationContext)
                ) { applicationContext.preferencesDataStoreFile(SETTINGS_DATASTORE_NAME) }
            }
        }
    }
}

/** Builds a settings DataStore over [produceFile]; the app's own is [Context.dataStore]. */
internal fun createSettingsDataStore(
    resetMarker: SettingsResetMarker,
    scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    produceFile: () -> File
): DataStore<Preferences> = PreferenceDataStoreFactory.create(
    corruptionHandler = settingsCorruptionHandler(resetMarker),
    scope = scope,
    produceFile = produceFile
)

/**
 * U-04: a corrupt preferences file must not brick the device.
 *
 * DataStore's documented behaviour on a truncated or malformed file is to throw
 * CorruptionException on every read. Every reader here is on a boot path -- the launcher's
 * first composition waits on ONBOARDING_COMPLETED -- so that exception meant a Home screen that
 * never resolved, on a device under lock task with no way out: unrecoverable without a factory
 * reset. Starting from empty preferences loses the caregiver's settings, which is bad; a phone
 * that cannot boot is worse, and the settings can be reconfigured.
 *
 * RB-05: but not silently. The PIN is back to 1234 and the onboarding wizard is back in front of the
 * senior, so the replacement is recorded in [SettingsResetMarker] and the Admin health banner tells
 * the caregiver (see [SettingsStore.health]).
 */
internal fun settingsCorruptionHandler(resetMarker: SettingsResetMarker): ReplaceFileCorruptionHandler<Preferences> =
    ReplaceFileCorruptionHandler { e ->
        Log.e(DATASTORE_TAG, "The settings file is corrupt; replacing it with factory settings", e)
        // TODO(T-130): count this reset in the crash-loop guard's safe-mode heuristics; the marker
        // already keeps the count and time for it (SettingsResetMarker.read()).
        resetMarker.record(e)
        emptyPreferences()
    }

/** Origin of a bulk configuration payload. */
enum class SettingsOrigin {
    /** A local backup generated on this device. */
    LOCAL_BACKUP,

    /**
     * Remote configuration whose authenticity and integrity have been verified by the caller.
     */
    VERIFIED_REMOTE
}

enum class RejectionReason {
    /** Setting key is not in [SettingsCatalog]; may belong to a newer version. */
    UNKNOWN_KEY,

    /** Value does not match setting type. */
    INVALID_TYPE,

    /** Setting describes local hardware state or sensitive credentials; cannot be set remotely. */
    NOT_REMOTELY_EDITABLE,

    /** Payload is not valid JSON or lacks expected structure. */
    INVALID_DOCUMENT,

    /** Originates from a schema newer than this app version supports. */
    INCOMPATIBLE_SCHEMA
}

data class Rejection(val key: String, val reason: RejectionReason)

data class ProposedChange(val setting: Setting<*>, val current: Any?, val new: Any?)

/**
 * Evaluation of a configuration payload before applying changes.
 */
data class SettingsPlan(
    val schema: Int,
    val compatible: Boolean,
    val changes: List<ProposedChange>,
    val rejections: List<Rejection>
) {
    val hasChanges: Boolean get() = compatible && changes.isNotEmpty()
}

data class ImportResult(
    val plan: SettingsPlan,
    val applied: Boolean
)

/**
 * Unified entry point for application configuration: typed read, write,
 * serialization, and bulk atomic application.
 *
 * T-132 resilience contract, in one place:
 *  - Typed reads ([flow], [read], [now], [snapshots]) never complete and never throw an
 *    IOException at a caller. A failing read is retried with capped exponential backoff
 *    ([ReadRetryPolicy]) while readers keep the last good snapshot (RB-04). [export] and [planFrom]
 *    are the deliberate exception: they read the file itself and let the error through, because a
 *    backup or an import diff built on fallback values would pass for a real one.
 *  - Writes never throw an IOException at a caller. A failed write is logged and recorded in
 *    [health], which the Admin health banner shows (RB-06).
 *  - A corrupt file is replaced and the replacement is recorded in [health] (RB-05).
 *  - A stored value of the wrong type reads as that one setting's default (RB-07, see [Setting.read]).
 *  - [now] blocks at most once per process (RB-16).
 *
 * @param dataStore the preferences store; a seam so tests can inject a faulting one.
 * @param resetMarker where the corruption handler of [dataStore] records a reset.
 * @param readRetry backoff for failing reads.
 * @param initialReadTimeoutMs how long [now] may block the first time, before any snapshot exists.
 */
class SettingsStore(
    context: Context,
    private val scope: CoroutineScope = (context.applicationContext as? AppContainerProvider)?.containerOrNull?.appScope
        ?: CoroutineScope(Dispatchers.IO + SupervisorJob()),
    private val dataStore: DataStore<Preferences> = context.dataStore,
    private val resetMarker: SettingsResetMarker = SettingsResetMarker.forContext(context),
    private val readRetry: ReadRetryPolicy = ReadRetryPolicy(),
    private val initialReadTimeoutMs: Long = INITIAL_READ_TIMEOUT_MS,
    private val clock: () -> Long = System::currentTimeMillis
) {

    private companion object {
        const val TAG = "SettingsStore"

        /** How long the very first [now] may block the calling (often main) thread. */
        const val INITIAL_READ_TIMEOUT_MS = 300L
    }

    /**
     * The newest snapshot DataStore has actually produced -- never a fallback. Serves [now], and is
     * the "last good snapshot" failing readers are given while their read is retried.
     */
    private val cache = AtomicReference<Preferences?>(null)

    /**
     * RB-16: what [now] serves after its one blocking read timed out, until [cache] fills.
     *
     * The timed-out read used to be answered with empty preferences and forgotten, so every later
     * [now] blocked the main thread for another 300 ms. It is empty preferences, i.e. every setting
     * at its catalog default -- for the volume targets that is `null`, "the caregiver has not chosen
     * a level", never a made-up level -- and it is replaced as soon as the long-lived collector below
     * delivers the real snapshot. That collector is the asynchronous refresh.
     */
    @Volatile
    private var provisional: Preferences? = null

    private val _health = MutableStateFlow(SettingsHealth())

    /** State of the settings storage itself, for the Admin health banner (T-132). */
    val health: StateFlow<SettingsHealth> = _health.asStateFlow()

    /**
     * Every read goes through here, so an IOException cannot escape into a caller on the boot path.
     *
     * U-04 turned a read error into `emit(emptyPreferences())` from a `catch`, which kept the boot
     * path alive but COMPLETED the flow: one transient read error stopped every collector of every
     * setting for the rest of the process, frozen at the defaults -- call filter, volume targets and
     * Home layout included (RB-04). Now the failed read is retried instead, forever, with capped
     * backoff, and in the meantime readers are given the last good snapshot (empty only if there
     * has never been one, so a boot-path reader still gets an answer rather than a hang).
     */
    private val prefsFlow: Flow<Preferences> = preferences(emitFallback = true)

    init {
        scope.launch {
            var firstSnapshot = true
            // Genuine snapshots only: a fallback must never be mistaken for what is on disk.
            preferences(emitFallback = false).collect { prefs ->
                cache.set(prefs)
                if (firstSnapshot) {
                    firstSnapshot = false
                    // Any corruption was handled while producing this first snapshot.
                    refreshResetStatus()
                }
            }
        }
    }

    /**
     * [dataStore]'s data, retried on IOException with backoff instead of failing.
     *
     * With [emitFallback], each failure first hands the collector the last good snapshot (or
     * catalog defaults if there never was one) unless it already has exactly that, so a first()
     * caller is answered immediately and a long-lived collector keeps its real values. A
     * legitimately empty snapshot -- a fresh install, or settings just cleared -- is a genuine
     * emission like any other and is never masked by an older one.
     */
    private fun preferences(emitFallback: Boolean): Flow<Preferences> = flow {
        var consecutiveFailures = 0
        var lastEmitted: Preferences? = null
        emitAll(
            dataStore.data
                .onEach { prefs ->
                    lastEmitted = prefs
                    cache.set(prefs)
                    if (consecutiveFailures > 0) {
                        consecutiveFailures = 0
                        onReadRecovered()
                    }
                }
                .retryWhen { cause, _ ->
                    if (cause !is IOException) return@retryWhen false
                    consecutiveFailures++
                    onReadFailure(cause, consecutiveFailures)
                    if (emitFallback) {
                        val fallback = cache.get() ?: lastEmitted ?: emptyPreferences()
                        if (fallback != lastEmitted) {
                            lastEmitted = fallback
                            emit(fallback)
                        }
                    }
                    delay(readRetry.delayForFailure(consecutiveFailures))
                    true
                }
        )
    }

    private fun onReadFailure(cause: IOException, consecutiveFailures: Int) {
        if (consecutiveFailures == 1) {
            Log.e(TAG, "Could not read settings; using the last good values and retrying", cause)
        } else {
            Log.w(TAG, "Settings still unreadable after $consecutiveFailures attempts: ${cause.message}")
        }
        _health.update { if (it.readsFailing) it else it.copy(readsFailing = true) }
    }

    private fun onReadRecovered() {
        Log.i(TAG, "Settings readable again")
        _health.update { if (it.readsFailing) it.copy(readsFailing = false) else it }
        // The read that recovered may be the one that found and replaced a corrupt file.
        scope.launch { refreshResetStatus() }
    }

    private fun refreshResetStatus() {
        val record = resetMarker.read()?.takeUnless { it.acknowledged }
        _health.update { if (it.reset == record) it else it.copy(reset = record) }
    }

    internal fun currentPrefs(): Preferences {
        cache.get()?.let { return it }
        provisional?.let { return it }

        val snapshot = try {
            runBlocking(Dispatchers.IO) {
                withTimeoutOrNull(initialReadTimeoutMs) {
                    dataStore.data.first()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed reading the initial preferences snapshot", e)
            null
        }
        if (snapshot != null) {
            cache.compareAndSet(null, snapshot)
            return cache.get() ?: snapshot
        }

        Log.w(TAG, "Initial preferences snapshot not ready; serving catalog defaults until it is")
        return emptyPreferences().also { provisional = it }
    }

    // --- Health -------------------------------------------------------------------------------

    /** The caregiver has seen the "settings were reset" warning (RB-05). */
    fun acknowledgeSettingsReset() {
        _health.update { it.copy(reset = null) }
        scope.launch {
            resetMarker.acknowledge()
            refreshResetStatus()
        }
    }

    /** The caregiver has seen the "a change could not be saved" warning (RB-06). */
    fun acknowledgeWriteFailure() {
        _health.update { it.copy(lastWriteFailureAtMs = null, lastWriteFailureKey = null) }
    }

    // --- Read ---------------------------------------------------------------------------------

    fun <T> flow(setting: Setting<T>): Flow<T> =
        prefsFlow.map { valueIn(it, setting) }.distinctUntilChanged()

    /** Current value without waiting for async DataStore emission. Used for first-frame rendering. */
    fun <T> now(setting: Setting<T>): T = valueIn(currentPrefs(), setting)

    suspend fun <T> read(setting: Setting<T>): T = valueIn(prefsFlow.first(), setting)

    /**
     * Whole-preferences snapshots with the same resilience as [flow], for a consumer that derives
     * state from several settings at once (FeatureStateManager). Never completes.
     */
    fun snapshots(): Flow<Preferences> = prefsFlow

    private fun <T> valueIn(p: Preferences, setting: Setting<T>): T =
        SettingsInvariants.onRead(setting, setting.read(p), p)

    // --- Write --------------------------------------------------------------------------------
    //
    // RB-06: `DataStore.edit` throws IOException on a full disk, and around 150 UI `launch` sites
    // write settings without a handler -- including senior paths and the first-config write at
    // startup, where a crash is a Device Owner boot loop. Every write below goes through [persist],
    // which logs, records the failure in [health] for the caregiver, and returns normally.

    suspend fun <T> set(setting: Setting<T>, value: T) {
        persist(setting.key) { p -> write(p, setting, value) }
    }

    /**
     * Reads and writes within the SAME transaction (useful for counters).
     *
     * Returns the value now stored: the new one, or -- if the write failed -- the unchanged one.
     */
    suspend fun <T> update(setting: Setting<T>, block: (T) -> T): T {
        var result = setting.defaultValue
        val saved = persist(setting.key) { p ->
            result = block(valueIn(p, setting))
            write(p, setting, result)
        }
        return if (saved) result else read(setting)
    }

    /**
     * Applies multiple settings atomically within a single transaction.
     */
    suspend fun apply(values: Map<Setting<*>, Any?>) {
        applyAll(values)
    }

    /** Direct write for raw preferences not part of the catalog (e.g. PIN hash). */
    suspend fun edit(block: (MutablePreferences) -> Unit) {
        persist("raw preferences edit") { block(it) }
    }

    /** [apply], reporting whether the transaction was stored. */
    private suspend fun applyAll(values: Map<Setting<*>, Any?>): Boolean {
        if (values.isEmpty()) return true
        return persist(values.keys.joinToString(",") { it.key }) { p ->
            values.forEach { (setting, value) -> writeUntyped(p, setting, value) }
        }
    }

    /**
     * The one place a DataStore transaction is committed. Returns whether it was stored.
     *
     * Only IOException is absorbed: it is what a full or failing disk produces. Anything else is a
     * programming error and still surfaces.
     */
    private suspend fun persist(what: String, transform: suspend (MutablePreferences) -> Unit): Boolean =
        try {
            val updated = dataStore.edit(transform)
            cache.set(updated)
            true
        } catch (e: IOException) {
            Log.e(TAG, "Could not save settings ($what); the change was not stored", e)
            _health.update { it.copy(lastWriteFailureAtMs = clock(), lastWriteFailureKey = what) }
            false
        }

    private fun <T> write(p: MutablePreferences, setting: Setting<T>, value: T) {
        val sanitized = setting.sanitize(value)
        setting.write(p, sanitized)
        SettingsInvariants.onWrite(setting, sanitized, p)
    }

    @Suppress("UNCHECKED_CAST")
    private fun writeUntyped(p: MutablePreferences, setting: Setting<*>, value: Any?) {
        write(p, setting as Setting<Any?>, value)
    }

    // --- Serialization ------------------------------------------------------------------------

    /**
     * Complete JSON configuration export, excluding sensitive credentials (PIN, API keys).
     */
    suspend fun export(): String {
        // A genuine read on purpose (see the class doc): not the retrying, fallback-carrying flow.
        val p = dataStore.data.first()
        val settings = JSONObject()
        SettingsCatalog.ALL.filterNot { it.isSensitive }.forEach { setting ->
            settings.put(setting.key, toJsonUntyped(setting, valueUntyped(p, setting)) ?: JSONObject.NULL)
        }
        return JSONObject()
            .put("schema", SettingsCatalog.SCHEMA_VERSION)
            .put("settings", settings)
            .toString(2)
    }

    /**
     * Evaluates what [document] would do without applying any changes.
     */
    suspend fun planFrom(document: String): SettingsPlan {
        val root = try {
            JSONObject(document)
        } catch (e: JSONException) {
            return SettingsPlan(0, false, emptyList(), listOf(Rejection("(document)", RejectionReason.INVALID_DOCUMENT)))
        }

        val schema = if (root.has("schema")) root.optInt("schema", 0) else root.optInt("esquema", 0)
        val settingsJson = root.optJSONObject("settings") ?: root.optJSONObject("ajustes")
            ?: return SettingsPlan(schema, false, emptyList(), listOf(Rejection("(document)", RejectionReason.INVALID_DOCUMENT)))

        if (schema <= 0 || schema > SettingsCatalog.SCHEMA_VERSION) {
            return SettingsPlan(schema, false, emptyList(), listOf(Rejection("(document)", RejectionReason.INCOMPATIBLE_SCHEMA)))
        }

        val p = dataStore.data.first()
        val changes = mutableListOf<ProposedChange>()
        val rejections = mutableListOf<Rejection>()

        settingsJson.keys().forEach { key ->
            val setting = SettingsCatalog.byKey(key)
            when {
                setting == null -> rejections.add(Rejection(key, RejectionReason.UNKNOWN_KEY))
                !setting.isRemote || setting.isSensitive -> rejections.add(Rejection(key, RejectionReason.NOT_REMOTELY_EDITABLE))
                else -> {
                    val raw = settingsJson.get(key).takeIf { it != JSONObject.NULL }
                    val converted = fromJsonUntyped(setting, raw)
                    if (converted == null && !(raw == null && setting.defaultValue == null)) {
                        rejections.add(Rejection(key, RejectionReason.INVALID_TYPE))
                    } else {
                        val sanitized = sanitizeUntyped(setting, converted)
                        val current = valueUntyped(p, setting)
                        if (current != sanitized) changes.add(ProposedChange(setting, current, sanitized))
                    }
                }
            }
        }

        return SettingsPlan(schema, true, changes, rejections)
    }

    /**
     * Atomically imports and applies a configuration document.
     */
    suspend fun importFrom(document: String, origin: SettingsOrigin): ImportResult {
        val plan = planFrom(document)
        if (!plan.hasChanges) return ImportResult(plan, applied = false)
        val stored = applyAll(plan.changes.associate { it.setting to it.new })
        return ImportResult(plan, applied = stored)
    }

    @Suppress("UNCHECKED_CAST")
    private fun valueUntyped(p: Preferences, setting: Setting<*>): Any? =
        valueIn(p, setting as Setting<Any?>)

    @Suppress("UNCHECKED_CAST")
    private fun toJsonUntyped(setting: Setting<*>, value: Any?): Any? =
        (setting as Setting<Any?>).toJson(value)

    private fun fromJsonUntyped(setting: Setting<*>, raw: Any?): Any? = setting.fromJson(raw)

    @Suppress("UNCHECKED_CAST")
    private fun sanitizeUntyped(setting: Setting<*>, value: Any?): Any? =
        (setting as Setting<Any?>).sanitize(value)
}
