package org.calmaphone.app.features.camera

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CameraScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun permissionDenied_rendersPermissionNeededPrompt() {
        composeRule.setContent {
            CameraScreen()
        }

        val prompt = context.getString(R.string.camera_permission_needed)
        val allowButton = context.getString(R.string.camera_permission_allow)

        composeRule.onNodeWithText(prompt).assertExists()
        composeRule.onNodeWithText(allowButton, ignoreCase = true).assertExists()
    }

    @Test
    fun galleryTab_whenEmpty_rendersEmptyState() {
        composeRule.setContent {
            CameraScreen(
                photosLoader = { emptyList() }
            )
        }

        // Switch to gallery tab
        val galleryTabLabel = context.getString(R.string.open_gallery)
        composeRule.onNodeWithText(galleryTabLabel, ignoreCase = true).performClick()

        val emptyText = context.getString(R.string.gallery_empty)
        composeRule.onNodeWithText(emptyText).assertExists()
    }

    @Test
    fun galleryTab_withPhotos_rendersPhotoGrid() {
        val samplePhotos = listOf(
            CameraPhoto(id = 1L, uri = Uri.parse("content://media/external/images/media/1"), dateAdded = 1000L),
            CameraPhoto(id = 2L, uri = Uri.parse("content://media/external/images/media/2"), dateAdded = 2000L)
        )

        composeRule.setContent {
            CameraScreen(
                photosLoader = { samplePhotos }
            )
        }

        val galleryTabLabel = context.getString(R.string.open_gallery)
        composeRule.onNodeWithText(galleryTabLabel, ignoreCase = true).performClick()
        composeRule.waitForIdle()

        val cdPhoto = context.getString(R.string.cd_photo)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithContentDescription(cdPhoto).fetchSemanticsNodes().size == 2
        }
        composeRule.onAllNodesWithContentDescription(cdPhoto).assertCountEquals(2)
    }

    @Test
    fun galleryTab_clickingPhoto_opensDetailViewerAndCanReturn() {
        var backDispatcher: androidx.activity.OnBackPressedDispatcher? = null
        val samplePhoto = CameraPhoto(
            id = 5L,
            uri = Uri.parse("content://media/external/images/media/5"),
            dateAdded = 1000L
        )

        composeRule.setContent {
            backDispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
                ?.onBackPressedDispatcher
            CameraScreen(
                photosLoader = { listOf(samplePhoto) }
            )
        }

        val galleryTabLabel = context.getString(R.string.open_gallery)
        composeRule.onNodeWithText(galleryTabLabel, ignoreCase = true).performClick()
        composeRule.waitForIdle()

        val cdPhoto = context.getString(R.string.cd_photo)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithContentDescription(cdPhoto).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription(cdPhoto).performClick()

        // Detail viewer is displayed
        val enlargedDesc = context.getString(R.string.photo_enlarged)
        composeRule.onNodeWithContentDescription(enlargedDesc).assertExists()

        // Click close / back to home
        // The viewer has no VOLVER of its own any more: the shared bar (or the system gesture)
        // dispatches Back, and that closes the photo.
        composeRule.onNodeWithText(context.getString(R.string.back_to_home), ignoreCase = true).assertDoesNotExist()
        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }

        // Returned to photo grid
        composeRule.onNodeWithContentDescription(cdPhoto).assertExists()
    }

    @Test
    fun switchingTabs_returnsToCaptureMode() {
        composeRule.setContent {
            CameraScreen(
                photosLoader = { emptyList() }
            )
        }

        val galleryTabLabel = context.getString(R.string.open_gallery)
        val photoTabLabel = context.getString(R.string.camera_mode_photo)

        // Switch to gallery
        composeRule.onNodeWithText(galleryTabLabel, ignoreCase = true).performClick()
        val emptyText = context.getString(R.string.gallery_empty)
        composeRule.onNodeWithText(emptyText).assertExists()

        // Switch back to photo capture
        composeRule.onNodeWithText(photoTabLabel, ignoreCase = true).performClick()
        val prompt = context.getString(R.string.camera_permission_needed)
        composeRule.onNodeWithText(prompt).assertExists()
    }

    /**
     * T-146 / PM-07: Permanent denial of camera permission renders the standard
     * senior "ask your family" full-screen state with a single VOLVER button.
     */
    @Test
    fun cameraPermanentlyDenied_rendersAskFamilyStateAndVolverExits() {
        val app = ApplicationProvider.getApplicationContext<org.calmaphone.app.CalmaLauncherApp>()
        kotlinx.coroutines.runBlocking {
            app.container.featureStateManager.markPermissionRequested("perm_camera")
            app.container.featureStateManager.markPermissionPermanentlyDenied("perm_camera", true)
        }

        var backClicked = false
        composeRule.setContent {
            CameraScreen(
                onNavigateBack = { backClicked = true }
            )
        }

        val askFamily = context.getString(R.string.permission_missing_ask_family)
        val allowButton = context.getString(R.string.camera_permission_allow)
        val volverButton = context.getString(R.string.back_to_home)

        composeRule.onNodeWithText(askFamily).assertExists()
        composeRule.onNodeWithText(allowButton, ignoreCase = true).assertDoesNotExist()
        composeRule.onNodeWithText(volverButton, ignoreCase = true).assertExists().performClick()

        assertThat(backClicked).isTrue()

        // Clean up
        kotlinx.coroutines.runBlocking {
            app.container.featureStateManager.markPermissionPermanentlyDenied("perm_camera", false)
        }
    }
}
