package org.calmaphone.app.features.calmawa.health

import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.notifications.GlobalNotificationListenerService
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.features.calmawa.audio.AudioRecorderHelper
import org.calmaphone.app.features.calmawa.data.CalmaWaRepository
import org.calmaphone.app.core.policy.features.health.CalmaWaDegradeReason
import org.calmaphone.app.core.policy.features.health.CalmaWaHealthState
import org.calmaphone.app.core.policy.features.health.ICalmaWaHealthProbe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Health probe for Calma WA (T-182 / WA-02 / WA-03).
 *
 * Checks the 3 fragile surfaces without waking WhatsApp or triggering visible side-effects:
 * 1. Is WhatsApp installed? (AudioRecorderHelper.getInstalledWhatsAppPackage)
 * 2. Are contact call MIMEs still exposed in ContactsContract? (voip / video call rows)
 * 3. Is the notification listener connected? (GlobalNotificationListenerService.isConnected)
 *
 * Persists last-good and probe timestamps to DataStore via [SettingsCatalog].
 * Tracks degradation duration for client-side entitlement extension policies (T-103).
 */
class CalmaWaHealthProbe(
    private val context: Context,
    private val settingsStore: SettingsStore = (context.applicationContext as? AppContainerProvider)?.container?.settingsStore
        ?: SettingsStore(context),
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
) : ICalmaWaHealthProbe {

    private val _healthStateFlow = MutableStateFlow<CalmaWaHealthState>(CalmaWaHealthState.Healthy)
    override val healthStateFlow: StateFlow<CalmaWaHealthState> = _healthStateFlow.asStateFlow()

    override val currentHealthState: CalmaWaHealthState
        get() = overrideHealthState ?: _healthStateFlow.value

    init {
        // Run initial check
        probe()
    }

    /**
     * Executes the health probe across all 3 surfaces and updates state.
     */
    override fun probe(): CalmaWaHealthState {
        overrideHealthState?.let {
            _healthStateFlow.value = it
            return it
        }

        val newState = computeHealthState()
        val oldState = _healthStateFlow.value
        _healthStateFlow.value = newState

        persistProbeResult(oldState, newState)
        return newState
    }

    private fun computeHealthState(): CalmaWaHealthState {
        if (!checkWhatsAppInstalled(context)) {
            return CalmaWaHealthState.Degraded(CalmaWaDegradeReason.WHATSAPP_NOT_INSTALLED)
        }

        if (!checkMimesExposed(context)) {
            return CalmaWaHealthState.Degraded(CalmaWaDegradeReason.MIMES_NOT_EXPOSED)
        }

        if (!checkNotificationListenerConnected(context)) {
            return CalmaWaHealthState.Degraded(CalmaWaDegradeReason.NOTIFICATION_LISTENER_DISCONNECTED)
        }

        return CalmaWaHealthState.Healthy
    }

    /**
     * Cheap check: WhatsApp or WhatsApp Business package installed.
     */
    fun checkWhatsAppInstalled(context: Context): Boolean {
        isWhatsAppInstalledOverride?.let { return it }
        return AudioRecorderHelper.getInstalledWhatsAppPackage(context) != null
    }

    /**
     * ContentResolver query: checks whether WhatsApp ContactsContract rows expose voip/video MIMEs.
     * Returns true if healthy, false if contacts exist but call MIMEs are missing.
     */
    fun checkMimesExposed(context: Context): Boolean {
        areMimesExposedOverride?.let { return it }

        val targetPkg = AudioRecorderHelper.getInstalledWhatsAppPackage(context) ?: return false

        val hasContactsPerm = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasContactsPerm) {
            // Cannot probe contacts without permission; assume not degraded from MIMEs perspective
            return true
        }

        return try {
            val uri = ContactsContract.Data.CONTENT_URI
            val voipMime = CalmaWaRepository.getVoipCallMimeType(targetPkg)
            val videoMime = CalmaWaRepository.getVideoCallMimeType(targetPkg)
            val selection = "${ContactsContract.Data.MIMETYPE} IN (?, ?)"
            val selectionArgs = arrayOf(voipMime, videoMime)
            val projection = arrayOf(ContactsContract.Data._ID)

            val cursor = context.contentResolver.query(uri, projection, selection, selectionArgs, null)
            val hasCallRows = cursor?.use { it.moveToFirst() } ?: false

            if (hasCallRows) {
                true
            } else {
                // If there are 0 call rows, check whether any WhatsApp profile rows exist.
                // If profile rows exist, contacts are synced but call rows are missing -> degraded!
                val profileMime = if (targetPkg == "com.whatsapp.w4b") {
                    CalmaWaRepository.MIME_W4B_PROFILE
                } else {
                    CalmaWaRepository.MIME_WHATSAPP_PROFILE
                }
                val profileCursor = context.contentResolver.query(
                    uri,
                    projection,
                    "${ContactsContract.Data.MIMETYPE} = ?",
                    arrayOf(profileMime),
                    null
                )
                val hasProfiles = profileCursor?.use { it.moveToFirst() } ?: false
                !hasProfiles
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error checking WhatsApp MIMEs in ContactsContract", e)
            true
        }
    }

    /**
     * Checks if the notification listener is active and receiving events.
     */
    fun checkNotificationListenerConnected(context: Context): Boolean {
        isNotificationListenerConnectedOverride?.let { return it }
        // If listener is not enabled in Android settings, it's missing permission (isGated), not degraded
        if (!GlobalNotificationListenerService.isEnabledInSettings(context)) {
            return true
        }
        return GlobalNotificationListenerService.isConnected
    }

    @VisibleForTesting
    internal var lastPersistJob: kotlinx.coroutines.Job? = null

    private fun persistProbeResult(oldState: CalmaWaHealthState, newState: CalmaWaHealthState) {
        lastPersistJob = scope.launch {
            try {
                val now = System.currentTimeMillis()
                settingsStore.set(SettingsCatalog.CALMA_WA_LAST_PROBE_MS, now)

                when (newState) {
                    is CalmaWaHealthState.Healthy -> {
                        settingsStore.set(SettingsCatalog.CALMA_WA_LAST_HEALTHY_MS, now)
                        settingsStore.set(SettingsCatalog.CALMA_WA_DEGRADED_REASON, null)

                        // If recovering from degraded, track total degraded duration (T-103)
                        val degradedSince = settingsStore.now(SettingsCatalog.CALMA_WA_DEGRADED_SINCE_MS)
                        if (degradedSince > 0L) {
                            val duration = (now - degradedSince).coerceAtLeast(0L)
                            val currentTotal = settingsStore.now(SettingsCatalog.CALMA_WA_TOTAL_DEGRADED_DURATION_MS)
                            settingsStore.set(SettingsCatalog.CALMA_WA_TOTAL_DEGRADED_DURATION_MS, currentTotal + duration)
                            settingsStore.set(SettingsCatalog.CALMA_WA_DEGRADED_SINCE_MS, 0L)
                        }
                    }
                    is CalmaWaHealthState.Degraded -> {
                        settingsStore.set(SettingsCatalog.CALMA_WA_DEGRADED_REASON, newState.reason.name)
                        val degradedSince = settingsStore.now(SettingsCatalog.CALMA_WA_DEGRADED_SINCE_MS)
                        if (degradedSince == 0L) {
                            settingsStore.set(SettingsCatalog.CALMA_WA_DEGRADED_SINCE_MS, now)
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to persist health probe results", e)
            }
        }
    }

    companion object {
        private const val TAG = "CalmaWaHealthProbe"

        init {
            ICalmaWaHealthProbe.provider = { ctx -> getInstance(ctx) }
        }

        @Volatile
        private var instance: CalmaWaHealthProbe? = null

        fun getInstance(context: Context): CalmaWaHealthProbe {
            return instance ?: synchronized(this) {
                instance ?: CalmaWaHealthProbe(context.applicationContext).also { instance = it }
            }
        }

        @VisibleForTesting
        fun setInstanceForTesting(probe: CalmaWaHealthProbe?) {
            instance = probe
        }

        @VisibleForTesting
        var overrideHealthState: CalmaWaHealthState? = null

        @VisibleForTesting
        var isWhatsAppInstalledOverride: Boolean? = null

        @VisibleForTesting
        var areMimesExposedOverride: Boolean? = null

        @VisibleForTesting
        var isNotificationListenerConnectedOverride: Boolean? = null

        @VisibleForTesting
        fun resetOverridesForTesting() {
            overrideHealthState = null
            isWhatsAppInstalledOverride = null
            areMimesExposedOverride = null
            isNotificationListenerConnectedOverride = null
            instance = null
        }
    }
}
