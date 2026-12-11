package org.calmaphone.app.features.settings.components

import androidx.compose.animation.animateColorAsState
import org.calmaphone.app.core.designsystem.HideSystemBarsInDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.window.DialogProperties
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.window.Dialog
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.SeniorDialog
import org.calmaphone.app.core.theme.AppBackground
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import org.calmaphone.app.R
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.policy.features.FeatureStateManager
import org.calmaphone.app.core.policy.features.model.FeatureToggleResult
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.DangerRedLight
import org.calmaphone.app.core.theme.PrimaryBlue
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import kotlinx.coroutines.launch

/**
 * Reusable Settings Card implementing the strict 4-state permission pattern:
 *
 * 1. Inactive & Missing Permissions (!isEnabled && hasMissing):
 *    Switch is OFF. Toggling ON or clicking opens [onRequestActivationFlow].
 * 2. Inactive & Permissions Ready (!isEnabled && !hasMissing):
 *    Switch is OFF. Toggling ON directly activates the feature without dialogs.
 * 3. Active & Healthy (isEnabled && !hasMissing):
 *    Switch is ON (Green). Toggling OFF directly disables the feature, after a confirmation for
 *    the features the senior's calls depend on ([disableWarningRes]).
 * 4. Active & Degraded / Missing Permissions (isEnabled && hasMissing):
 *    Amber warning border & icon. Clicking card or switch opens [onRequestActivationFlow] to fix permissions.
 */
