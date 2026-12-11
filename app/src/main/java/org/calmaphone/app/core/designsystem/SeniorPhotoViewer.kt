package org.calmaphone.app.core.designsystem

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import org.calmaphone.app.R
import org.calmaphone.app.core.theme.Radius
import org.calmaphone.app.core.theme.Spacing
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.theme.WarningAmber

/**
 * A single photo, full screen, with pinch and double-tap zoom (F-08).
 *
 * The gallery and the camera each had one of these. They were not quite the same: the camera's
 * lacked the double-tap zoom and put its close button top-RIGHT in surface grey, while the
 * gallery's put a red back button top-LEFT. So the senior learned where the way out is, went to
 * the same picture from the other app, and found it somewhere else in a different colour.
 *
 * The gallery's version is the one kept -- red, top-left, and matching the back bar every other
 * screen has at the bottom -- and the camera gains the double-tap it was missing.
 */
@Composable
fun SeniorPhotoViewer(
    uri: Uri,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offsetX by remember(uri) { mutableFloatStateOf(0f) }
    var offsetY by remember(uri) { mutableFloatStateOf(0f) }

    // The host's VOLVER bar dispatches Back, and so does the system gesture: either closes the
    // photo. The viewer used to add its own VOLVER on top, a second exit on the same screen.
    BackHandler(onBack = onClose)

    fun resetZoom() {
        scale = 1f
        offsetX = 0f
        offsetY = 0f
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(uri) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        if (scale > 1f) {
                            offsetX += pan.x
                            offsetY += pan.y
                        } else {
                            resetZoom()
                        }
                    }
                }
                .pointerInput(uri) {
                    detectTapGestures(
                        onDoubleTap = { if (scale > 1.2f) resetZoom() else scale = 2.5f }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = uri,
                contentDescription = stringResource(R.string.photo_enlarged),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY
                    ),
                contentScale = ContentScale.Fit
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(Spacing.xl)
                .clip(RoundedCornerShape(Radius.button))
                .background(Color(0x99000000))
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.ZoomIn,
                    contentDescription = null,
                    tint = WarningAmber,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.gallery_zoom_hint),
                    color = Color.White,
                    fontSize = TextSize.label,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
