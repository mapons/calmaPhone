package org.calmaphone.app.features.settings

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.permissions.rememberPermissionActivationEngine
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.system.SystemSettingsNavigator
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.theme.WarningAmber
import org.calmaphone.app.features.settings.viewmodel.AdminNotificationFilterViewModel
import kotlinx.coroutines.launch

private const val LISTENER_PERMISSION_ID = "perm_notification_listener"

/**
 * The caregiver's notification filter (N-09).
 *
 * A phone set up for someone with cognitive impairment collects the same notification noise as
 * anyone else's -- store offers, game reminders, update nags. For this user each one is something
 * on the screen they cannot interpret and cannot dismiss with confidence, and each one buries the
 * two that matter: a call, and a message from family.
 *
 * The list is an ALLOW list. A block list would have to be maintained forever against apps nobody
 * chose to install; an allow list is a short statement of what this phone is for.
 *
 * T-305: the filter does nothing without Android's notification access, so switching it on asks
 * for that access and a card says so while it is missing. While Calma WA is on, WhatsApp is never
 * filtered (Calma WA counts its notifications), so its rows are hidden.
 */
@Composable
fun AdminNotificationsSubmenu(
    modifier: Modifier = Modifier,
    viewModel: AdminNotificationFilterViewModel? = null
) {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val effectiveViewModel = viewModel ?: viewModel(
        factory = AdminNotificationFilterViewModel.provideFactory(context.applicationContext as Application)
    )
    val scope = rememberCoroutineScope()

    val filterEnabled by effectiveViewModel.filterEnabled.collectAsState()
    val allowed by effectiveViewModel.allowedPackages.collectAsState()
    val calmaWaEnabled by effectiveViewModel.calmaWaEnabled.collectAsState()
    val needsListenerAccess by effectiveViewModel.needsListenerAccess.collectAsState()
    val installedApps by effectiveViewModel.switchableApps.collectAsState()

    // The caregiver may grant the access in Android's settings and come back to this screen.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) effectiveViewModel.refreshListenerAccess()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // The engine the rest of the app uses to ask for special access: it releases the kiosk and
    // opens Android's notification-access screen.
    val listenerPermission = container.featureStateManager.catalog.getPermission(LISTENER_PERMISSION_ID)
    val activationEngine = rememberPermissionActivationEngine(permissions = listOfNotNull(listenerPermission))
    val requestListenerAccess: () -> Unit = {
        if (listenerPermission != null) {
            activationEngine.requestPermission(listenerPermission)
        } else {
            SystemSettingsNavigator.openNotificationAccess(context)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SettingCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.NotificationsOff,
                        contentDescription = null,
                        tint = if (filterEnabled) SuccessGreen else TextSecondary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.admin_notification_filter_title),
                            color = TextPrimary,
                            fontSize = TextSize.label,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.admin_notification_filter_desc),
                            color = TextSecondary,
                            fontSize = TextSize.status
                        )
                    }
                    Switch(
                        checked = filterEnabled,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                // The setting is persisted first and the access request follows,
                                // so the caregiver's choice survives a refused or abandoned grant.
                                if (effectiveViewModel.setFilterEnabled(enabled)) requestListenerAccess()
                            }
                        }
                    )
                }
            }
        }

        if (needsListenerAccess) {
            item {
                SettingCard(background = AppSurfaceVariant) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.admin_notification_filter_no_access_title),
                            color = WarningAmber,
                            fontSize = TextSize.label,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.admin_notification_filter_no_access_desc),
                            color = TextSecondary,
                            fontSize = TextSize.status
                        )
                        Elevated3DButton(
                            onClick = requestListenerAccess,
                            style = Button3DStyle.Success,
                            height = 56.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.admin_notification_filter_no_access_button),
                                color = Color.White,
                                fontSize = TextSize.label,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        item {
            // The limitation, stated. A listener cannot cancel an ongoing or foreground-service
            // notification -- the platform refuses -- so a music player or a navigation app stays
            // on screen whatever this list says.
            SettingCard(background = AppSurfaceVariant) {
                Text(
                    text = stringResource(R.string.admin_notification_filter_limitation),
                    color = WarningAmber,
                    fontSize = TextSize.status,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (filterEnabled) {
            if (calmaWaEnabled) {
                item {
                    // Calma WA reads WhatsApp's notifications, so the filter never removes them.
                    SettingCard(background = AppSurfaceVariant) {
                        Text(
                            text = stringResource(R.string.admin_notification_filter_whatsapp_note),
                            color = TextSecondary,
                            fontSize = TextSize.status
                        )
                    }
                }
            }

            item {
                Text(
                    text = stringResource(R.string.admin_notification_filter_list_header),
                    color = TextSecondary,
                    fontSize = TextSize.status,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                )
            }

            items(installedApps, key = { it.packageName }) { appItem ->
                val isAllowed = appItem.packageName in allowed
                SettingCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = appItem.label,
                            color = TextPrimary,
                            fontSize = TextSize.label,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = isAllowed,
                            onCheckedChange = { allow ->
                                scope.launch { effectiveViewModel.setAppAllowed(appItem.packageName, allow) }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingCard(
    background: Color = AppSurface,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(background)
            .padding(14.dp)
    ) {
        content()
    }
}
