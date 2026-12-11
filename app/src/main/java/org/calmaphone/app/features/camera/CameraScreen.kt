package org.calmaphone.app.features.camera

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaActionSound
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import org.calmaphone.app.core.designsystem.SeniorBannerDuration
import org.calmaphone.app.core.designsystem.SeniorBannerStyle
import org.calmaphone.app.core.designsystem.showSeniorBanner
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import android.app.Activity
import androidx.core.app.ActivityCompat
import org.calmaphone.app.core.di.LocalAppContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import org.calmaphone.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.calmaphone.app.core.designsystem.contentColorFor3DStyle
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.SeniorPhotoViewer
import org.calmaphone.app.core.designsystem.seniorClickable
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class CameraTab {
    CAPTURE,
    GALLERY
}

data class CameraPhoto(
    val id: Long,
    val uri: Uri,
    val dateAdded: Long
)

@Composable
fun CameraScreen(
    onNavigateBack: () -> Unit = {},
    onNavigateToGallery: (() -> Unit)? = null,
    onControllerReady: (LifecycleCameraController) -> Unit = {},
    photosLoader: (suspend (Context) -> List<CameraPhoto>)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val featureStateManager = LocalAppContainer.current.featureStateManager
    val isGalleryAppEnabled = featureStateManager.featureStatesFlow.value["feature_custom_gallery"]?.isEnabled ?: true

    val shutterSound = rememberShutterSound()

    var activeTab by remember { mutableStateOf(CameraTab.CAPTURE) }
    // S-12: the gallery tab is a sub-state of the camera. Without a handler, VOLVER (which
    // dispatches Back) found nothing enabled and CameraActivity closed the whole camera.
    androidx.activity.compose.BackHandler(enabled = activeTab == CameraTab.GALLERY) {
        activeTab = CameraTab.CAPTURE
    }
    var isFrontCameraActive by remember { mutableStateOf(false) }
    var hasBothCameras by remember { mutableStateOf(false) }
    var photos by remember { mutableStateOf<List<CameraPhoto>>(emptyList()) }
    var selectedPhoto by remember { mutableStateOf<CameraPhoto?>(null) }
    var capturedPreviewUri by remember { mutableStateOf<Uri?>(null) }

    val scaleAnim = remember { Animatable(1f) }
    val alphaAnim = remember { Animatable(1f) }
    val transXAnim = remember { Animatable(0f) }
    val transYAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    // X-06: CameraX was bound unconditionally. Without the CAMERA permission it fails opening
    // the hardware, enters an error state and leaves a permanently black viewfinder with no
    // explanation and no way to recover -- the senior concludes the camera is broken. That state
    // is reachable on any device where the grant was refused, revoked, or given as "only this
    // time" and then expired.
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }
    var isPermanentDenialDetected by remember { mutableStateOf(false) }

    val isCameraPermanentlyDenied: Boolean = run {
        if (hasCameraPermission) return@run false
        if (isPermanentDenialDetected) return@run true
        val manager = featureStateManager
        val activity = context as? Activity
        val markedDenied = manager.isPermissionPermanentlyDenied("perm_camera")
        val requested = manager.isPermissionRequested("perm_camera")
        markedDenied || (requested && activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, android.Manifest.permission.CAMERA))
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            val activity = context as? Activity
            val rationale = activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, android.Manifest.permission.CAMERA)
            if (!rationale) {
                isPermanentDenialDetected = true
            }
            scope.launch {
                featureStateManager.markPermissionRequested("perm_camera")
                if (!rationale) {
                    featureStateManager.markPermissionPermanentlyDenied("perm_camera", true)
                }
            }
        }
    }

    // Re-check on return: the caregiver may have granted it in Android Settings.
    val permissionLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(permissionLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    context, android.Manifest.permission.CAMERA
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (hasCameraPermission) {
                    isPermanentDenialDetected = false
                }
            }
        }
        permissionLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { permissionLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // One controller for the life of the screen. It used to be re-created when the permission
    // changed (remember keyed on it) and bound inside the remember block, while the unbind effect
    // captured the FIRST instance: after a grant inside this screen the second controller stayed
    // bound to the Activity's lifecycle, i.e. the camera stayed open whenever the launcher was in
    // the foreground. Binding and unbinding now happen in the same effect, on the same instance.
    val cameraController = remember {
        LifecycleCameraController(context).apply {
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
        }
    }

    LaunchedEffect(cameraController) {
        onControllerReady(cameraController)
    }

    DisposableEffect(cameraController, hasCameraPermission, lifecycleOwner) {
        if (hasCameraPermission) {
            try {
                cameraController.bindToLifecycle(lifecycleOwner)
            } catch (e: Exception) {
                Log.e("CameraScreen", "Could not bind the camera", e)
            }
        }
        onDispose {
            cameraController.unbind()
        }
    }

    LaunchedEffect(hasCameraPermission) {
        if (!hasCameraPermission) return@LaunchedEffect
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            try {
                val cameraProvider = cameraProviderFuture.get()
                val hasBack = cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                val hasFront = cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                hasBothCameras = hasBack && hasFront
            } catch (e: Exception) {
                Log.e("CameraScreen", "Error verifying cameras", e)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    LaunchedEffect(capturedPreviewUri) {
        if (capturedPreviewUri != null) {
            scaleAnim.snapTo(1f)
            alphaAnim.snapTo(1f)
            transXAnim.snapTo(0f)
            transYAnim.snapTo(0f)

            delay(2500)

            scope.launch {
                scaleAnim.animateTo(0.18f, tween(800))
            }
            scope.launch {
                alphaAnim.animateTo(0f, tween(800))
            }
            scope.launch {
                transXAnim.animateTo(250f, tween(800))
            }
            scope.launch {
                transYAnim.animateTo(-700f, tween(800))
            }

            delay(850)
            capturedPreviewUri = null
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab == CameraTab.GALLERY) {
            photos = withContext(Dispatchers.IO) {
                photosLoader?.invoke(context) ?: loadCameraPhotos(context)
            }
        }
    }

    if (selectedPhoto != null) {
        // F-08: the shared viewer. This screen had its own near-copy -- no double-tap zoom, and a
        // grey close button top-right where the gallery puts a red back button top-left, so the
        // same picture offered a different way out depending on which app you reached it from.
        SeniorPhotoViewer(
            uri = selectedPhoto!!.uri,
            onClose = { selectedPhoto = null }
        )
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(AppBackground)
                .padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Elevated3DButton(
                    onClick = { activeTab = CameraTab.CAPTURE },
                    style = if (activeTab == CameraTab.CAPTURE) Button3DStyle.Primary else Button3DStyle.Surface,
                    height = 58.dp,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = null,
                        // C-01: the unselected tab uses Surface, which is white in the light theme.
                        tint = if (activeTab == CameraTab.CAPTURE) Color.White else contentColorFor3DStyle(Button3DStyle.Surface),
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.camera_mode_photo).uppercase(),
                        color = if (activeTab == CameraTab.CAPTURE) Color.White else contentColorFor3DStyle(Button3DStyle.Surface),
                        fontSize = TextSize.label,
                        fontWeight = FontWeight.Black
                    )
                }

                Elevated3DButton(
                    onClick = {
                        if (isGalleryAppEnabled && onNavigateToGallery != null) {
                            onNavigateToGallery()
                        } else {
                            activeTab = CameraTab.GALLERY
                        }
                    },
                    style = if (activeTab == CameraTab.GALLERY) Button3DStyle.Primary else Button3DStyle.Surface,
                    height = 58.dp,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = null,
                        // C-01: same as the photo tab -- Surface is white in the light theme.
                        tint = if (activeTab == CameraTab.GALLERY) Color.White else contentColorFor3DStyle(Button3DStyle.Surface),
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.open_gallery).uppercase(),
                        color = if (activeTab == CameraTab.GALLERY) Color.White else contentColorFor3DStyle(Button3DStyle.Surface),
                        fontSize = TextSize.label,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            if (activeTab == CameraTab.CAPTURE) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.Black)
                ) {
                    if (!hasCameraPermission) {
                        if (isCameraPermanentlyDenied) {
                            // T-146 / PM-07: after permanent denial, avoid a dead button.
                            // Standard senior full-screen state: big icon + ask family + single VOLVER
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CameraAlt,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(64.dp)
                                )
                                Spacer(modifier = Modifier.height(20.dp))
                                Text(
                                    text = stringResource(R.string.permission_missing_ask_family),
                                    color = Color.White,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(32.dp))
                                Elevated3DButton(
                                    onClick = {
                                        onNavigateBack()
                                        (context as? Activity)?.finish()
                                    },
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
                            return@Box
                        }

                        // X-06: say what is wrong and offer the one action that fixes it, instead
                        // of a black rectangle the senior reads as broken hardware.
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = stringResource(R.string.camera_permission_needed),
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Elevated3DButton(
                                onClick = {
                                    cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
                                },
                                style = Button3DStyle.Primary,
                                height = 70.dp,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CameraAlt,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.camera_permission_allow).uppercase(),
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                        return@Box
                    }

                    AndroidView(
                        factory = { ctx ->
                            PreviewView(ctx).apply {
                                controller = cameraController
                                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    if (hasBothCameras) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(14.dp)
                        ) {
                            Elevated3DButton(
                                onClick = {
                                    val nextIsFront = !isFrontCameraActive
                                    val targetSelector = if (nextIsFront) {
                                        CameraSelector.DEFAULT_FRONT_CAMERA
                                    } else {
                                        CameraSelector.DEFAULT_BACK_CAMERA
                                    }
                                    try {
                                        cameraController.cameraSelector = targetSelector
                                        isFrontCameraActive = nextIsFront
                                    } catch (e: Exception) {
                                        Log.e("CameraScreen", "Error toggling camera", e)
                                    }
                                },
                                style = Button3DStyle.Surface,
                                height = 52.dp,
                                shape = RoundedCornerShape(14.dp)
                                // T-213 R-01: no fixed width. 180.dp wrapped the label to two
                                // lines and the second one clipped against the pill's edge.
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Cameraswitch,
                                    contentDescription = null,
                                    tint = PrimaryBlueLight,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.switch_camera).uppercase(),
                                    color = contentColorFor3DStyle(Button3DStyle.Surface),
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Elevated3DButton(
                            onClick = {
                                takePhoto(context, cameraController, shutterSound) { uri ->
                                    capturedPreviewUri = uri
                                }
                            },
                            style = Button3DStyle.Primary,
                            height = 76.dp,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.CameraAlt, null, tint = Color.White, modifier = Modifier.size(32.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                stringResource(R.string.take_photo).uppercase(),
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }

                    if (capturedPreviewUri != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = scaleAnim.value,
                                    scaleY = scaleAnim.value,
                                    alpha = alphaAnim.value,
                                    translationX = transXAnim.value,
                                    translationY = transYAnim.value
                                )
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(24.dp))
                                    .border(4.dp, SuccessGreen, RoundedCornerShape(24.dp))
                                    .background(Color.Black)
                            ) {
                                AsyncImage(
                                    model = capturedPreviewUri,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )

                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .fillMaxWidth()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color(0xEE000000), Color.Transparent)
                                            )
                                        )
                                        .padding(16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(SuccessGreen)
                                            .padding(horizontal = 16.dp, vertical = 10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Image,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(R.string.photo_captured).uppercase(),
                                            color = Color.White,
                                            fontSize = TextSize.label,
                                            fontWeight = FontWeight.Black
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                ) {
                    if (photos.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.gallery_empty),
                                color = TextSecondary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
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
}

/**
 * F-08: the shutter sound is owned by the screen, not made and abandoned per photo.
 *
 * `MediaActionSound` holds a native SoundPool. One was constructed on every shutter press and
 * never released, so a session of taking photos leaked one per picture -- and because the sample
 * is loaded asynchronously on construction, the first press of each fresh instance frequently
 * played nothing at all. The senior pressed the button and the phone stayed silent, which on this
 * screen is the only confirmation that anything happened.
 */
@Composable
private fun rememberShutterSound(): MediaActionSound? {
    val sound = remember {
        try {
            MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) }
        } catch (e: Exception) {
            Log.w("CameraScreen", "Could not prepare the shutter sound", e)
            null
        }
    }
    DisposableEffect(sound) {
        onDispose { sound?.release() }
    }
    return sound
}

