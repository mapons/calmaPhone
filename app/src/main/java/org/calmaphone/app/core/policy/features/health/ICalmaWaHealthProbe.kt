package org.calmaphone.app.core.policy.features.health

import android.content.Context
import kotlinx.coroutines.flow.StateFlow

/**
 * Health states for Calma WA integration surfaces (T-182 / WA-02 / WA-03).
 */
sealed class CalmaWaHealthState {
    data object Healthy : CalmaWaHealthState()
    data class Degraded(val reason: CalmaWaDegradeReason) : CalmaWaHealthState()

    val isHealthy: Boolean get() = this is Healthy
    val isDegraded: Boolean get() = this is Degraded
}

/**
 * Reasons why Calma WA integration surfaces are degraded.
 */
enum class CalmaWaDegradeReason {
    /** Neither WhatsApp nor WhatsApp Business package is installed on the device. */
    WHATSAPP_NOT_INSTALLED,

    /** WhatsApp contacts are synced but call/video data rows do not expose expected MIMEs. */
    MIMES_NOT_EXPOSED,

    /** Notification listener is enabled in settings but disconnected at runtime. */
    NOTIFICATION_LISTENER_DISCONNECTED
}

/**
 * Interface decoupling health probes from the core feature state manager (M-02).
 */
interface ICalmaWaHealthProbe {
    val healthStateFlow: StateFlow<CalmaWaHealthState>
    val currentHealthState: CalmaWaHealthState
    fun probe(): CalmaWaHealthState

    companion object {
        var provider: ((Context) -> ICalmaWaHealthProbe)? = null

        fun getInstance(context: Context): ICalmaWaHealthProbe? = provider?.invoke(context)
    }
}
