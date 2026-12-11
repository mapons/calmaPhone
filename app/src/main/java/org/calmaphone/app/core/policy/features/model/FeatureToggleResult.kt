package org.calmaphone.app.core.policy.features.model

/**
 * Result of a local request to toggle a feature state.
 */
sealed class FeatureToggleResult {
    data class Success(val featureId: String, val isEnabled: Boolean) : FeatureToggleResult()
    data class BlockedByPermissions(val featureId: String, val missingPermissions: List<String>) : FeatureToggleResult()
    data class BlockedByConstraint(val featureId: String, val constraintReason: String) : FeatureToggleResult()
    data class FeatureNotFound(val featureId: String) : FeatureToggleResult()

    val isSuccessful: Boolean get() = this is Success
}

/**
 * Result of a remote toggle instruction received from the cloud (Cloud Sync).
 * If required permissions are missing locally on the device, activation is strictly rejected.
 */
sealed class RemoteToggleResult {
    data class Success(val featureId: String, val isEnabled: Boolean) : RemoteToggleResult()
    data class RejectedMissingPermissions(val featureId: String, val missingPermissions: List<String>) : RemoteToggleResult()
    data class RejectedConstraintViolation(val featureId: String, val violationReason: String) : RemoteToggleResult()
    data class FeatureNotFound(val featureId: String) : RemoteToggleResult()

    val isSuccessful: Boolean get() = this is Success
}

/**
 * Result of importing a complete configuration via JSON.
 */
sealed class RemoteImportResult {
    data class Success(
        val appliedFeatures: List<String>,
        val rejectedFeatures: Map<String, String>
    ) : RemoteImportResult()

    data class FormatError(val errorMessage: String) : RemoteImportResult()
}
