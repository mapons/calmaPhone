package org.calmaphone.app.core.policy.features

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.datastore.preferences.core.Preferences
import org.calmaphone.app.core.settings.Setting
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsInvariants
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.licensing.model.EntitlementState
import org.calmaphone.app.core.policy.features.model.FeatureDefinition
import org.calmaphone.app.core.policy.features.model.FeatureState
import org.calmaphone.app.core.policy.features.model.FeatureToggleResult
import org.calmaphone.app.core.policy.features.model.FeaturesConfigurationSnapshot
import org.calmaphone.app.core.policy.features.model.PermissionDefinition
import org.calmaphone.app.core.policy.features.model.RemoteImportResult
import org.calmaphone.app.core.policy.features.model.RemoteToggleResult
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/**
 * Centralized, serializable state manager for features and permissions.
 * Implements cascading permission evaluation, Pinned Mode constraints,
 * and the strict Cloud Remote activation rule.
 *
 * @param entitlement what the device is entitled to (M-06). A feature the catalog marks as
 *   Premium reads as [FeatureState.isPremiumLocked] whenever this says Premium is not unlocked.
 *   The default never locks anything, which is right for the callers that construct this manager
 *   without an entitlement source (tests, and the fallback paths in screens).
 */
class FeatureStateManager(
    context: Context,
    private val store: SettingsStore = SettingsStore(context),
    catalog: FeatureCatalog = FeatureCatalogParser.loadFromAssets(
        context,
        excludedFeatureIds = org.calmaphone.app.core.policy.Distribution.unsupportedFeatureIds,
        excludedPermissionIds = org.calmaphone.app.core.policy.Distribution.unsupportedPermissionIds
    ),
    private val evaluator: SystemPermissionEvaluator = SystemPermissionEvaluator(context),
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    entitlement: Flow<EntitlementState> = flowOf(EntitlementState.Unknown),
    private val calmaWaHealthProbe: org.calmaphone.app.core.policy.features.health.ICalmaWaHealthProbe? =
        org.calmaphone.app.core.policy.features.health.ICalmaWaHealthProbe.getInstance(context)
) : IFeatureStateManager {

    override var catalog: FeatureCatalog = catalog
        private set

    override fun reResolveCatalogStrings(context: Context) {
        val resolver = FeatureCatalogParser.StringResolver.of(context)
        catalog = catalog.withResolvedStrings(resolver)
    }

    @Volatile
    private var cachedPrefs: Preferences? = null

    /** B-14: one recompute at a time; see [recomputeFeatureStates]. */
    private val recomputeLock = Any()

    @Volatile
    private var cachedEntitlement: EntitlementState = EntitlementState.Unknown

    private val _featureStatesFlow = MutableStateFlow<Map<String, FeatureState>>(computeInitialStateFromCatalog())
    override val featureStatesFlow: StateFlow<Map<String, FeatureState>> = _featureStatesFlow.asStateFlow()

    private companion object {
        const val TAG = "FeatureStateManager"
    }

    /** The DataStore observation, so it can be stopped. */
    private var observerJob: Job? = null

    /**
     * The preferences, with exactly the resilience SettingsStore gives its own readers.
     *
     * This manager read `context.dataStore.data` directly, so a transient read error -- a disk
     * problem, the file removed underneath -- escaped the collector below as an uncaught coroutine
     * exception. The process is the HOME app: that is a boot crash loop on a kiosk device (U-04).
     * The U-04 fix was a `catch` that emitted empty preferences, which COMPLETED this flow: after one
     * transient error the feature states stayed frozen for the life of the process (RB-04). The
     * store's snapshots retry with backoff and never complete, and while a read is failing they
     * carry the last good snapshot rather than defaults. Reading them from [store] also means this
     * manager sees the same DataStore the store writes to, by construction rather than by
     * coincidence.
     */
    private val safePrefs: Flow<Preferences> = store.snapshots()

    /** Last line of defence for the collector: log, never kill the launcher over a settings read. */
    private val uncaught = CoroutineExceptionHandler { _, e ->
        Log.e(TAG, "Feature state observation failed; feature states stay as last computed", e)
    }

    init {
        // Reactive non-blocking observation of DataStore changes
        observerJob = scope.launch(uncaught) {
            // M-01: fold any legacy `feature_enabled_*` value into its declared setting first.
            // A device updating from a build that wrote those keys has the caregiver's real
            // intent stored there, and after this change nothing would ever read it again.
            migrateLegacyFeatureKeys()

            combine(
                safePrefs,
                entitlement,
                calmaWaHealthProbe?.healthStateFlow ?: flowOf(org.calmaphone.app.core.policy.features.health.CalmaWaHealthState.Healthy)
            ) { prefs, state, _ -> prefs to state }
                .collect { (prefs, state) ->
                    cachedPrefs = prefs
                    cachedEntitlement = state
                    recomputeFeatureStates()
                }
        }
    }

    private suspend fun migrateLegacyFeatureKeys() {
        if (!FeatureSettings.needsMigration(safePrefs.first())) return
        store.edit { FeatureSettings.migrateLegacyKeys(it) }
    }

    /**
     * Stops observing settings and releases the coroutine scope.
     *
     * This collector runs forever by design -- the app lives forever -- but "forever" used to mean
     * "until the process dies", with nothing able to stop it. That made this manager impossible to
     * construct and discard, which is not merely untidy: it is why warming the catalog up at
     * startup could not be shipped (C-06). Ownership of a background collector belongs with
     * whoever created it.
     */
    override fun close() {
        observerJob?.cancel()
        observerJob = null
        scope.cancel()
    }

    private fun computeInitialStateFromCatalog(): Map<String, FeatureState> {
        val manufacturer = Build.MANUFACTURER
        val newStates = mutableMapOf<String, FeatureState>()

        catalog.features.values.forEach { feature ->
            val effectivePerms = feature.getEffectiveRequiredPermissions(manufacturer)
            val missingPermList = effectivePerms.mapNotNull { permId ->
                val permDef = catalog.getPermission(permId)
                if (permDef != null && !evaluator.isPermissionGranted(permDef, emptySet())) {
                    permDef
                } else {
                    null
                }
            }

            newStates[feature.id] = FeatureState(
                featureId = feature.id,
                isEnabled = feature.enabledByDefault,
                isGated = missingPermList.isNotEmpty(),
                missingPermissions = missingPermList.map { it.id },
                blockedByConstraint = false,
                constraintReason = null,
                hasProblem = false
            )
        }
        return newStates
    }

    private fun getPrefsNow(): Preferences? = cachedPrefs ?: store.currentPrefs().also { cachedPrefs = it }

    /**
     * Reads a catalog setting from a preferences snapshot, invariants included.
     *
     * Going through [SettingsInvariants] matters most for `PINNING_ENABLED`: it reads as off while
     * anything that hands the senior to another app is on (K-01). Reading the raw key here would
     * have shown the pinned-mode feature enabled while the rest of the app treats it as off.
     */
    private fun <T> valueOf(prefs: Preferences?, setting: Setting<T>): T =
        if (prefs == null) setting.defaultValue
        else SettingsInvariants.onRead(setting, setting.read(prefs), prefs)

    /** Re-reads preferences after a write so callers see the result without awaiting the collector. */
    override suspend fun refreshFromStore() {
        val updated = safePrefs.first()
        cachedPrefs = updated
        recomputeFeatureStates()
    }

    override fun refreshSystemPermissions() {
        calmaWaHealthProbe?.probe()
        cachedPrefs = store.currentPrefs()
        recomputeFeatureStates()
    }

    /**
     * B-14: recomputes run from the DataStore collector, from MainActivity.onResume and after
     * every toggle, on different threads. Each used to capture its own preferences snapshot, spend
     * ~25 permission checks, then overwrite the flow: an older snapshot finishing last reverted a
     * feature the caregiver had just enabled. Serialised, and reading the newest preferences once
     * the lock is held, the last writer is always the newest state.
     */
    private fun recomputeFeatureStates() = synchronized(recomputeLock) {
        val prefs = cachedPrefs ?: store.currentPrefs().also { cachedPrefs = it }
        computeAndPublish(prefs)
    }

    private fun computeAndPublish(prefs: Preferences?) {
        val acknowledgedOem = valueOf(prefs, SettingsCatalog.ACKNOWLEDGED_OEM_PERMISSIONS)
        val permanentlyDenied = valueOf(prefs, SettingsCatalog.PERMANENTLY_DENIED_PERMISSIONS)
        val manufacturer = Build.MANUFACTURER

        val newStates = mutableMapOf<String, FeatureState>()

        catalog.features.values.forEach { feature ->
            val setting = FeatureSettings.settingFor(feature.id)
            val isEnabledPref = when {
                setting == null -> feature.enabledByDefault
                // Before the first DataStore emission (a refresh in the first milliseconds of the
                // process) the catalog's word stands, exactly as in the initial state: falling
                // through to the setting's own default here made an early refresh flip a feature
                // the catalog declares off.
                prefs == null -> feature.enabledByDefault
                else -> valueOf(prefs, setting)
            }

            val effectivePerms = feature.getEffectiveRequiredPermissions(manufacturer)
            val missingPermList = effectivePerms.mapNotNull { permId ->
                val permDef = catalog.getPermission(permId)
                if (permDef != null && !evaluator.isPermissionGranted(permDef, acknowledgedOem)) {
                    permDef
                } else {
                    null
                }
            }

            var blockedByConstraint = false
            var constraintReason: String? = null

            if (feature.requiresNoExternalApps) {
                val conflicts = pinningConflicts(prefs)
                if (conflicts.isNotEmpty()) {
                    blockedByConstraint = true
                    constraintReason = conflicts.joinToString(",") { it.name }
                }
            }

            val isDegraded: Boolean
            val degradedReason: String?
            if (feature.id == "feature_calma_wa") {
                val health = calmaWaHealthProbe?.currentHealthState ?: org.calmaphone.app.core.policy.features.health.CalmaWaHealthState.Healthy
                if (health is org.calmaphone.app.core.policy.features.health.CalmaWaHealthState.Degraded) {
                    isDegraded = true
                    degradedReason = health.reason.name
                } else {
                    isDegraded = false
                    degradedReason = null
                }
            } else {
                isDegraded = false
                degradedReason = null
            }

            val isGated = missingPermList.isNotEmpty()
            val hasProblem = missingPermList.any { it.id in permanentlyDenied } || isDegraded

            newStates[feature.id] = FeatureState(
                featureId = feature.id,
                isEnabled = isEnabledPref,
                isGated = isGated,
                missingPermissions = missingPermList.map { it.id },
                blockedByConstraint = blockedByConstraint,
                constraintReason = constraintReason,
                hasProblem = hasProblem,
                isPremiumLocked = feature.isPremium && !cachedEntitlement.isPremiumUnlocked,
                isDegraded = isDegraded,
                degradedReason = degradedReason
            )
        }

        _featureStatesFlow.value = newStates
    }

    override fun getSnapshot(): FeaturesConfigurationSnapshot {
        val states = _featureStatesFlow.value
        val featuresMap = states.mapValues { it.value.isEnabled }
        val acknowledgedOem = valueOf(getPrefsNow(), SettingsCatalog.ACKNOWLEDGED_OEM_PERMISSIONS)

        val granted = mutableSetOf<String>()
        val denied = mutableSetOf<String>()

        catalog.permissions.values.forEach { perm ->
            if (evaluator.isPermissionGranted(perm, acknowledgedOem)) {
                granted.add(perm.id)
            } else {
                denied.add(perm.id)
            }
        }

        return FeaturesConfigurationSnapshot(
            schemaVersion = catalog.schemaVersion,
            timestamp = System.currentTimeMillis(),
            features = featuresMap,
            grantedPermissions = granted,
            deniedPermissions = denied
        )
    }

    override fun getFeatureState(featureId: String): FeatureState {
        return _featureStatesFlow.value[featureId] ?: FeatureState(
            featureId = featureId,
            isEnabled = false,
            isGated = true,
            missingPermissions = emptyList()
        )
    }

    override fun isFeatureActive(featureId: String): Boolean {
        val state = getFeatureState(featureId)
        return state.isFullyActive
    }

    override fun getMissingPermissions(featureId: String): List<PermissionDefinition> {
        val feature = catalog.getFeature(featureId) ?: return emptyList()
        val acknowledgedOem = valueOf(getPrefsNow(), SettingsCatalog.ACKNOWLEDGED_OEM_PERMISSIONS)
        val effectivePerms = feature.getEffectiveRequiredPermissions(Build.MANUFACTURER)

        return effectivePerms.mapNotNull { permId ->
            val permDef = catalog.getPermission(permId)
            if (permDef != null && !evaluator.isPermissionGranted(permDef, acknowledgedOem)) {
                permDef
            } else {
                null
            }
        }
    }

    override fun isPermissionAvailable(permissionId: String): Boolean {
        val permDef = catalog.getPermission(permissionId) ?: return false
        return evaluator.isPermissionAvailable(permDef)
    }

    override fun isPermissionGranted(permissionId: String): Boolean {
        val permDef = catalog.getPermission(permissionId) ?: return false
        val acknowledgedOem = valueOf(getPrefsNow(), SettingsCatalog.ACKNOWLEDGED_OEM_PERMISSIONS)
        return evaluator.isPermissionGranted(permDef, acknowledgedOem)
    }

    override suspend fun acknowledgeOemPermission(permissionId: String) {
        store.update(SettingsCatalog.ACKNOWLEDGED_OEM_PERMISSIONS) { it + permissionId }
        refreshFromStore()
    }

    override fun isPinnedModeAllowed(): Boolean {
        return isPinnedModeAllowed(getPrefsNow())
    }

    private fun isPinnedModeAllowed(prefs: Preferences?): Boolean = pinningConflicts(prefs).isEmpty()

    /**
     * K-01: everything that hands the senior to another app blocks screen pinning, not just the
     * app drawer. Calma WA opens WhatsApp for every action it offers and Calma Mapa opens Google
     * Maps, so with either on, pinning was lost on the first tap and only ever re-armed if a
     * caregiver opened the admin console.
     */
    private fun pinningConflicts(prefs: Preferences?): Set<org.calmaphone.app.core.policy.PinningPolicy.Conflict> =
        org.calmaphone.app.core.policy.PinningPolicy.conflicts(
            externalAppsEnabled = valueOf(prefs, SettingsCatalog.EXTERNAL_APPS_ENABLED),
            calmaWaEnabled = valueOf(prefs, SettingsCatalog.CALMA_WA_ENABLED),
            calmaMapEnabled = valueOf(prefs, SettingsCatalog.CALMA_MAP_APP_ENABLED),
            userIdentityEnabled = valueOf(prefs, SettingsCatalog.USER_IDENTITY_APP_ENABLED)
        )

    override suspend fun requestToggleFeature(featureId: String, enable: Boolean): FeatureToggleResult {
        val feature = catalog.getFeature(featureId) ?: return FeatureToggleResult.FeatureNotFound(featureId)

        if (!enable) {
            // Disabling is always permitted
            persistFeatureState(featureId, false)
            return FeatureToggleResult.Success(featureId, false)
        }

        // 1. Validate cascading permissions
        val missing = getMissingPermissions(featureId)
        if (missing.isNotEmpty()) {
            return FeatureToggleResult.BlockedByPermissions(featureId, missing.map { it.id })
        }

        // 2. Validate operational constraints
        val conflicts = if (feature.requiresNoExternalApps) pinningConflicts(getPrefsNow()) else emptySet()
        if (conflicts.isNotEmpty()) {
            return FeatureToggleResult.BlockedByConstraint(
                featureId = featureId,
                constraintReason = conflicts.joinToString(",") { it.name }
            )
        }

        // 3. Activate and persist
        persistFeatureState(featureId, true)
        return FeatureToggleResult.Success(featureId, true)
    }

    override suspend fun applyRemoteFeatureToggle(featureId: String, enable: Boolean): RemoteToggleResult {
        val feature = catalog.getFeature(featureId) ?: return RemoteToggleResult.FeatureNotFound(featureId)

        if (!enable) {
            // Remotely disabling is always permitted and safe
            persistFeatureState(featureId, false)
            return RemoteToggleResult.Success(featureId, false)
        }

        // STRICT CLOUD REMOTE RULE:
        // The cloud can ONLY activate a feature if ALL required permissions are already granted locally.
        val missing = getMissingPermissions(featureId)
        if (missing.isNotEmpty()) {
            return RemoteToggleResult.RejectedMissingPermissions(
                featureId = featureId,
                missingPermissions = missing.map { it.id }
            )
        }

        // Validate Pinned Mode constraint
        if (feature.requiresNoExternalApps && !isPinnedModeAllowed()) {
            return RemoteToggleResult.RejectedConstraintViolation(
                featureId = featureId,
                violationReason = "PINNED_MODE_CONFLICT_EXTERNAL_APPS_ACTIVE"
            )
        }

        persistFeatureState(featureId, true)
        return RemoteToggleResult.Success(featureId, true)
    }

    /**
     * M-01: a feature toggle is a settings write like any other, so it goes through
     * [SettingsStore].
     *
     * This used to call `context.dataStore.edit` directly and hand-roll the pinning exclusion,
     * which meant `SettingsInvariants` never saw it: the invariant that withdraws pinning when
     * something that leaves the launcher is switched on (K-01) applied to the admin console and
     * not to the wizard. The store applies both directions for every caller.
     *
     * The hand-rolled branch also emptied `VISIBLE_APPS`, discarding the caregiver's chosen app
     * list rather than merely disabling the drawer that shows it. Turning pinning off did not
     * bring it back. Disabling `EXTERNAL_APPS_ENABLED` -- which the invariant does -- already
     * hides the drawer, and it is reversible.
     */
    private suspend fun persistFeatureState(featureId: String, isEnabled: Boolean) {
        val setting = FeatureSettings.settingFor(featureId) ?: return
        store.set(setting, isEnabled)
        refreshFromStore()
    }

    override fun exportStateToJson(): String {
        val snapshot = getSnapshot()
        val root = JSONObject()
        root.put("schemaVersion", snapshot.schemaVersion)
        root.put("timestamp", snapshot.timestamp)

        val featuresObj = JSONObject()
        snapshot.features.forEach { (id, enabled) ->
            featuresObj.put(id, enabled)
        }
        root.put("features", featuresObj)

        val grantedArr = JSONArray()
        snapshot.grantedPermissions.forEach { grantedArr.put(it) }
        root.put("grantedPermissions", grantedArr)

        val deniedArr = JSONArray()
        snapshot.deniedPermissions.forEach { deniedArr.put(it) }
        root.put("deniedPermissions", deniedArr)

        return root.toString(2)
    }

    override suspend fun importStateFromJson(jsonString: String): RemoteImportResult {
        return try {
            val root = JSONObject(jsonString)
            val featuresObj = root.optJSONObject("features")
                ?: return RemoteImportResult.FormatError("Missing 'features' object in JSON")

            val applied = mutableListOf<String>()
            val rejected = mutableMapOf<String, String>()

            val keys = featuresObj.keys()
            while (keys.hasNext()) {
                val featureId = keys.next()
                val targetEnabled = featuresObj.getBoolean(featureId)

                when (val result = applyRemoteFeatureToggle(featureId, targetEnabled)) {
                    is RemoteToggleResult.Success -> applied.add(featureId)
                    is RemoteToggleResult.RejectedMissingPermissions -> {
                        rejected[featureId] = "Missing required local permissions: ${result.missingPermissions.joinToString()}"
                    }
                    is RemoteToggleResult.RejectedConstraintViolation -> {
                        rejected[featureId] = "Constraint violation: ${result.violationReason}"
                    }
                    is RemoteToggleResult.FeatureNotFound -> {
                        rejected[featureId] = "Feature not recognized"
                    }
                }
            }

            RemoteImportResult.Success(applied, rejected)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            RemoteImportResult.FormatError("JSON format error: ${e.message}")
        }
    }

    override suspend fun markPermissionRequested(permissionId: String, requested: Boolean) {
        store.update(SettingsCatalog.REQUESTED_PERMISSIONS) {
            if (requested) it + permissionId else it - permissionId
        }
        cachedPrefs = safePrefs.first()
    }

    override suspend fun markPermissionRequestedByManifest(manifestPermission: String) {
        val permDef = catalog.permissions.values.find {
            it.resolveManifestPermission(Build.VERSION.SDK_INT) == manifestPermission
        }
        if (permDef != null) {
            markPermissionRequested(permDef.id)
        }
    }

    override fun isPermissionRequested(permissionId: String): Boolean {
        val prefs = getPrefsNow()
        val requested = valueOf(prefs, SettingsCatalog.REQUESTED_PERMISSIONS)
        return permissionId in requested
    }

    override fun isPermissionPermanentlyDenied(permissionId: String): Boolean {
        val prefs = getPrefsNow()
        val permanentlyDenied = valueOf(prefs, SettingsCatalog.PERMANENTLY_DENIED_PERMISSIONS)
        return permissionId in permanentlyDenied
    }

    override suspend fun markPermissionPermanentlyDenied(permissionId: String, denied: Boolean) {
        store.update(SettingsCatalog.PERMANENTLY_DENIED_PERMISSIONS) {
            if (denied) it + permissionId else it - permissionId
        }
        refreshFromStore()
    }

    override suspend fun markPermissionPermanentlyDeniedByManifest(manifestPermission: String, denied: Boolean) {
        val permDef = catalog.permissions.values.find {
            it.resolveManifestPermission(Build.VERSION.SDK_INT) == manifestPermission
        }
        if (permDef != null) {
            markPermissionPermanentlyDenied(permDef.id, denied)
        }
    }
}
