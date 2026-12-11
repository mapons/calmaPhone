package org.calmaphone.app.core.designsystem

import android.net.Uri
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.calmaphone.app.R
import org.calmaphone.app.core.theme.Radius
import org.calmaphone.app.core.theme.TouchTarget

/**
 * A contact row with a dedicated call button.
 * Delegates to the unified [SeniorContactCard] (T-201, S-05).
 */
@Composable
fun ContactTile3D(
    name: String,
    phoneNumber: String,
    photoUri: Uri?,
    onCallClick: () -> Unit,
    modifier: Modifier = Modifier,
    isStarred: Boolean = false,
    onOpenClick: (() -> Unit)? = null
) {
    SeniorContactCard(
        name = name,
        phoneNumber = phoneNumber,
        photoUri = photoUri,
        isStarred = isStarred,
        onClick = onOpenClick ?: onCallClick,
        modifier = modifier,
        actionSlot = {
            Elevated3DButton(
                onClick = onCallClick,
                style = Button3DStyle.Success,
                height = TouchTarget.comfortable,
                shape = RoundedCornerShape(Radius.button),
                modifier = Modifier.width(76.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Call,
                    contentDescription = stringResource(R.string.contact_call_action, name),
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    )
}
