package org.calmaphone.app.features.activation

import android.app.Activity
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import android.widget.Toast
import android.os.Build
import android.provider.Settings
import android.provider.Telephony
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.res.stringResource
import org.calmaphone.app.R
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.telephony.CallScreeningHelper
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.calmaphone.app.core.admin.KioskGate
import org.calmaphone.app.core.policy.features.IFeatureStateManager
import org.calmaphone.app.core.system.SystemSettingsNavigator
import org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.policy.ManufacturerHelper
import org.calmaphone.app.core.policy.features.model.FeatureDefinition
import org.calmaphone.app.core.policy.features.model.FeatureToggleResult
import org.calmaphone.app.core.policy.features.model.PermissionDefinition
import org.calmaphone.app.core.policy.features.model.PermissionType
import org.calmaphone.app.core.policy.features.model.SpecialAccessType
import org.calmaphone.app.core.telephony.CalmaInCallService
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import org.calmaphone.app.core.designsystem.FeatureVisualAnimation
import org.calmaphone.app.core.designsystem.permissions.OemPermissionGuidanceDialog
import kotlinx.coroutines.launch

/**
 * Dedicated Activation Screen for an Integrated App.
 *
 * Features:
 * - "CONCEDER TODOS LOS PERMISOS" button positioned at the top between the icon and permissions checklist.
 * - Sequential cascading requests through all missing permissions.
 * - No exit button of its own: the system Back (and the shared VOLVER bar) runs the exit logic.
 */
@Composable
fun IntegratedAppActivationFlow(
    featureId: String,
    onDismiss: () -> Unit,
    onActivated: (FeatureDefinition) -> Unit,
    modifier: Modifier = Modifier,
    autoActivateOnExit: Boolean = true
) {
    val context = LocalContext.current
    val stateManager = LocalAppContainer.current.featureStateManager
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val feature = remember(featureId) { stateManager.catalog.getFeature(featureId) }
    if (feature == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    fun handleExit() {
        val currentMissing = stateManager.getMissingPermissions(featureId)
        if (currentMissing.isEmpty() && autoActivateOnExit) {
            scope.launch {
                val result = stateManager.requestToggleFeature(featureId, true)
                if (result is FeatureToggleResult.Success) {
                    onActivated(feature)
                } else {
                    onDismiss()
                }
            }
        } else {
            onDismiss()
        }
    }

    BackHandler {
        handleExit()
    }

    // Re-trigger counter to refresh permission state when returning from system activities
    var refreshTrigger by remember { mutableIntStateOf(0) }

    // Cascading state management
    var isCascading by remember { mutableStateOf(false) }
    var currentRequestedPermId by remember { mutableStateOf<String?>(null) }
    var pendingOemPermForGuidance by remember { mutableStateOf<PermissionDefinition?>(null) }
    var isAwaitingOemConfirmation by remember { mutableStateOf(false) }

    val manufacturer = Build.MANUFACTURER
    val requiredPermIds = remember(feature, refreshTrigger) {
        feature.getEffectiveRequiredPermissions(manufacturer)
    }

    val permissionItems: List<PermissionDefinition> = remember(requiredPermIds, refreshTrigger) {
        requiredPermIds.mapNotNull { stateManager.catalog.getPermission(it) }
    }

    val missingPermissions: List<PermissionDefinition> = remember(requiredPermIds, refreshTrigger) {
        stateManager.getMissingPermissions(featureId)
    }
    val missingPermIds: List<String> = remember(missingPermissions) {
        missingPermissions.map { it.id }
    }

    val activationEngine = org.calmaphone.app.core.designsystem.permissions.rememberPermissionActivationEngine(
        permissions = permissionItems,
        featureId = featureId,
        onAllResolved = {
            if (autoActivateOnExit) {
                scope.launch {
                    val result = stateManager.requestToggleFeature(featureId, true)
                    if (result is FeatureToggleResult.Success) {
                        onActivated(feature)
                    }
                }
            }
        }
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(18.dp)
    ) {
        // Header with senior-accessible back navigation
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = feature.uxMetadata.title,
                color = TextPrimary,
                fontSize = 21.sp,
                fontWeight = FontWeight.Black
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        val scrollState = rememberScrollState()

        Column(
            modifier = Modifier
                .weight(1f)
                .scrollIndicatorColumn(scrollState)
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Visual Animation Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppSurface)
                    .padding(12.dp)
            ) {
                FeatureVisualAnimation(
                    animationAssetId = feature.uxMetadata.animationAssetId,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                )
            }

            // Description
            Text(
                text = feature.uxMetadata.description,
                color = TextSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )

            // Cascading Permission Button (Located between icon/description and checklist)
            if (missingPermIds.isNotEmpty()) {
                Elevated3DButton(
                    onClick = { activationEngine.requestAllMissing() },
                    enabled = !activationEngine.isCascading,
                    style = Button3DStyle.Primary,
                    height = 50.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.activation_grant_all),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SuccessGreen.copy(alpha = 0.15f))
                        .border(1.dp, SuccessGreen, RoundedCornerShape(12.dp))
                        .padding(vertical = 10.dp, horizontal = 14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Check, null, tint = SuccessGreen, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.activation_all_granted),
                            color = SuccessGreen,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Checklist section header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.activation_required_permissions_title),
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )

                if (missingPermIds.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.activation_pending_count, missingPermIds.size),
                        color = WarningAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Text(
                        text = stringResource(R.string.activation_all_granted_badge),
                        color = SuccessGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Checklist Items
            permissionItems.forEach { perm ->
                val isGranted = !missingPermIds.contains(perm.id)
                ChecklistItemCard(
                    permission = perm,
                    isGranted = isGranted,
                    onGrantClicked = {
                        activationEngine.requestPermission(perm)
                    },
                    stateManager = stateManager
                )
            }

            // Constraint Notice if applicable (e.g. Pinned Mode)
            if (feature.requiresNoExternalApps && !stateManager.isPinnedModeAllowed()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(DangerRed.copy(alpha = 0.15f))
                        .border(1.dp, DangerRed, RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, null, tint = DangerRed, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.activation_pinning_blocked_by_apps),
                            color = Color.White,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }

    val oemPerm = activationEngine.pendingOemPerm ?: pendingOemPermForGuidance
    if (oemPerm != null) {
        val guidance = remember(context, oemPerm.id) { ManufacturerHelper.getOemGuidance(context, oemPerm.id) }
        OemPermissionGuidanceDialog(
            guidance = guidance,
            isAwaitingConfirmation = isAwaitingOemConfirmation,
            onOpenSettings = {
                (context as? Activity)?.let { KioskGate.releaseForSystemScreen(it) }
                val opened = ManufacturerHelper.openOemPermissionSettings(context, oemPerm.id)
                if (!opened) {
                    ManufacturerHelper.openAppDetailsSettings(context)
                }
                isAwaitingOemConfirmation = true
            },
            onConfirmed = {
                activationEngine.onConfirmOemDialog()
                pendingOemPermForGuidance = null
                isAwaitingOemConfirmation = false
                refreshTrigger++
            },
            onRetry = {
                (context as? Activity)?.let { KioskGate.releaseForSystemScreen(it) }
                val opened = ManufacturerHelper.openOemPermissionSettings(context, oemPerm.id)
                if (!opened) {
                    ManufacturerHelper.openAppDetailsSettings(context)
                }
            },
            onDismiss = {
                activationEngine.onDismissOemDialog()
                pendingOemPermForGuidance = null
                isAwaitingOemConfirmation = false
            }
        )
    }
}

