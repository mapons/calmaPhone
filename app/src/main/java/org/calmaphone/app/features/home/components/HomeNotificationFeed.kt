package org.calmaphone.app.features.home.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.PhoneMissed
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.SignalCellularOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.seniorClickable
import org.calmaphone.app.core.policy.ReachabilityProblem
import org.calmaphone.app.core.theme.FeedSurface
import org.calmaphone.app.core.theme.OnFeedSurface
import org.calmaphone.app.core.theme.OnFeedSurfaceVariant
import org.calmaphone.app.features.home.HomeNotificationItem


private val GreenCircle = Color(0xFF22C55E)
// T-213 R-03: SMS alerts match the blue Mensajes tile; WhatsApp alerts keep WhatsApp's green,
// so the two kinds of message are tellable apart at a glance.
private val BlueCircle = Color(0xFF2563EB)
private val WhatsAppGreen = Color(0xFF25D366)
private val SalmonCircle = Color(0xFFFFB4AB)
private val RedIcon = Color(0xFFBA1A1A)
private val AmberCircle = Color(0xFFFEF3C7)
private val AmberIcon = Color(0xFFD97706)

@Composable
fun HomeNotificationFeed(
    notificationItems: List<HomeNotificationItem>,
    onMessagesClick: () -> Unit,
    /** T-213 R-03: receives the single unread sender's name, or null when there are several. */
    onWhatsAppClick: (String?) -> Unit,
    onMissedCallClick: () -> Unit,
    onSoundAlertClick: () -> Unit,
    onHangUpWhatsAppCall: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (notificationItems.isEmpty()) return

    // T-214 (P-14): 8 dp, not 20, on top of the home's own 16 dp. On a 320 dp phone the wider
    // inset left a card title like "1 llamada perdida" ~150 dp and broke it over two lines.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        notificationItems.forEach { item ->
            when (item) {
                is HomeNotificationItem.ActiveWhatsAppCall -> {
                    NotificationCard(
                        icon = Icons.Default.CallEnd,
                        iconBackground = SalmonCircle,
                        iconTint = RedIcon,
                        title = stringResource(R.string.feed_wa_call_title),
                        subtitle = stringResource(R.string.feed_wa_call_subtitle),
                        onClick = onHangUpWhatsAppCall
                    )
                }

                is HomeNotificationItem.UnreadMessages -> {
                    NotificationCard(
                        icon = Icons.AutoMirrored.Filled.Chat,
                        iconBackground = if (item.isWhatsApp) WhatsAppGreen else BlueCircle,
                        iconTint = Color.White,
                        title = if (item.isWhatsApp) {
                            pluralStringResource(R.plurals.feed_unread_whatsapp, item.totalCount, item.totalCount)
                        } else {
                            pluralStringResource(R.plurals.feed_unread_messages, item.totalCount, item.totalCount)
                        },
                        subtitle = item.sendersSummary,
                        onClick = {
                            if (item.isWhatsApp) onWhatsAppClick(item.singleSender) else onMessagesClick()
                        }
                    )
                }

                is HomeNotificationItem.MissedCalls -> {
                    NotificationCard(
                        icon = Icons.AutoMirrored.Filled.PhoneMissed,
                        iconBackground = SalmonCircle,
                        iconTint = RedIcon,
                        title = pluralStringResource(R.plurals.feed_missed_calls, item.totalCount, item.totalCount),
                        subtitle = "${item.callerSummary} (${item.timeAgo})",
                        onClick = onMissedCallClick
                    )
                }

                is HomeNotificationItem.LowBatteryAlert -> {
                    NotificationCard(
                        icon = Icons.Default.BatteryAlert,
                        iconBackground = AmberCircle,
                        iconTint = AmberIcon,
                        title = stringResource(R.string.feed_battery_low_title, item.percentage),
                        subtitle = stringResource(R.string.feed_battery_low_subtitle),
                        onClick = {}
                    )
                }

                is HomeNotificationItem.SilenceRiskAlert -> {
                    NotificationCard(
                        icon = Icons.AutoMirrored.Filled.VolumeOff,
                        iconBackground = SalmonCircle,
                        iconTint = RedIcon,
                        title = stringResource(R.string.home_alert_silenced_title),
                        subtitle = stringResource(R.string.home_alert_silenced_subtitle),
                        onClick = onSoundAlertClick
                    )
                }

                // K-05: the phone cannot be reached. Airplane mode is the one that matters most:
                // one tap in the shade puts the device here and nothing used to say so.
                is HomeNotificationItem.UnreachableAlert -> {
                    val problem = item.problem
                    NotificationCard(
                        icon = when (problem) {
                            ReachabilityProblem.AIRPLANE_MODE -> Icons.Default.AirplanemodeActive
                            ReachabilityProblem.NO_SIM,
                            ReachabilityProblem.NO_COVERAGE -> Icons.Default.SignalCellularOff
                            else -> Icons.AutoMirrored.Filled.VolumeOff
                        },
                        iconBackground = SalmonCircle,
                        iconTint = RedIcon,
                        title = stringResource(
                            when (problem) {
                                ReachabilityProblem.AIRPLANE_MODE -> R.string.home_alert_airplane_title
                                ReachabilityProblem.NO_SIM -> R.string.home_alert_no_sim_title
                                ReachabilityProblem.NO_COVERAGE -> R.string.home_alert_no_coverage_title
                                ReachabilityProblem.UNRECOVERABLE_SILENCE,
                                ReachabilityProblem.RECOVERABLE_SILENCE -> R.string.home_alert_silenced_title
                            }
                        ),
                        subtitle = stringResource(
                            when (problem) {
                                ReachabilityProblem.AIRPLANE_MODE -> R.string.home_alert_airplane_subtitle
                                ReachabilityProblem.NO_SIM -> R.string.home_alert_no_sim_subtitle
                                ReachabilityProblem.NO_COVERAGE -> R.string.home_alert_no_coverage_subtitle
                                ReachabilityProblem.UNRECOVERABLE_SILENCE,
                                ReachabilityProblem.RECOVERABLE_SILENCE -> R.string.home_alert_silenced_subtitle
                            }
                        ),
                        onClick = when (problem) {
                            ReachabilityProblem.UNRECOVERABLE_SILENCE,
                            ReachabilityProblem.RECOVERABLE_SILENCE -> onSoundAlertClick
                            // Airplane mode cannot be turned off without Device Owner, and the
                            // settings screen is a place a senior must not be sent alone.
                            else -> ({})
                        }
                    )
                }

                is HomeNotificationItem.SafeModeAlert -> {
                    NotificationCard(
                        icon = Icons.Default.Warning,
                        iconBackground = SalmonCircle,
                        iconTint = RedIcon,
                        title = stringResource(R.string.home_alert_safe_mode_title),
                        subtitle = stringResource(R.string.home_alert_safe_mode_subtitle),
                        onClick = {}
                    )
                }

                is HomeNotificationItem.CapabilityAlert -> {
                    val (titleRes, subtitleRes) = when (item.type) {
                        HomeNotificationItem.CapabilityLossType.HOME_ROLE ->
                            Pair(R.string.home_alert_role_home_title, R.string.home_alert_role_home_subtitle)
                        HomeNotificationItem.CapabilityLossType.DIALER_ROLE ->
                            Pair(R.string.home_alert_role_dialer_title, R.string.home_alert_role_dialer_subtitle)
                        HomeNotificationItem.CapabilityLossType.NOTIFICATION_LISTENER ->
                            Pair(R.string.home_alert_listener_disconnected_title, R.string.home_alert_listener_disconnected_subtitle)
                    }
                    NotificationCard(
                        icon = Icons.Default.Warning,
                        iconBackground = AmberCircle,
                        iconTint = AmberIcon,
                        title = stringResource(titleRes),
                        subtitle = stringResource(subtitleRes),
                        onClick = {}
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(
    icon: ImageVector,
    iconBackground: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(FeedSurface)
            .seniorClickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(iconBackground),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(28.dp)
            )
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = title,
                color = OnFeedSurface,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                // T-213 R-03: "1 mensaje de WhatsApp" must never truncate to "1 mensaje de
                // Whats…" — the brand is the information. Two lines before ellipsizing.
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            // S-06: three lines, not one. The subtitle is the instruction ("Nobody can call you.
            // Ask for help to turn it off"), and a single line at 18 sp cut it to "Nobody can
            // call you. Ask…" on a 360 dp phone.
            Text(
                text = subtitle,
                color = OnFeedSurfaceVariant,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