private fun takePhoto(
    context: Context,
    cameraController: LifecycleCameraController,
    shutterSound: MediaActionSound?,
    onSaved: (Uri) -> Unit
) {
    try {
        shutterSound?.play(MediaActionSound.SHUTTER_CLICK)
    } catch (e: Exception) {
        Log.w("CameraScreen", "Could not play shutter click", e)
    }

    val name = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
    val contentValues = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "PHOTO_$name.jpg")
        put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // F-08: the app was renamed; the folder was not. Photos already in Pictures/EasyPhone
            // stay visible either way -- the gallery lists every image on the device rather than
            // one folder -- so this only affects where new ones land.
            put(MediaStore.Images.Media.RELATIVE_PATH, PHOTO_FOLDER)
        }
    }

    val outputOptions = ImageCapture.OutputFileOptions.Builder(
        context.contentResolver,
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        contentValues
    ).build()

    cameraController.takePicture(
        outputOptions,
        ContextCompat.getMainExecutor(context),
        object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                val savedUri = output.savedUri ?: Uri.EMPTY
                context.showSeniorBanner(
                    messageRes = R.string.photo_captured,
                    style = SeniorBannerStyle.Success
                )
                onSaved(savedUri)
            }

            override fun onError(exc: ImageCaptureException) {
                Log.e("CameraScreen", "Error capturing photo", exc)
                // The shutter already sounded; without this the senior sees no photo and no reason.
                context.showSeniorBanner(
                    messageRes = R.string.photo_capture_failed,
                    style = SeniorBannerStyle.Error,
                    durationMillis = SeniorBannerDuration.LONG
                )
            }
        }
    )
}

private fun loadCameraPhotos(context: Context, limit: Int = 100): List<CameraPhoto> {
    val list = mutableListOf<CameraPhoto>()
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
            "${MediaStore.Images.Media._ID} DESC"
        )
        cursor?.use {
            val idIndex = it.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val dateIndex = it.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)

            var count = 0
            while (it.moveToNext() && count < limit) {
                val id = it.getLong(idIndex)
                val dateAdded = if (dateIndex != -1) it.getLong(dateIndex) else 0L
                val photoUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)

                list.add(CameraPhoto(id = id, uri = photoUri, dateAdded = dateAdded))
                count++
            }
        }
    } catch (e: Exception) {
        Log.e("CameraScreen", "Error loading camera photos", e)
    }

    return list
}

/** Where photos taken with this app are stored. */
private const val PHOTO_FOLDER = "Pictures/Calma"