/**
 * Individual checklist row for a permission with real-time status indicator.
 */
@Composable
internal fun ChecklistItemCard(
    permission: PermissionDefinition,
    isGranted: Boolean,
    onGrantClicked: () -> Unit,
    stateManager: IFeatureStateManager? = null
) {
    val context = LocalContext.current
    val manager = stateManager ?: LocalAppContainer.current.featureStateManager
    val isPermanentlyDenied = if (isGranted) {
        false
    } else {
        val activity = context as? Activity
        val manifest = permission.resolveManifestPermission(Build.VERSION.SDK_INT)
        val requested = manager.isPermissionRequested(permission.id)
        val markedDenied = manager.isPermissionPermanentlyDenied(permission.id)
        markedDenied || (permission.type == PermissionType.RUNTIME && manifest != null && requested && activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, manifest))
    }

    // Check for Android 14 partial user-selected photos access
    val isPartialMediaAccess = remember(permission.id, isGranted) {
        if (permission.id == "perm_media_images" && !isGranted && Build.VERSION.SDK_INT >= 34) {
            ContextCompat.checkSelfPermission(
                context,
                "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AppSurface)
            .border(
                1.dp,
                if (isGranted) SuccessGreen.copy(alpha = 0.5f)
                else if (isPermanentlyDenied) DangerRed.copy(alpha = 0.6f)
                else Color(0x33FFFFFF),
                RoundedCornerShape(14.dp)
            )
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Status icon indicator
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (isGranted) SuccessGreen.copy(alpha = 0.2f)
                                else if (isPermanentlyDenied) DangerRed.copy(alpha = 0.2f)
                                else WarningAmber.copy(alpha = 0.2f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isGranted) Icons.Default.Check else Icons.Default.Warning,
                            contentDescription = null,
                            tint = if (isGranted) SuccessGreen else if (isPermanentlyDenied) DangerRed else WarningAmber,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column {
                        Text(
                            text = permission.ux.title,
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = permission.ux.description,
                            color = TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )

                        if (isPermanentlyDenied) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.activation_permission_denied_hint),
                                color = DangerRed,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else if (permission.id in listOf("perm_camera", "perm_record_audio", "perm_media_images")) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.activation_permission_choice_hint),
                                color = PrimaryBlueLight,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (!isGranted) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Elevated3DButton(
                        onClick = {
                            if (isPermanentlyDenied || isPartialMediaAccess) {
                                if (permission.type == PermissionType.ROLE) {
                                    SystemSettingsNavigator.openDefaultAppsSettings(context)
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.select_default_dialer_instructions),
                                        Toast.LENGTH_LONG
                                    ).show()
                                } else {
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                        if (context !is Activity) flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                    try {
                                        context.startActivity(intent)
                                    } catch (e: Exception) {
                                        Toast.makeText(context, context.getString(R.string.security_open_settings_failed), Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } else {
                                onGrantClicked()
                            }
                        },
                        style = if (isPermanentlyDenied) Button3DStyle.Danger else Button3DStyle.Primary,
                        height = 38.dp,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.width(110.dp)
                    ) {
                        Text(
                            text = if (isPermanentlyDenied) stringResource(R.string.settings).uppercase() else stringResource(R.string.action_grant),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .width(110.dp)
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(SuccessGreen.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.activation_granted_badge),
                            color = SuccessGreen,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Warning banner if user granted only partial photos access
            if (isPartialMediaAccess) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(WarningAmber.copy(alpha = 0.15f))
                        .border(1.dp, WarningAmber, RoundedCornerShape(10.dp))
                        .padding(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.activation_partial_camera_access),
                        color = WarningAmber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
