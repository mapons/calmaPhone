package org.calmaphone.app.features.settings.media

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.features.settings.components.GatedFeatureCard

/**
 * T-312: the caregiver's "Camera and photos" screen: the camera app and the separate gallery app.
 * Neither has options of its own, so the screen is two feature cards and needs no ViewModel; the
 * cards switch the features through the `FeatureStateManager`.
 *
 * Not reachable from the admin menu yet; T-314 wires it in and removes "Integrated apps".
 */
@Composable
fun AdminCameraPhotosSubmenu(
    modifier: Modifier = Modifier,
    onRequestActivationFlow: (String) -> Unit = {}
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .scrollIndicatorColumn(scrollState)
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        GatedFeatureCard(
            featureId = "feature_custom_camera",
            title = stringResource(R.string.integrated_camera_title),
            description = stringResource(R.string.integrated_camera_desc),
            icon = Icons.Default.PhotoCamera,
            iconTint = PrimaryBlueLight,
            onRequestActivationFlow = onRequestActivationFlow
        )
        GatedFeatureCard(
            featureId = "feature_custom_gallery",
            title = stringResource(R.string.integrated_gallery_title),
            description = stringResource(R.string.integrated_gallery_desc),
            icon = Icons.Default.Photo,
            iconTint = PrimaryBlueLight,
            onRequestActivationFlow = onRequestActivationFlow
        )
    }
}

/**
 * The admin menu entry's title, so the menu (T-314) and this screen name it the same way. Not a
 * `const`: R ids are not compile-time constants in this module, and a `const val` read from another
 * file compiled to a getter that does not exist (NoSuchMethodError at runtime).
 */
object AdminCameraPhotosTexts {
    val TITLE_RES: Int = R.string.camera_photos_submenu_title
}
