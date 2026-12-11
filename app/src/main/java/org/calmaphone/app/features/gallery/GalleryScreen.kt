package org.calmaphone.app.features.gallery

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import org.calmaphone.app.core.util.ObserveContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.stringResource
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.SeniorPhotoViewer
import org.calmaphone.app.core.designsystem.seniorClickable
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize

data class GalleryPhoto(
    val id: Long,
    val uri: Uri,
    val dateAdded: Long
)

@Composable
fun GalleryScreen(
    onNavigateBack: () -> Unit,
    photosLoader: (suspend (Context) -> List<GalleryPhoto>)? = null
) {
    val context = LocalContext.current
    var photos by remember { mutableStateOf<List<GalleryPhoto>>(emptyList()) }
    var selectedPhoto by remember { mutableStateOf<GalleryPhoto?>(null) }

    // A-04 / T-146: "Select photos" on Android 14 grants READ_MEDIA_VISUAL_USER_SELECTED without
    // READ_MEDIA_IMAGES. Show a one-line notice instead of raising the reselect dialog at the senior.
    var hasPartialPhotoAccess by remember { mutableStateOf(isPartialPhotoAccess(context)) }
    var hasPhotoAccess by remember { mutableStateOf(hasAnyPhotoAccess(context)) }

    val permissionLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(permissionLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPartialPhotoAccess = isPartialPhotoAccess(context)
                hasPhotoAccess = hasAnyPhotoAccess(context)
            }
        }
        permissionLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { permissionLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // F-02: load once, then react to the provider.
    //
    // This was `while (true) { photos = loadGalleryPhotos(context); delay(2000) }` with no
    // dispatcher, so a full MediaStore cursor over the device's images ran on the MAIN thread
    // every two seconds for as long as the gallery was open -- jank on exactly the hardware this
    // targets, and it kept the CPU busy while the senior simply looked at a photo. The camera tab
    // next to it already did the right thing.
    val scope = rememberCoroutineScope()
    suspend fun reloadPhotos() {
        val loaded = withContext(Dispatchers.IO) {
            photosLoader?.invoke(context) ?: loadGalleryPhotos(context)
        }
        withContext(Dispatchers.Main.immediate) {
            photos = loaded
        }
    }
    LaunchedEffect(Unit) { reloadPhotos() }
    ObserveContent(uris = listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)) {
        scope.launch { reloadPhotos() }
    }

    BackHandler(enabled = selectedPhoto != null) {
        selectedPhoto = null
    }

    BackHandler(enabled = selectedPhoto == null) {
        onNavigateBack()
    }

    if (selectedPhoto != null) {
        // Fullscreen Viewer with Pinch-to-Zoom
        PhotoDetailViewer(
            photo = selectedPhoto!!,
            onClose = { selectedPhoto = null }
        )
    } else {
        // Simple Photos Grid
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(AppBackground)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.home_tile_gallery),
                    color = TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (!hasPhotoAccess) {
                // S-14 / T-146: no photo permission at all is not "no photos yet".
                // Standard senior full-screen state: big icon + ask family + single VOLVER
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Text(
                            text = stringResource(R.string.permission_missing_ask_family),
                            color = TextSecondary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(28.dp))
                        Elevated3DButton(
                            onClick = onNavigateBack,
                            style = Button3DStyle.Surface,
                            height = 64.dp,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                                tint = TextPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.back_to_home).uppercase(),
                                color = TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else {
                if (hasPartialPhotoAccess) {
                    // T-146: On Android 14+ partial photo access, show a one-line notice instead of raising the system reselect dialog
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppSurface)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.gallery_partial_access_notice),
                            color = TextSecondary,
                            fontSize = TextSize.label,
                            fontWeight = FontWeight.Medium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                if (photos.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.gallery_empty_desc),
                                color = TextSecondary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(photos, key = { it.id }) { photo ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(AppSurface)
                                    .border(2.dp, Color(0x33FFFFFF), RoundedCornerShape(20.dp))
                                    .seniorClickable { selectedPhoto = photo }
                            ) {
                                AsyncImage(
                                    model = photo.uri,
                                    contentDescription = stringResource(R.string.cd_photo),
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PhotoDetailViewer(
    photo: GalleryPhoto,
    onClose: () -> Unit
) {
    // F-08: one viewer, shared with the camera, which had a near-copy of this one.
    SeniorPhotoViewer(uri = photo.uri, onClose = onClose)
}

/** S-14: whether the app may read any photos at all (full, partial or legacy storage access). */
private fun hasAnyPhotoAccess(context: Context): Boolean {
    fun granted(permission: String) =
        androidx.core.content.ContextCompat.checkSelfPermission(context, permission) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        granted(android.Manifest.permission.READ_MEDIA_IMAGES) ||
            granted("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
    } else {
        granted(android.Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

/** True when Android 14's partial photo access is in force: some photos, not all. */
private fun isPartialPhotoAccess(context: Context): Boolean {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
    fun granted(permission: String) =
        androidx.core.content.ContextCompat.checkSelfPermission(context, permission) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    return granted("android.permission.READ_MEDIA_VISUAL_USER_SELECTED") &&
        !granted(android.Manifest.permission.READ_MEDIA_IMAGES)
}

private fun loadGalleryPhotos(context: Context): List<GalleryPhoto> {
    val list = mutableListOf<GalleryPhoto>()
    val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val projection = arrayOf(
        MediaStore.Images.Media._ID,
        MediaStore.Images.Media.DATE_ADDED
    )

    try {
        val cursor = context.contentResolver.query(
            uri,
            projection,
            null,
            null,
            "${MediaStore.Images.Media.DATE_ADDED} DESC"
        )
        cursor?.use {
            val idIndex = it.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val dateIndex = it.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)

            var count = 0
            while (it.moveToNext() && count < 50) {
                val id = it.getLong(idIndex)
                val dateAdded = it.getLong(dateIndex)
                val photoUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)

                list.add(GalleryPhoto(id = id, uri = photoUri, dateAdded = dateAdded))
                count++
            }
        }
    } catch (e: Exception) {
        Log.e("GalleryScreen", "Error loading gallery photos", e)
    }

    return list
}
