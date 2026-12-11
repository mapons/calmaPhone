package org.calmaphone.app.core.policy.features.model

import java.util.Locale

/**
 * UI presentation and branding metadata for a feature.
 */
data class FeatureUxMetadata(
    val title: String,
    val description: String,
    val animationAssetId: String,
    val iconName: String,
    val titleRes: String? = null,
    val descriptionRes: String? = null,
    val fallbackTitle: String = title,
    val fallbackDescription: String = description
)

/**
 * Whether a feature is part of the free product or of Premium (M-06).
 *
 * Declared per feature in `features_config.json` (`"tier": "PREMIUM"`), so deciding what is
 * premium is an edit to the catalog and nothing else. A premium feature stays visible when it is
 * not unlocked; it is its full behaviour that is withheld, and each feature decides what its
 * degraded behaviour is.
 */
enum class FeatureTier {
    FREE,
    PREMIUM;

    companion object {
        /** Parses the catalog's value; anything unrecognised is FREE, which is the safe reading. */
        fun parse(raw: String?): FeatureTier =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: FREE
    }
}

/**
 * Declarative definition of a feature, including required permission dependencies
 * and operational runtime constraints.
 */
data class FeatureDefinition(
    val id: String,
    val category: String,
    val enabledByDefault: Boolean,
    val requiredPermissions: List<String>,
    val vendorOverrides: Map<String, List<String>> = emptyMap(),
    val uxMetadata: FeatureUxMetadata,
    val constraints: List<String> = emptyList(),
    val tier: FeatureTier = FeatureTier.FREE
) {
    /** Whether this feature needs a Premium entitlement to do its full job. */
    val isPremium: Boolean get() = tier == FeatureTier.PREMIUM

    /**
     * Computes the complete set of required permissions for the current device,
     * incorporating any vendor-specific (OEM) overrides.
     */
    fun getEffectiveRequiredPermissions(vendorName: String): Set<String> {
        val result = requiredPermissions.toMutableSet()
        val target = vendorName.lowercase(Locale.ROOT)
        vendorOverrides.forEach { (vendorKey, extraPerms) ->
            if (target.contains(vendorKey.lowercase(Locale.ROOT))) {
                result.addAll(extraPerms)
            }
        }
        return result
    }

    /**
     * Checks if this feature enforces exclusion of third-party external apps (Pinned Mode).
     */
    val requiresNoExternalApps: Boolean
        get() = constraints.contains("NO_EXTERNAL_APPS_ALLOWED")
}
