package org.calmaphone.app.features.settings.main

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.policy.PermissionQualityReport
import org.calmaphone.app.core.system.SystemSettingsNavigator
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber

/**
 * The one permissions warning of the admin health banner: permissions that are missing, granted
 * only partially, or granted "only this time" and expired. The home role and device admin have
 * their own cards and are not part of it (see [AdminHealthModel]).
 *
 * The primary action opens the in-app permissions screen; the secondary one opens Android's app
 * info, the only place where an "only this time" or partial photo grant can be upgraded.
 */
@Composable
fun PermissionsAttentionCard(
    hasMissingPermissions: Boolean,
    quality: PermissionQualityReport,
    onOpenPermissions: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenAppInfo: (Context) -> Unit = { SystemSettingsNavigator.openAppDetails(it) }
) {
    if (!hasMissingPermissions && !quality.hasWarnings) return

    val context = LocalContext.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF3E2723))
            .border(2.dp, WarningAmber, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, tint = WarningAmber, modifier = Modifier.size(30.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = stringResource(R.string.permission_quality_title),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(
                            if (hasMissingPermissions) R.string.admin_card_permissions_missing else R.string.permission_quality_subtitle
                        ),
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            if (quality.revoked.isNotEmpty()) {
                Text(
                    text = stringResource(
                        R.string.permission_quality_one_time,
                        quality.revoked.joinToString(", ") { shortPermissionName(it, context) }
                    ),
                    color = WarningAmber,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (quality.partialPhotos) {
                Text(
                    text = stringResource(R.string.permission_quality_partial_photos),
                    color = WarningAmber,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Elevated3DButton(
                onClick = onOpenPermissions,
                style = Button3DStyle.Danger,
                height = 48.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.permissions_tap_to_grant), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Black)
            }

            Elevated3DButton(
                onClick = { onOpenAppInfo(context) },
                style = Button3DStyle.Surface,
                height = 48.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.permission_review_in_settings), color = WarningAmber, fontSize = 13.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}

/** Human-readable short name for permission display. */
private fun shortPermissionName(permission: String, context: Context): String = when (permission.substringAfterLast('.')) {
    "CAMERA" -> context.getString(R.string.permission_camera)
    "RECORD_AUDIO" -> context.getString(R.string.permission_audio)
    "READ_CONTACTS", "WRITE_CONTACTS" -> context.getString(R.string.permission_contacts)
    "READ_SMS", "RECEIVE_SMS", "SEND_SMS" -> context.getString(R.string.permission_sms)
    "CALL_PHONE", "READ_PHONE_STATE", "ANSWER_PHONE_CALLS" -> context.getString(R.string.permission_phone_calls)
    "POST_NOTIFICATIONS" -> context.getString(R.string.permission_notifications)
    "READ_MEDIA_IMAGES", "READ_EXTERNAL_STORAGE" -> context.getString(R.string.open_gallery)
    else -> permission.substringAfterLast('.')
}
