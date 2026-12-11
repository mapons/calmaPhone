package org.calmaphone.app.features.settings.sound

import android.media.RingtoneManager
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.HideSystemBarsInDialog
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary

@Composable
fun SystemRingtonePickerDialog(
    title: String,
    ringtoneType: Int,
    currentUriString: String?,
    onDismiss: () -> Unit,
    onSelectUri: (Uri?, String) -> Unit
) {
    val context = LocalContext.current
    val ringtoneList = remember {
        val list = mutableListOf<Pair<String, Uri?>>()
        try {
            val defaultUri = RingtoneManager.getDefaultUri(ringtoneType)
            val defaultRingtone = RingtoneManager.getRingtone(context, defaultUri)
            val defaultName = context.getString(R.string.settings_default_ringtone)
            val defaultTitle = defaultRingtone?.getTitle(context) ?: defaultName
            list.add("$defaultName ($defaultTitle)" to defaultUri)

            val ringtoneManager = RingtoneManager(context).apply {
                setType(ringtoneType)
            }
            val cursor = ringtoneManager.cursor
            while (cursor.moveToNext()) {
                val titleName = cursor.getString(RingtoneManager.TITLE_COLUMN_INDEX)
                val uri = ringtoneManager.getRingtoneUri(cursor.position)
                list.add(titleName to uri)
            }
        } catch (e: Exception) {
            android.util.Log.e("RingtonePicker", "Error querying system ringtones", e)
        }
        list
    }

    var selectedUri by remember {
        mutableStateOf(currentUriString?.let { Uri.parse(it) } ?: RingtoneManager.getDefaultUri(ringtoneType))
    }
    var selectedTitle by remember { mutableStateOf("") }
    var currentPlayingRingtone by remember { mutableStateOf<android.media.Ringtone?>(null) }

    val stopRingtoneQuietly: () -> Unit = {
        try {
            currentPlayingRingtone?.stop()
        } catch (e: Exception) {
            android.util.Log.d("SystemRingtonePicker", "Failed to stop preview ringtone", e)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            stopRingtoneQuietly()
        }
    }

    AlertDialog(
        onDismissRequest = {
            stopRingtoneQuietly()
            onDismiss()
        },
        title = {
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            HideSystemBarsInDialog()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
            ) {
                if (ringtoneList.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.sound_no_ringtones_found), color = TextSecondary)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(ringtoneList) { (itemTitle, itemUri) ->
                            val isSelected = selectedUri == itemUri
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) Color(0xFF1E3A5F) else AppSurfaceVariant)
                                    .border(1.5.dp, if (isSelected) PrimaryBlueLight else Color(0x22FFFFFF), RoundedCornerShape(12.dp))
                                    .clickable {
                                        selectedUri = itemUri
                                        selectedTitle = itemTitle
                                        stopRingtoneQuietly()
                                        if (itemUri != null) {
                                            val r = RingtoneManager.getRingtone(context, itemUri)
                                            r?.play()
                                            currentPlayingRingtone = r
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (ringtoneType == RingtoneManager.TYPE_RINGTONE) Icons.Default.MusicNote else Icons.Default.NotificationsActive,
                                        contentDescription = null,
                                        tint = if (isSelected) PrimaryBlueLight else TextSecondary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = itemTitle,
                                        color = if (isSelected) Color.White else TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = PrimaryBlueLight,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Elevated3DButton(
                onClick = {
                    stopRingtoneQuietly()
                    onSelectUri(selectedUri, selectedTitle)
                    onDismiss()
                },
                style = Button3DStyle.Success,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.sound_select_action), color = Color.White, fontWeight = FontWeight.Black)
            }
        },
        dismissButton = {
            Elevated3DButton(
                onClick = {
                    stopRingtoneQuietly()
                    onDismiss()
                },
                style = Button3DStyle.Surface,
                height = 44.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.action_cancel), color = TextPrimary)
            }
        },
        containerColor = AppSurface,
        shape = RoundedCornerShape(20.dp)
    )
}
