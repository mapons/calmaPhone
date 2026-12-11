package org.calmaphone.app.features.settings.security

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import org.calmaphone.app.R
import org.calmaphone.app.core.admin.KioskGate
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.policy.LockReason
import org.calmaphone.app.core.policy.LockState
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.theme.WarningAmber

/**
 * T-313: which lock the phone has, and what the policy says about it.
 *
 * - Standard mode ([LockReason.MANAGED_BY_ANDROID]): there is no padlock, Android's own lock is the
 *   phone's lock. The card says so and offers Android's security settings.
 * - Device Owner ([LockReason.AVAILABLE]): the caregiver chooses the lock type, the Calma padlock
 *   or Android's lock. The two-locks warning shows when the padlock is chosen while Android also
 *   has a lock, and the no-lock warning when Android's lock is chosen but is set to None. The
 *   button to Android's security settings shows whenever Android's lock is the one in charge.
 *
 * @param hasAndroidLock whether Android's own lock is set (PIN, pattern, password, fingerprint);
 *   the caller computes it with `SystemStateProbe.hasSystemLockScreen`.
 * @param onSelectPadlock called with `true` for the Calma padlock and `false` for Android's lock.
 */
@Composable
fun ScreenLockCard(
    lockState: LockState,
    hasAndroidLock: Boolean,
    onSelectPadlock: (Boolean) -> Unit
) {
    val isChoosable = lockState.reason == LockReason.AVAILABLE
    val androidLockInCharge = !lockState.isActive
    val noEffectiveLock = isChoosable && androidLockInCharge && !hasAndroidLock

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppSurface)
            .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (isChoosable) {
            Text(
                text = stringResource(R.string.security_lock_type_title),
                color = TextPrimary,
                fontSize = TextSize.caregiverFloor,
                fontWeight = FontWeight.Bold
            )
            LockTypeOption(
                title = stringResource(R.string.security_lock_option_padlock),
                description = stringResource(R.string.security_lock_option_padlock_desc),
                selected = lockState.isActive,
                onSelect = { onSelectPadlock(true) }
            )
            LockTypeOption(
                title = stringResource(R.string.security_lock_option_android),
                description = stringResource(R.string.security_lock_option_android_desc),
                selected = !lockState.isActive,
                onSelect = { onSelectPadlock(false) }
            )
            if (lockState.hasTwoLocks) {
                LockWarning(stringResource(R.string.security_lock_two_locks_warning))
            }
            if (noEffectiveLock) {
                LockWarning(stringResource(R.string.security_lock_none_warning))
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = PrimaryBlueLight,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.security_lock_managed_by_android),
                        color = TextPrimary,
                        fontSize = TextSize.caregiverFloor,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 1.2.em
                    )
                    Text(
                        text = stringResource(R.string.security_lock_managed_by_android_desc),
                        color = TextSecondary,
                        fontSize = TextSize.MINIMUM_CAREGIVER,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 1.25.em
                    )
                }
            }
        }

        if (androidLockInCharge) {
            ManageAndroidLockButton()
        }
    }
}

/** One radio row of the lock-type choice. The whole row is the target and one TalkBack node. */
@Composable
private fun LockTypeOption(
    title: String,
    description: String,
    selected: Boolean,
    onSelect: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AppSurfaceVariant)
            .border(2.dp, if (selected) SuccessGreen else Color(0x33FFFFFF), shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 64.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Display only: the row owns the click, so the state is announced once.
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = SuccessGreen)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                color = TextPrimary,
                fontSize = TextSize.caregiverFloor,
                fontWeight = FontWeight.Bold,
                lineHeight = 1.2.em
            )
            Text(
                text = description,
                color = TextSecondary,
                fontSize = TextSize.MINIMUM_CAREGIVER,
                fontWeight = FontWeight.Medium,
                lineHeight = 1.25.em
            )
        }
    }
}

@Composable
private fun LockWarning(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = null,
            tint = WarningAmber,
            modifier = Modifier.size(24.dp)
        )
        Text(
            text = text,
            color = WarningAmber,
            fontSize = TextSize.MINIMUM_CAREGIVER,
            fontWeight = FontWeight.Medium,
            lineHeight = 1.25.em,
            modifier = Modifier.weight(1f)
        )
    }
}

/** Shortcut to Android's security settings, for when Android's lock is the phone's lock. */
@Composable
private fun ManageAndroidLockButton() {
    val context = LocalContext.current
    Elevated3DButton(
        onClick = {
            (context as? Activity)?.let { KioskGate.releaseForSystemScreen(it) }
            try {
                context.startActivity(
                    Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                        if (context !is Activity) flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                )
            } catch (e: Exception) {
                Toast.makeText(context, context.getString(R.string.security_open_settings_failed), Toast.LENGTH_SHORT).show()
            }
        },
        style = Button3DStyle.Warning,
        height = 50.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Default.Security, null, tint = Color.Black, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            stringResource(R.string.security_manage_android_lock),
            color = Color.Black,
            fontSize = TextSize.MINIMUM_CAREGIVER,
            fontWeight = FontWeight.Black
        )
    }
}
