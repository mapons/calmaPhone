package org.calmaphone.app.core.policy.features.model

/**
 * Dynamic current state of a feature, evaluating both its stored user preference
 * and runtime satisfaction of required permissions and constraints.
 */
data class FeatureState(
    val featureId: String,
    val isEnabled: Boolean,
    val isGated: Boolean,
    val missingPermissions: List<String> = emptyList(),
    val blockedByConstraint: Boolean = false,
    val constraintReason: String? = null,
    val hasProblem: Boolean = false,
    /**
     * M-06: a Premium feature on a device that is not entitled to Premium. Deliberately NOT part
     * of [isFullyActive]: the feature is healthy and stays on the Home grid, it just runs in its
     * degraded form, and the tile says so with a padlock rather than a repair warning.
     */
    val isPremiumLocked: Boolean = false,
    /**
     * T-182 / WA-03: whether the feature has degraded due to external integration failure
     * (e.g. WhatsApp update broke MIMEs, WhatsApp uninstalled, listener disconnected).
     */
    val isDegraded: Boolean = false,
    val degradedReason: String? = null
) {
    /**
     * A feature is fully active if it is enabled, its permissions are granted,
     * and it is not blocked by system constraints or degraded by external failure.
     */
    val isFullyActive: Boolean
        get() = isEnabled && !isGated && !blockedByConstraint && !isDegraded
}

/**
 * Serializable in-memory snapshot of global features and permission states.
 * Used for synchronous Compose first-frame rendering, auditing, and cloud sync.
 */
data class FeaturesConfigurationSnapshot(
    val schemaVersion: Int = 1,
    val timestamp: Long = System.currentTimeMillis(),
    val features: Map<String, Boolean>,
    val grantedPermissions: Set<String>,
    val deniedPermissions: Set<String>
)
