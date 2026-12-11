package org.calmaphone.app.features.settings.components

import androidx.compose.foundation.background
import org.calmaphone.app.core.designsystem.HideSystemBarsInDialog
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.policy.features.FeatureStateManager
import org.calmaphone.app.core.policy.features.model.FeatureToggleResult
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import org.calmaphone.app.core.designsystem.FeatureVisualAnimation
import org.calmaphone.app.core.designsystem.permissions.FilterablePermissionsView
import org.calmaphone.app.core.designsystem.permissions.PermissionFilterParams
import org.calmaphone.app.core.designsystem.permissions.PermissionStatusFilter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import org.calmaphone.app.R

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.window.DialogProperties
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn

/**
 * Interactive dialog to activate optional features requiring cascading permissions.
 * Displayed when toggling features from Admin Settings or setup flows when permissions are missing.
 *
 * Opened to grant permissions, it finishes the job on its own: once the last one is granted the
 * feature is switched on, a confirmation is shown and the dialog closes. It used to re-derive its
 * buttons from the new state instead, so granting the last permission of a feature a preset had
 * already enabled turned the screen into "working normally" with a red DISABLE button, and the
 * caregiver was left wondering whether pressing it was the next step.
 */
@Composable
fun FeatureActivationDialog(
    featureId: String,
    onDismiss: () -> Unit,
    onFeatureActivated: () -> Unit
) {
    val context = LocalContext.current
    val stateManager = LocalAppContainer.current.featureStateManager
    val scope = rememberCoroutineScope()

    val feature = stateManager.catalog.getFeature(featureId) ?: run {
        onDismiss()
        return
    }

    val featureStates by stateManager.featureStatesFlow.collectAsState()
    val state = featureStates[featureId] ?: stateManager.getFeatureState(featureId)

    // What the dialog was opened for, fixed at opening: granting permissions, or reviewing a
    // feature that already had them (where DISABLE is a legitimate choice).
    val openedToGrant = remember(featureId) { state.missingPermissions.isNotEmpty() }
    var activationDone by remember(featureId) { mutableStateOf(false) }
    val readyToActivate = openedToGrant && state.missingPermissions.isEmpty() && !state.blockedByConstraint
    LaunchedEffect(readyToActivate) {
        if (!readyToActivate || activationDone) return@LaunchedEffect
        val activated = state.isEnabled ||
            stateManager.requestToggleFeature(featureId, true) is FeatureToggleResult.Success
        if (activated) {
            activationDone = true
            delay(ACTIVATION_CONFIRMATION_MS)
            onFeatureActivated()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        HideSystemBarsInDialog()
        val configuration = LocalConfiguration.current
        val maxDialogHeight = (configuration.screenHeightDp * 0.88f).dp
        val scrollState = rememberScrollState()

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 20.dp)
                .heightIn(max = maxDialogHeight)
                .clip(RoundedCornerShape(24.dp))
                .background(AppSurface)
                .border(1.5.dp, Color(0x44FFFFFF), RoundedCornerShape(24.dp))
                .padding(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .scrollIndicatorColumn(scrollState, color = Color(0xFFFFFFFF), trackColor = Color(0x33FFFFFF))
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header with close button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // T-214 (P-14): weighted, so a long title wraps instead of squeezing the close
                    // button out of the row (it vanished for "Call screen (InCall)" at 320 dp).
                    Text(
                        text = if (state.isEnabled) feature.uxMetadata.title else stringResource(R.string.activation_activate_title, feature.uxMetadata.title),
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_close), tint = TextSecondary)
                    }
                }

                // Thematic visual animation
                FeatureVisualAnimation(
                    animationAssetId = feature.uxMetadata.animationAssetId,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                )

                Text(
                    text = feature.uxMetadata.description,
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )

                if (activationDone) {
                    ActivationSuccessPanel(featureTitle = feature.uxMetadata.title, onDone = onFeatureActivated)
                } else if (state.blockedByConstraint) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DangerRed.copy(alpha = 0.15f))
                            .border(1.dp, DangerRed.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Warning, null, tint = DangerRed, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.activation_pinning_conflict),
                                color = Color.White,
                                fontSize = 12.sp
                            )
                        }
                    }
                } else {
                    val hasMissing = state.missingPermissions.isNotEmpty()
                    Text(
                        text = when {
                            hasMissing -> stringResource(R.string.activation_permissions_intro)
                            state.isEnabled -> stringResource(R.string.permissions_feature_working_normally)
                            else -> stringResource(R.string.permissions_feature_disabled)
                        },
                        color = when {
                            hasMissing -> WarningAmber
                            state.isEnabled -> SuccessGreen
                            else -> TextSecondary
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )

                    // Filterable list of permissions
                    FilterablePermissionsView(
                        filterParams = PermissionFilterParams(
                            featureId = feature.id,
                            statusFilter = if (hasMissing) PermissionStatusFilter.ONLY_MISSING else PermissionStatusFilter.ALL,
                            showHeader = false,
                            compactMode = true
                        )
                    )

                    // Activate button for a disabled feature whose permissions were already granted
                    if (!openedToGrant && !state.isEnabled && !hasMissing) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Elevated3DButton(
                            onClick = {
                                scope.launch {
                                    val result = stateManager.requestToggleFeature(featureId, true)
                                    if (result is FeatureToggleResult.Success) {
                                        onFeatureActivated()
                                        onDismiss()
                                    }
                                }
                            },
                            style = Button3DStyle.Success,
                            height = 46.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.wizard_activate_feature),
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }

                    // Deactivate button, offered only when the dialog was opened to review a working
                    // feature: while granting permissions it is never the next step.
                    if (!openedToGrant && state.isEnabled) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Elevated3DButton(
                            onClick = {
                                scope.launch {
                                    stateManager.requestToggleFeature(featureId, false)
                                    onDismiss()
                                }
                            },
                            style = Button3DStyle.Danger,
                            height = 46.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Block,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.gated_disable_action),
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (scrollState.canScrollForward) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 2.dp)
                        .clip(CircleShape)
                        .background(Color(0xE61E293B))
                        .border(1.dp, Color(0x55FFFFFF), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.scroll_more_below),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

private const val ACTIVATION_CONFIRMATION_MS = 1_800L

/** Shown once the last permission is granted: the feature is on, nothing else to do. */
@Composable
private fun ActivationSuccessPanel(featureTitle: String, onDone: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SuccessGreen.copy(alpha = 0.15f))
            .border(1.5.dp, SuccessGreen, RoundedCornerShape(16.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = SuccessGreen,
            modifier = Modifier.size(56.dp)
        )
        Text(
            text = stringResource(R.string.activation_success_title),
            color = TextPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.Black
        )
        Text(
            text = stringResource(R.string.activation_success_desc, featureTitle),
            color = TextSecondary,
            fontSize = 14.sp
        )
        Elevated3DButton(
            onClick = onDone,
            style = Button3DStyle.Success,
            height = 46.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.common_ok),
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}