@Composable
fun GatedFeatureCard(
    featureId: String,
    title: String,
    description: String,
    icon: ImageVector,
    onRequestActivationFlow: (String) -> Unit,
    modifier: Modifier = Modifier,
    iconTint: Color = PrimaryBlueLight,
    enabled: Boolean = true,
    onToggled: ((Boolean) -> Unit)? = null,
    onConfigureClick: (() -> Unit)? = null,
    configureButtonText: String = "",
    onCardClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val stateManager = LocalAppContainer.current.featureStateManager
    val scope = rememberCoroutineScope()

    val featureStates by stateManager.featureStatesFlow.collectAsState()
    val featureState = featureStates[featureId]

    val isEnabled = featureState?.isEnabled == true
    val missingPerms = featureState?.missingPermissions ?: emptyList()
    val hasMissing = missingPerms.isNotEmpty()
    val isDegraded = isEnabled && (hasMissing || featureState.isDegraded)
    val isFullyActive = isEnabled && !hasMissing && !featureState.isDegraded

    var showMissingPermsDialog by remember { mutableStateOf(false) }
    var confirmingDisable by remember { mutableStateOf(false) }

    val borderColor by animateColorAsState(
        targetValue = when {
            isDegraded -> WarningAmber
            isFullyActive -> SuccessGreen.copy(alpha = 0.6f)
            else -> Color(0x33FFFFFF)
        },
        label = "borderColor"
    )

    val backgroundColor by animateColorAsState(
        targetValue = when {
            isDegraded -> Color(0xFF382A0F)
            isFullyActive -> Color(0xFF0D2818)
            else -> AppSurface
        },
        label = "bgColor"
    )

    fun disableFeature() {
        scope.launch {
            stateManager.requestToggleFeature(featureId, false)
            onToggled?.invoke(false)
        }
    }

    fun handleToggle(targetState: Boolean) {
        if (!enabled) return

        if (targetState) {
            if (hasMissing) {
                onRequestActivationFlow(featureId)
                return
            }
            // Permissions Ready -> Directly enable
            scope.launch {
                val result = stateManager.requestToggleFeature(featureId, true)
                if (result is FeatureToggleResult.BlockedByPermissions) {
                    onRequestActivationFlow(featureId)
                } else if (result is FeatureToggleResult.Success) {
                    onToggled?.invoke(true)
                }
            }
        } else if (disableWarningRes(featureId) != null) {
            confirmingDisable = true
        } else {
            disableFeature()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(backgroundColor)
            .border(1.5.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable(
                enabled = enabled,
                role = if (onCardClick != null) Role.Button else Role.Switch
            ) {
                if (onCardClick != null) {
                    onCardClick()
                } else {
                    when {
                        isDegraded -> showMissingPermsDialog = true
                        !isEnabled && hasMissing -> onRequestActivationFlow(featureId)
                        else -> handleToggle(!isEnabled)
                    }
                }
            }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            when {
                                isDegraded -> WarningAmber.copy(alpha = 0.2f)
                                isFullyActive -> SuccessGreen.copy(alpha = 0.2f)
                                else -> AppSurfaceVariant
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isDegraded) Icons.Default.Warning else icon,
                        contentDescription = null,
                        tint = when {
                            isDegraded -> WarningAmber
                            isFullyActive -> SuccessGreen
                            else -> iconTint
                        },
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp)
                ) {
                    Text(
                        text = title,
                        color = if (enabled) TextPrimary else TextSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = when {
                            featureState?.isDegraded == true -> stringResource(R.string.calma_wa_degraded_title)
                            isDegraded -> stringResource(R.string.settings_feature_perms_missing)
                            isFullyActive -> stringResource(R.string.settings_feature_active)
                            hasMissing -> stringResource(R.string.settings_feature_disabled_needs_perms)
                            else -> stringResource(R.string.settings_feature_disabled_perms_ready)
                        },
                        color = when {
                            isDegraded -> WarningAmber
                            isFullyActive -> SuccessGreen
                            hasMissing -> TextSecondary
                            else -> PrimaryBlueLight
                        },
                        fontSize = 12.sp,
                        fontWeight = if (isDegraded || isFullyActive) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onConfigureClick != null) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(AppSurfaceVariant)
                                .clickable(
                                    role = Role.Button,
                                    onClick = onConfigureClick
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = configureButtonText.ifBlank { stringResource(R.string.action_configure) },
                                tint = PrimaryBlueLight,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    // 3-state checkbox / status indicator:
                    // - Inactive: outline rounded checkbox
                    // - Active: filled green checkbox with white checkmark
                    // - Degraded: filled amber checkbox with warning icon
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .then(
                                when {
                                    isDegraded -> Modifier.background(WarningAmber)
                                    isFullyActive -> Modifier.background(SuccessGreen)
                                    else -> Modifier.border(1.5.dp, TextSecondary.copy(alpha = 0.5f), RoundedCornerShape(7.dp))
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            isDegraded -> {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = stringResource(R.string.settings_feature_perms_missing),
                                    tint = Color.Black,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            isFullyActive -> {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = stringResource(R.string.settings_feature_active),
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            else -> {
                                // Unchecked outline
                            }
                        }
                    }
                }
            }

            if (description.isNotBlank()) {
                Text(
                    text = description,
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }
    }

    val disableWarning = disableWarningRes(featureId)
    if (confirmingDisable && disableWarning != null) {
        SeniorDialog(
            title = stringResource(R.string.gated_disable_confirm_title, title),
            message = stringResource(disableWarning),
            confirmLabel = stringResource(R.string.gated_disable_action),
            confirmStyle = Button3DStyle.Danger,
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = {
                confirmingDisable = false
                disableFeature()
            },
            onDismiss = { confirmingDisable = false }
        )
    }

    if (showMissingPermsDialog) {
        Dialog(
            onDismissRequest = { showMissingPermsDialog = false },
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
                    .background(AppBackground)
                    .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(24.dp))
                    .padding(20.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .scrollIndicatorColumn(scrollState, color = Color(0xFFFFFFFF), trackColor = Color(0x33FFFFFF))
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(WarningAmber.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = WarningAmber,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                color = TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                text = stringResource(R.string.gated_permissions_missing_title),
                                color = WarningAmber,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.gated_permissions_missing_desc),
                        color = TextSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        // 1. Request Permissions
                        Elevated3DButton(
                            onClick = {
                                showMissingPermsDialog = false
                                onRequestActivationFlow(featureId)
                            },
                            style = Button3DStyle.Success,
                            height = 50.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.gated_request_permissions_action),
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black
                            )
                        }

                        // 2. Disable
                        Elevated3DButton(
                            onClick = {
                                showMissingPermsDialog = false
                                scope.launch {
                                    stateManager.requestToggleFeature(featureId, false)
                                    onToggled?.invoke(false)
                                }
                            },
                            style = Button3DStyle.Danger,
                            height = 50.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Block,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.gated_disable_action),
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black
                            )
                        }

                        // 3. Cancel
                        Elevated3DButton(
                            onClick = { showMissingPermsDialog = false },
                            style = Button3DStyle.Surface,
                            height = 46.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.action_cancel),
                                color = TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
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
}

/**
 * T-214 P-18: the features whose loss takes away the senior's calls ask before turning off. A
 * stray tap on their card switched the call screen off during a review, and nothing on the card
 * said what that meant. The message is what the senior loses; every other feature still toggles
 * with one tap.
 */
private fun disableWarningRes(featureId: String): Int? = when (featureId) {
    "feature_custom_phone" -> R.string.gated_disable_confirm_phone
    "feature_incall_dialer" -> R.string.gated_disable_confirm_incall
    else -> null
}
