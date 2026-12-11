package org.calmaphone.app.store

import android.Manifest
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.telephony.model.ActiveCallState
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.CalmaLauncherTheme
import org.calmaphone.app.core.util.SeniorClock
import org.calmaphone.app.features.call.ActiveCallScreen
import org.calmaphone.app.features.calmawa.model.WhatsAppContact
import org.calmaphone.app.features.calmawa.ui.CalmaWaContactDetailScreen
import org.calmaphone.app.features.calmawa.ui.CalmaWaViewModel
import org.calmaphone.app.features.camera.CameraPhoto
import org.calmaphone.app.features.camera.CameraScreen
import org.calmaphone.app.features.dialer.DialerScreen
import org.calmaphone.app.features.gallery.GalleryPhoto
import org.calmaphone.app.features.gallery.GalleryScreen
import org.calmaphone.app.features.home.HomeNotificationItem
import org.calmaphone.app.features.home.components.HomeActionGrid
import org.calmaphone.app.features.home.components.HomeNotificationFeed
import org.calmaphone.app.features.home.components.HomeStatusBar
import org.calmaphone.app.features.identity.UserIdentityScreen
import org.calmaphone.app.features.map.CalmaMapScreen
import org.calmaphone.app.features.settings.main.AdminMainMenu
import org.calmaphone.app.features.wizard.SetupPresetSelectionScreen
import org.calmaphone.app.testing.createViewModelViaFactory
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Calendar
import java.util.Locale

