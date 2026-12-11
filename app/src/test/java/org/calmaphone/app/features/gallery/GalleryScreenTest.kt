package org.calmaphone.app.features.gallery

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
class GalleryScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @org.junit.Before
    fun grantPhotos() {
        // S-14: "no photos yet" is only said when the app may read photos.
        org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).grantPermissions(android.Manifest.permission.READ_MEDIA_IMAGES)
    }

    @Test
    fun emptyGallery_rendersHeaderAndEmptyStateDescription() {
        composeRule.setContent {
            GalleryScreen(
                onNavigateBack = {},
                photosLoader = { emptyList() }
            )
        }

        val title = context.getString(R.string.home_tile_gallery)
        val emptyDesc = context.getString(R.string.gallery_empty_desc)

        composeRule.onNodeWithText(title).assertExists()
        composeRule.onNodeWithText(emptyDesc).assertExists()
    }

    @Test
    fun galleryWithPhotos_rendersPhotoGrid() {
        val samplePhotos = listOf(
            GalleryPhoto(id = 1L, uri = Uri.parse("content://media/external/images/media/1"), dateAdded = 1000L),
            GalleryPhoto(id = 2L, uri = Uri.parse("content://media/external/images/media/2"), dateAdded = 2000L)
        )

        composeRule.setContent {
            GalleryScreen(
                onNavigateBack = {},
                photosLoader = { samplePhotos }
            )
        }

        val cdPhoto = context.getString(R.string.cd_photo)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithContentDescription(cdPhoto).fetchSemanticsNodes().size == 2
        }
        composeRule.onAllNodesWithContentDescription(cdPhoto).assertCountEquals(2)
    }

    @Test
    fun clickingPhoto_opensPhotoDetailViewer() {
        val samplePhoto = GalleryPhoto(
            id = 10L,
            uri = Uri.parse("content://media/external/images/media/10"),
            dateAdded = 1000L
        )

        composeRule.setContent {
            GalleryScreen(
                onNavigateBack = {},
                photosLoader = { listOf(samplePhoto) }
            )
        }

        val cdPhoto = context.getString(R.string.cd_photo)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithContentDescription(cdPhoto).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription(cdPhoto).performClick()

        // Detail viewer should be visible with zoom hint and enlarged description
        val enlargedDesc = context.getString(R.string.photo_enlarged)
        val zoomHint = context.getString(R.string.gallery_zoom_hint)
        composeRule.onNodeWithContentDescription(enlargedDesc).assertExists()
        composeRule.onNodeWithText(zoomHint).assertExists()
    }

    @Test
    fun detailViewer_clickingClose_returnsToGrid() {
        var backDispatcher: androidx.activity.OnBackPressedDispatcher? = null
        val samplePhoto = GalleryPhoto(
            id = 20L,
            uri = Uri.parse("content://media/external/images/media/20"),
            dateAdded = 2000L
        )

        composeRule.setContent {
            backDispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
                ?.onBackPressedDispatcher
            GalleryScreen(
                onNavigateBack = {},
                photosLoader = { listOf(samplePhoto) }
            )
        }

        val cdPhoto = context.getString(R.string.cd_photo)
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithContentDescription(cdPhoto).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription(cdPhoto).performClick()

        val enlargedDesc = context.getString(R.string.photo_enlarged)
        composeRule.onNodeWithContentDescription(enlargedDesc).assertExists()

        // The viewer has no VOLVER of its own any more: the shared bar (or the system gesture)
        // dispatches Back, and that closes the photo.
        composeRule.onNodeWithText(context.getString(R.string.back_to_home), ignoreCase = true).assertDoesNotExist()
        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }

        // Returning to grid
        composeRule.onNodeWithContentDescription(cdPhoto).assertExists()
    }

    /**
     * T-146 / PM-07: Permanent denial of photo permission renders the standard
     * senior "ask your family" full-screen state with a single VOLVER button.
     */
    @Test
    fun permissionPermanentlyDenied_rendersAskFamilyStateAndVolverExits() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).denyPermissions(
            android.Manifest.permission.READ_MEDIA_IMAGES,
            android.Manifest.permission.READ_EXTERNAL_STORAGE,
            "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
        )

        var backClicked = false
        composeRule.setContent {
            GalleryScreen(
                onNavigateBack = { backClicked = true }
            )
        }

        val askFamily = context.getString(R.string.permission_missing_ask_family)
        val volverButton = context.getString(R.string.back_to_home)

        composeRule.onNodeWithText(askFamily).assertExists()
        composeRule.onNodeWithText(volverButton, ignoreCase = true).assertExists().performClick()

        assertThat(backClicked).isTrue()
    }

    /**
     * T-146 / PM-07: On Android 14+ partial photo access, the one-line notice
     * is rendered and no reselect photos dialog button is shown at the senior.
     */
    @Test
    fun partialPhotoAccess_rendersPartialAccessNoticeWithoutReselectButton() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.READ_MEDIA_IMAGES)
        org.robolectric.Shadows.shadowOf(app).grantPermissions("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")

        composeRule.setContent {
            GalleryScreen(
                onNavigateBack = {},
                photosLoader = { emptyList() }
            )
        }

        val partialNotice = context.getString(R.string.gallery_partial_access_notice)
        val chooseMoreBtn = context.getString(R.string.gallery_choose_more_photos)

        composeRule.onNodeWithText(partialNotice).assertExists()
        composeRule.onNodeWithText(chooseMoreBtn, ignoreCase = true).assertDoesNotExist()
    }
}
