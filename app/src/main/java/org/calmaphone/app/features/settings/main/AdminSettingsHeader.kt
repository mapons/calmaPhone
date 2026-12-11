package org.calmaphone.app.features.settings.main

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.features.settings.AdminSubmenu

/**
 * Title row of the admin screen. On the main menu it also shows the version badge; a long press
 * on the badge opens the crash diagnostics for support (T-307), which are deliberately not a
 * health warning.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AdminSettingsHeader(
    currentSubmenu: AdminSubmenu,
    versionName: String,
    versionCode: Int,
    modifier: Modifier = Modifier
) {
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // T-214 (P-14): the title takes the room left by the version chip, so on a 320 dp phone it
        // wraps instead of pushing the chip into two lines against its edge.
        Text(
            text = stringResource(currentSubmenu.titleRes),
            color = TextPrimary,
            fontSize = if (currentSubmenu == AdminSubmenu.MAIN) 21.sp else 20.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.weight(1f)
        )

        if (currentSubmenu == AdminSubmenu.MAIN) {
            Box(
                modifier = Modifier
                    .padding(start = 8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(AppSurfaceVariant)
                    .combinedClickable(
                        onClick = {},
                        onLongClickLabel = stringResource(R.string.admin_version_badge_open_diagnostics),
                        onLongClick = { showDiagnostics = true }
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "v$versionName ($versionCode)",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }

    if (showDiagnostics) {
        CrashDiagnosticsDialog(onDismiss = { showDiagnostics = false })
    }
}
