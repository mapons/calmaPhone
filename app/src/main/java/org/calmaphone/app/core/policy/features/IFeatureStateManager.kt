package org.calmaphone.app.core.policy.features

import org.calmaphone.app.core.policy.features.model.FeatureDefinition
import org.calmaphone.app.core.policy.features.model.FeatureState
import org.calmaphone.app.core.policy.features.model.FeatureToggleResult
import org.calmaphone.app.core.policy.features.model.FeaturesConfigurationSnapshot
import org.calmaphone.app.core.policy.features.model.PermissionDefinition
import org.calmaphone.app.core.policy.features.model.RemoteImportResult
import org.calmaphone.app.core.policy.features.model.RemoteToggleResult
import kotlinx.coroutines.flow.StateFlow

/**
 * Contract for centralized dynamic feature and permission management.
 */
interface IFeatureStateManager {

    /** Immutable catalog of feature and permission definitions */
    val catalog: FeatureCatalog

    /**
     * Re-resolves user-facing catalog strings upon locale or configuration change (RB-11 / T-138).
     */
    fun reResolveCatalogStrings(context: android.content.Context) {}

    /** Reactive flow emitting the state map of all features */
    val featureStatesFlow: StateFlow<Map<String, FeatureState>>

    /** Synchronous snapshot of all features and permission states in memory */
    fun getSnapshot(): FeaturesConfigurationSnapshot

    /**
     * Whether this device can grant [permissionId] at all (X-13).
     *
     * Distinct from "not granted": a missing permission is one the caregiver can go and grant, an
     * unavailable one is one they will hunt for and never find. Android Go builds have no
     * notification listener support, so the settings screen has no toggle to offer.
     */
    fun isPermissionAvailable(permissionId: String): Boolean

    /** Retrieves the current evaluated state of a specific feature */
    fun getFeatureState(featureId: String): FeatureState

    /** Checks if a feature is fully active (enabled + permissions granted + no constraint blocks) */
    fun isFeatureActive(featureId: String): Boolean

    /** Retrieves the list of required permissions currently missing for a feature */
    fun getMissingPermissions(featureId: String): List<PermissionDefinition>

    /** Evaluates whether the specified permission is currently granted on the system */
    fun isPermissionGranted(permissionId: String): Boolean

    /** Marks an OEM vendor permission (e.g. autostart) as acknowledged/confirmed by the user */
    suspend fun acknowledgeOemPermission(permissionId: String)

    /**
     * Attempts to enable or disable a feature locally.
     * If permissions are missing, it does not activate and returns [FeatureToggleResult.BlockedByPermissions].
     * If it violates a system constraint (e.g. Pinned Mode with external apps), returns [FeatureToggleResult.BlockedByConstraint].
     */
    suspend fun requestToggleFeature(featureId: String, enable: Boolean): FeatureToggleResult

    /**
     * Remote toggle instruction from the cloud (Cloud Remote Rule).
     * STRICT INVARIANT: The cloud can ONLY activate a feature if ALL required permissions
     * for that feature are already explicitly granted locally on the device.
     */
    suspend fun applyRemoteFeatureToggle(featureId: String, enable: Boolean): RemoteToggleResult

    /**
     * Serializes complete state to a JSON string.
     */
    fun exportStateToJson(): String

    /**
     * Imports and reconciles a remote JSON configuration payload respecting local security invariants.
     */
    suspend fun importStateFromJson(jsonString: String): RemoteImportResult

    /**
     * Forces re-evaluation of system permissions (e.g. upon returning from Android Settings).
     */
    fun refreshSystemPermissions()

    /**
     * Re-reads preferences from the store and recomputes feature states without waiting for the
     * background collector.
     */
    suspend fun refreshFromStore()

    /** Stops any background observation this manager owns. Safe to call more than once. */
    fun close()

    /**
     * Checks whether Pinned Mode is permitted in the current configuration state.
     * Only permitted if NO external third-party apps are enabled or visible.
     */
    fun isPinnedModeAllowed(): Boolean

    /** Marks a permission as having been requested at least once */
    suspend fun markPermissionRequested(permissionId: String, requested: Boolean = true)

    /** Marks a permission as having been requested at least once by its Android manifest string */
    suspend fun markPermissionRequestedByManifest(manifestPermission: String)

    /** Checks whether a permission has been requested before */
    fun isPermissionRequested(permissionId: String): Boolean

    /** Checks whether a permission is marked as permanently denied */
    fun isPermissionPermanentlyDenied(permissionId: String): Boolean

    /** Marks a permission as permanently denied (cannot be acquired via normal system prompt) */
    suspend fun markPermissionPermanentlyDenied(permissionId: String, denied: Boolean)

    /** Marks a permission as permanently denied by its Android manifest string */
    suspend fun markPermissionPermanentlyDeniedByManifest(manifestPermission: String, denied: Boolean)
}
