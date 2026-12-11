package org.calmaphone.app.features.settings

import android.app.Activity
import android.app.Application
import android.media.AudioManager
import android.media.RingtoneManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import org.calmaphone.app.R
import org.calmaphone.app.core.audio.VolumeLockManager
import org.calmaphone.app.core.contracts.IPinSecurityManager
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.telephony.CalmaInCallService
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.util.runCatchingNonCancellation
import org.calmaphone.app.features.settings.components.GatedFeatureCard
import org.calmaphone.app.features.settings.sound.RingtonesAndVibrationCard
import org.calmaphone.app.features.settings.sound.SystemRingtonePickerDialog
import org.calmaphone.app.features.settings.sound.TemporarySilenceCard
import org.calmaphone.app.features.settings.sound.VolumeLevelsCard
import org.calmaphone.app.features.settings.viewmodel.AdminSoundViewModel
import kotlinx.coroutines.launch

/**
 * The caregiver's sound screen.
 *
 * Decomposed into dedicated cards under features.settings.sound.* to prevent huge DEX methods
 * and keep each card focused, maintainable, and independently testable.
 */
@Composable
fun AdminSoundSubmenu(
    volumeLockManager: VolumeLockManager,
    pinManager: IPinSecurityManager,
    isDeviceOwner: Boolean,
    onRequestActivationFlow: (String) -> Unit = {},
    viewModel: AdminSoundViewModel? = null
) {
    val context = LocalContext.current
    val effectiveViewModel = viewModel ?: viewModel(
        factory = AdminSoundViewModel.provideFactory(
            application = context.applicationContext as Application,
            volumeLockManager = volumeLockManager,
            pinManagerOverride = pinManager
        )
    )
    val scope = rememberCoroutineScope()

    val savedRingtoneUri by effectiveViewModel.ringtoneUri.collectAsState()
    val savedNotifToneUri by effectiveViewModel.notificationToneUri.collectAsState()

    val volumeLifecycleOwner = LocalLifecycleOwner.current
    val hostActivity = context as? Activity
    DisposableEffect(volumeLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> effectiveViewModel.setAdminAdjusting(true)
                Lifecycle.Event.ON_PAUSE -> effectiveViewModel.setAdminAdjusting(false)
                else -> Unit
            }
        }
        effectiveViewModel.setAdminAdjusting(true)

        // Direct hardware rocker to the ring stream while sound submenu is active.
        hostActivity?.volumeControlStream = AudioManager.STREAM_RING

        volumeLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            volumeLifecycleOwner.lifecycle.removeObserver(observer)
            hostActivity?.volumeControlStream = AudioManager.USE_DEFAULT_STREAM_TYPE
            effectiveViewModel.setAdminAdjusting(false)
        }
    }

    var showRingtonePickerDialog by remember { mutableStateOf(false) }
    var showNotificationPickerDialog by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .scrollIndicatorColumn(scrollState)
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Manage Phone Volume (feature_sound_control: requires perm_dnd_access)
        GatedFeatureCard(
            featureId = "feature_sound_control",
            title = stringResource(R.string.sound_volume_control_title),
            description = stringResource(R.string.sound_volume_control_desc),
            icon = Icons.AutoMirrored.Filled.VolumeUp,
            iconTint = PrimaryBlueLight,
            onRequestActivationFlow = onRequestActivationFlow
        )

        TemporarySilenceCard(
            viewModel = effectiveViewModel,
            onRequestActivationFlow = onRequestActivationFlow
        )

        VolumeLevelsCard(viewModel = effectiveViewModel)

        RingtonesAndVibrationCard(
            viewModel = effectiveViewModel,
            onPickRingtone = { showRingtonePickerDialog = true },
            onPickNotificationTone = { showNotificationPickerDialog = true }
        )

        // Native System Ringtone Dialogs
        if (showRingtonePickerDialog) {
            SystemRingtonePickerDialog(
                title = stringResource(R.string.sound_select_ringtone_title),
                ringtoneType = RingtoneManager.TYPE_RINGTONE,
                currentUriString = savedRingtoneUri,
                onDismiss = { showRingtonePickerDialog = false },
                onSelectUri = { uri, _ ->
                    scope.launch {
                        effectiveViewModel.setRingtoneUri(uri?.toString())
                        val result = runCatchingNonCancellation("AdminSoundSubmenu", "Could not set global ringtone") {
                            if (uri != null) {
                                RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE, uri)
                            }
                        }
                        if (result.isFailure && !CalmaInCallService.isDefaultDialer(context)) {
                            android.widget.Toast.makeText(
                                context,
                                context.getString(R.string.sound_ringtone_calma_only),
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            )
        }

        if (showNotificationPickerDialog) {
            SystemRingtonePickerDialog(
                title = stringResource(R.string.sound_select_notif_tone_title),
                ringtoneType = RingtoneManager.TYPE_NOTIFICATION,
                currentUriString = savedNotifToneUri,
                onDismiss = { showNotificationPickerDialog = false },
                onSelectUri = { uri, _ ->
                    scope.launch {
                        effectiveViewModel.setNotificationToneUri(uri?.toString())
                        runCatchingNonCancellation("AdminSoundSubmenu", "Could not set global notification tone") {
                            if (uri != null) {
                                RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_NOTIFICATION, uri)
                            }
                        }
                    }
                }
            )
        }
    }
}