/**
 * Google Play listing capture (T-224): renders the real screens with fictional demo data, in the
 * light theme the app ships with, and writes
 *
 * - `raw/<lang>/<shot>.png`: the bare 1176x2520 screen;
 * - `<lang>/phoneScreenshots/<shot>.png`: the 1080x1920 store screenshot with its caption
 *   (`tools/store/captions.json`);
 * - `<lang>/featureGraphic.png`: the 1024x500 feature graphic;
 * - `demo/<lang>.json` and `demo/photos/`: the same demo people and photos, for staging an
 *   emulator (`tools/store/emulator_capture.py`);
 * - `video/<lang>/`: caption frames and closing card for `tools/store/make_promo_video.py`.
 *
 * When CALMA_STORE_DEVICE_SHOTS names a directory, a `<lang>/<shot>.png` captured on the emulator
 * replaces the rendered screen of that shot; shots without one keep the render.
 *
 * Not part of the regular suite: every test is skipped unless CALMA_STORE_CAPTURE names the
 * output directory. Run it through `tools/store/capture_store_assets.sh`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class StoreListingCapture {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outputRoot: File? = System.getenv("CALMA_STORE_CAPTURE")?.let(::File)

    /** Renders the dark palette when CALMA_STORE_DARK_THEME=1; light palette is the default. */
    private val darkTheme: Boolean = System.getenv("CALMA_STORE_DARK_THEME") == "1"

    /** Repository root; Gradle runs unit tests from the module directory. */
    private val repoRoot: File = System.getenv("CALMA_REPO_ROOT")?.let(::File) ?: File("..")

    /** Emulator screenshots by language, preferred over the renders (see the class doc). */
    private val deviceShots: File? = System.getenv("CALMA_STORE_DEVICE_SHOTS")?.let(::File)

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val locale: Locale
        get() = context.resources.configuration.locales[0]

    @Before
    fun setUp() {
        assumeTrue("CALMA_STORE_CAPTURE is not set", outputRoot != null)
        shadowOf(context as Application).grantPermissions(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.CAMERA
        )
        DemoContactsProvider.people = DemoData.contacts(locale)
        Robolectric.setupContentProvider(DemoContactsProvider::class.java, ContactsContract.AUTHORITY)
    }

    @Test
    fun shot01_home() = capture("01_home") { HomeDemo() }

    @Test
    fun shot02_phone() = capture("02_phone") { DialerScreen(onNavigateBack = {}) }

    @Test
    fun shot03_incomingCall() = capture("03_incoming_call") {
        ActiveCallScreen(
            callState = ActiveCallState.Ringing(
                callerName = DemoData.daughter(locale),
                callerNumber = DemoData.number(locale, 0)
            ),
            onAnswerCall = {},
            onHangupCall = {}
        )
    }

    @Test
    fun shot04_calmaWa() {
        val viewModel: CalmaWaViewModel =
            createViewModelViaFactory(context as Application, CalmaWaViewModel.Factory)
        capture("04_calma_wa") {
            CalmaWaContactDetailScreen(
                contactId = "1",
                viewModel = viewModel,
                onNavigateBack = {},
                isVideoCallsOverride = true,
                isAudioCallsOverride = true,
                contactOverride = WhatsAppContact(
                    contactId = "1",
                    name = DemoData.daughter(locale),
                    phoneNumber = DemoData.number(locale, 0),
                    phoneE164 = "34600112233",
                    isStarred = true
                )
            )
        }
    }

    @Test
    fun shot05_photos() {
        val photos = demoPhotoFiles().mapIndexed { i, file -> GalleryPhoto(i.toLong(), Uri.fromFile(file), 0L) }
        capture("05_photos", settleMs = 4_000) {
            GalleryScreen(onNavigateBack = {}, photosLoader = { photos })
        }
    }

    @Test
    fun shot06_camera() {
        val photos = demoPhotoFiles().mapIndexed { i, file -> CameraPhoto(i.toLong(), Uri.fromFile(file), 0L) }
        // Robolectric has no camera: the preview stays black, so the demo meadow stands in for
        // what the lens would show.
        capture("06_camera", settleMs = 3_000, touchUp = { fillViewfinder(it, DemoPhotos.render(2, 1200)) }) {
            CameraScreen(onNavigateBack = {}, photosLoader = { photos })
        }
    }

    @Test
    fun shot07_identity() = capture("07_identity") {
        UserIdentityScreen(
            onNavigateBack = {},
            userNameOverride = DemoData.userName(locale),
            userAddressOverride = DemoData.homeAddress(locale),
            emergencyContactsOverride = DemoData.emergencyContacts(locale),
            onCallContact = {},
            onViewMap = {}
        )
    }

    @Test
    fun shot07b_map() = capture("07b_map", compose = false) {
        CalmaMapScreen(
            onNavigateBack = {},
            homeAddressOverride = DemoData.homeAddress(locale),
            onOpenMap = {},
            onNavigateHome = { _, _ -> }
        )
    }

    @Test
    fun shot08_family() = capture("08_family") {
        SetupPresetSelectionScreen(onPresetSelected = {}, onNavigateBack = {})
    }

    /** Raw only: the admin menu's health banner reports the test device's missing roles. */
    @Test
    fun shot08b_admin() = capture("08b_admin", compose = false) {
        Box(Modifier.fillMaxSize().background(AppBackground).padding(16.dp)) {
            AdminMainMenu(
                allPermissionsGranted = true,
                isDeviceOwner = false,
                onNavigateToSubmenu = {},
                onNavigateToPermissions = {}
            )
        }
    }

    @Test
    fun featureGraphic() {
        val home = deviceShot("01_home") ?: render { HomeDemo() }
        val icon = BitmapFactory.decodeFile(File(repoRoot, "artwork/calma_icon_512.png").path)
        val tagline = captions().getJSONObject("feature_graphic").getString("tagline")
        StoreFrame.save(StoreFrame.featureGraphic(icon, home, tagline), File(outputRoot, "${locale.language}/featureGraphic.png"))
    }

    /**
     * Promotional video (tools/store/make_promo_video.py): one frame per caption with the screen
     * cut out, the closing card, and where the screen sits.
     */
    @Test
    fun videoFrames() {
        val dir = File(outputRoot, "video/${locale.language}")
        val shots = captions().getJSONObject("shots")
        shots.keys().forEach { name ->
            val caption = shots.getJSONObject(name)
            StoreFrame.save(
                StoreFrame.videoFrame(caption.getString("title"), caption.getString("subtitle"), RECORDING_WIDTH, RECORDING_HEIGHT),
                File(dir, "$name.png"),
                opaque = false
            )
        }
        val icon = BitmapFactory.decodeFile(File(repoRoot, "artwork/calma_icon_512.png").path)
        val tagline = captions().getJSONObject("feature_graphic").getString("tagline")
        StoreFrame.save(StoreFrame.endCard(icon, tagline), File(dir, "end.png"))
        val rect = StoreFrame.screenRect(RECORDING_WIDTH, RECORDING_HEIGHT)
        File(dir, "layout.json").writeText(
            JSONObject().put("x", rect.left).put("y", rect.top).put("width", rect.width()).put("height", rect.height()).toString()
        )
    }

    /** The demo people and photos as files, for staging the emulator the same way. */
    @Test
    fun demoAssets() {
        val contacts = JSONArray()
        DemoData.contacts(locale).forEach {
            contacts.put(JSONObject().put("name", it.name).put("number", it.number).put("starred", it.starred))
        }
        val emergency = JSONArray()
        DemoData.emergencyContacts(locale).forEach { emergency.put(it.toJson()) }
        val demo = JSONObject()
            .put("contacts", contacts)
            .put("user_name", DemoData.userName(locale))
            .put("home_address", DemoData.homeAddress(locale))
            .put("emergency_contacts", emergency)
        File(outputRoot, "demo/${locale.language}.json").apply { parentFile?.mkdirs() }.writeText(demo.toString(2))

        val photos = File(outputRoot, "demo/photos").apply { mkdirs() }
        demoPhotoFiles().forEach { it.copyTo(File(photos, it.name), overwrite = true) }
    }

    /** Home as HomeScreen lays it out, fed with demo state instead of the live view model. */
    @Composable
    private fun HomeDemo() {
        val now = Calendar.getInstance().apply { set(2026, Calendar.NOVEMBER, 2, 10, 30, 0) }.time
        Box(Modifier.fillMaxSize().background(AppBackground)) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                HomeStatusBar(
                    batteryPercentage = 85,
                    isCharging = false,
                    isWifiConnected = true,
                    hasCellularCoverage = true,
                    cellularSignalLevel = 4,
                    timeString = SeniorClock.formatTime(now, is24Hour = true, locale = locale),
                    dateString = SeniorClock.formatDate(now, locale),
                    isSilenceActive = false,
                    silenceRemainingMinutes = null,
                    showSilenceButton = true,
                    onNavigateToAdmin = {},
                    onSilenceClick = {}
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    HomeNotificationFeed(
                        notificationItems = listOf(
                            HomeNotificationItem.UnreadMessages(
                                totalCount = 2,
                                sendersSummary = DemoData.daughter(locale),
                                isWhatsApp = true,
                                singleSender = DemoData.daughter(locale)
                            )
                        ),
                        onMessagesClick = {},
                        onWhatsAppClick = {},
                        onMissedCallClick = {},
                        onSoundAlertClick = {}
                    )
                }
                HomeActionGrid(
                    modifier = Modifier.heightIn(max = 560.dp),
                    columns = 2,
                    isCalmaWaEnabled = true,
                    isSmsEnabled = false,
                    isPhoneEnabled = true,
                    isCameraEnabled = true,
                    isGalleryEnabled = true,
                    isIdentityEnabled = true,
                    isMapEnabled = true,
                    isSosEnabled = false,
                    onWhatsAppClick = {},
                    onMessagesClick = {},
                    onAppsClick = {},
                    onPhoneClick = {},
                    onCameraClick = {},
                    onSosClick = {}
                )
                Spacer(Modifier.height(4.dp))
            }
        }
    }

    /**
     * Renders [content], saves the raw screen and, unless [compose] is false (alternative shots
     * kept only raw), the captioned store screenshot.
     */
    private fun capture(
        name: String,
        settleMs: Long = 1_500,
        compose: Boolean = true,
        touchUp: (Bitmap) -> Unit = {},
        content: @Composable () -> Unit
    ) {
        val shot = deviceShot(name) ?: render(settleMs, content).also(touchUp)
        val lang = locale.language
        StoreFrame.save(shot, File(outputRoot, "raw/$lang/$name.png"))
        if (compose) {
            val caption = captions().getJSONObject("shots").getJSONObject(name)
            StoreFrame.save(
                StoreFrame.screenshot(shot, caption.getString("title"), caption.getString("subtitle")),
                File(outputRoot, "$lang/phoneScreenshots/$name.png")
            )
        }
    }

    private fun render(settleMs: Long = 1_500, content: @Composable () -> Unit): Bitmap {
        composeRule.setContent {
            CalmaLauncherTheme(darkTheme = darkTheme) { content() }
        }
        // Screens load on IO dispatchers (contacts, photos through Coil): give them real time.
        val end = System.currentTimeMillis() + settleMs
        while (System.currentTimeMillis() < end) {
            composeRule.waitForIdle()
            Thread.sleep(50)
        }
        composeRule.waitForIdle()
        // captureToImage() waits for a frame Robolectric never schedules; a software draw of the
        // window renders the same pixels.
        val root = composeRule.activity.window.decorView
        val shot = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(shot))
        return shot
    }

    /** Paints [photo] over the pure-black camera preview, keeping its rounded outline. */
    private fun fillViewfinder(shot: Bitmap, photo: Bitmap) {
        val w = shot.width
        val h = shot.height
        val pixels = IntArray(w * h).also { shot.getPixels(it, 0, w, 0, 0, w, h) }
        fun isBlack(p: Int) = (p shr 16 and 0xFF) < 12 && (p shr 8 and 0xFF) < 12 && (p and 0xFF) < 12

        val left: Int
        val right: Int
        val top: Int
        val bottom: Int
        val cornerRadiusPx: Float

        if (!darkTheme) {
            val rows = (0 until h).filter { y -> (0 until w).count { x -> isBlack(pixels[y * w + x]) } > w / 2 }
            if (rows.isEmpty()) return
            top = rows.first()
            bottom = rows.last()
            left = (0 until w).first { x -> isBlack(pixels[((top + bottom) / 2) * w + x]) }
            right = (0 until w).last { x -> isBlack(pixels[((top + bottom) / 2) * w + x]) }
            cornerRadiusPx = 0f
        } else {
            // In dark theme the outer screen background is pure black too, so locate the viewfinder
            // explicitly below the top mode tabs using CameraScreen's 14dp/12dp/24dp layout metrics.
            val density = context.resources.displayMetrics.density
            val hPad = (14f * density).toInt()
            val vGap = (10f * density).toInt()
            val bPad = (12f * density).toInt()
            // Top mode-tab row occupies the upper 20% of the screen; find its lowest non-black row.
            val topTabLimit = h / 5
            val tabRows = (0 until topTabLimit).filter { y ->
                (hPad until (w - hPad)).count { x -> !isBlack(pixels[y * w + x]) } > w / 4
            }
            if (tabRows.isEmpty()) return
            left = hPad
            right = w - 1 - hPad
            top = tabRows.last() + vGap
            bottom = h - 1 - bPad
            cornerRadiusPx = 24f * density
        }

        val boxW = right - left + 1
        val boxH = bottom - top + 1
        if (boxW <= 0 || boxH <= 0) return

        fun insideRoundedCorner(x: Int, y: Int): Boolean {
            if (cornerRadiusPx <= 0f) return true
            val r = cornerRadiusPx
            val dx = when {
                x < left + r -> (left + r) - x
                x > right - r -> x - (right - r)
                else -> 0f
            }
            val dy = when {
                y < top + r -> (top + r) - y
                y > bottom - r -> y - (bottom - r)
                else -> 0f
            }
            return dx * dx + dy * dy <= r * r
        }

        // Centre-crop the square photo to the preview's shape.
        val scale = maxOf(boxW.toFloat() / photo.width, boxH.toFloat() / photo.height)
        val scaled = Bitmap.createScaledBitmap(photo, (photo.width * scale).toInt() + 1, (photo.height * scale).toInt() + 1, true)
        val offX = (scaled.width - boxW) / 2
        val offY = (scaled.height - boxH) / 2
        for (y in top..bottom) for (x in left..right) {
            if (isBlack(pixels[y * w + x]) && insideRoundedCorner(x, y)) {
                pixels[y * w + x] = scaled.getPixel(x - left + offX, y - top + offY)
            }
        }
        shot.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun deviceShot(name: String): Bitmap? =
        deviceShots?.let { File(it, "${locale.language}/$name.png") }
            ?.takeIf { it.exists() }
            ?.let { BitmapFactory.decodeFile(it.path) }

    private fun captions(): JSONObject =
        JSONObject(File(repoRoot, "tools/store/captions.json").readText()).getJSONObject(locale.language)

    private fun demoPhotoFiles(): List<File> {
        val dir = File(context.cacheDir, "demo_photos").apply { mkdirs() }
        return (0 until DemoPhotos.COUNT).map { i ->
            File(dir, "photo_$i.jpg").also { file ->
                file.outputStream().use { DemoPhotos.render(i).compress(Bitmap.CompressFormat.JPEG, 92, it) }
            }
        }
    }
}

/** A common 1080 px-wide Android phone (Galaxy A/S class), 1176x2520 at xxhdpi. */
private const val PHONE = "w392dp-h840dp-port-xxhdpi"

/** The capture emulator's screen (Pixel 7 class), which the video clips are recorded at. */
private const val RECORDING_WIDTH = 1080
private const val RECORDING_HEIGHT = 2400

@Config(sdk = [34], qualifiers = "es-rES-$PHONE")
class StoreListingCaptureEs : StoreListingCapture()

@Config(sdk = [34], qualifiers = "ca-rES-$PHONE")
class StoreListingCaptureCa : StoreListingCapture()

@Config(sdk = [34], qualifiers = "en-rUS-$PHONE")
class StoreListingCaptureEn : StoreListingCapture()
