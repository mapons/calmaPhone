package org.calmaphone.app.features.settings.media

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T-312: what the caregiver sees on the "Camera and photos" screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminCameraPhotosSubmenuTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val application: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun theCameraAndGalleryCards_areShown() {
        composeRule.setContent { AdminCameraPhotosSubmenu() }

        composeRule.onNodeWithText(application.getString(R.string.integrated_camera_title)).assertExists()
        composeRule.onNodeWithText(application.getString(R.string.integrated_camera_desc)).assertExists()
        composeRule.onNodeWithText(application.getString(R.string.integrated_gallery_title)).assertExists()
        composeRule.onNodeWithText(application.getString(R.string.integrated_gallery_desc)).assertExists()
    }

    @Test
    fun theTitle_isAStringResource() {
        assertThat(application.getString(R.string.camera_photos_submenu_title)).isNotEmpty()
    }
}
