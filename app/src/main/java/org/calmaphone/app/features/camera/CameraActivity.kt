package org.calmaphone.app.features.camera

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.camera.view.LifecycleCameraController
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.designsystem.SeniorBackBar
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.theme.CalmaLauncherTheme

/**
 * Dedicated Camera Activity providing isolated hardware lifecycle management
 * and full UI consistency with Calma Launcher's immersive experience.
 *
 * Implements the standard 84dp bottom bar with the red 3D "BACK TO HOME" button,
 * ensuring seniors have the exact same navigation behavior across all apps.
 */
class CameraActivity : ComponentActivity() {

    private var activeCameraController: LifecycleCameraController? = null

    fun registerCameraController(controller: LifecycleCameraController) {
        activeCameraController = controller
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as? AppContainerProvider)?.container
        container?.systemUiController?.applyImmersiveMode(this)

        setContent {
            if (container != null) {
                val bannerHostState = remember {
                    org.calmaphone.app.core.designsystem.SeniorBannerHostState(
                        // T-302: with TTS off the manager is not even requested from the container.
                        ttsManager = if (org.calmaphone.app.core.policy.Distribution.TTS_ENABLED) container.ttsManager else null,
                        isTtsEnabled = {
                            org.calmaphone.app.core.policy.Distribution.TTS_ENABLED &&
                                container.settingsStore.now(org.calmaphone.app.core.settings.SettingsCatalog.TTS_AUTO_READ)
                        }
                    )
                }

                CompositionLocalProvider(
                    LocalAppContainer provides container,
                    org.calmaphone.app.core.designsystem.LocalSeniorBannerHost provides bannerHostState
                ) {
                    // The caregiver's theme, as on Home; without it this activity always used the default.
                    val isDarkTheme by container.pinSecurityManager.isDarkTheme.collectAsState(
                        initial = remember { container.settingsStore.now(SettingsCatalog.DARK_THEME) }
                    )
                    CalmaLauncherTheme(darkTheme = isDarkTheme) {
                        val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
                        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                        val safeTopPadding = maxOf(cutoutTop, statusBarTop, 28.dp)
                        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                        val safeBottomPadding = maxOf(navBarBottom, 20.dp)

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(AppBackground)
                                .padding(top = safeTopPadding, bottom = safeBottomPadding)
                        ) {
                            // Camera viewfinder & gallery content area
                            Box(modifier = Modifier.weight(1f)) {
                                CameraScreen(
                                    onNavigateToGallery = {
                                        val intent = Intent(this@CameraActivity, org.calmaphone.app.MainActivity::class.java).apply {
                                            putExtra("OPEN_DESTINATION", "gallery")
                                            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                        }
                                        startActivity(intent)
                                        finish()
                                    },
                                    onControllerReady = { registerCameraController(it) }
                                )

                                org.calmaphone.app.core.designsystem.SeniorBannerHost(
                                    state = bannerHostState,
                                    modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter)
                                )
                            }

                            // D-07: the shared bar. This was a line-for-line copy of MainActivity's.
                            // It dispatches Back so an open photo closes first; only with nothing to
                            // close does it leave the camera.
                            SeniorBackBar(
                                onBack = {
                                    if (onBackPressedDispatcher.hasEnabledCallbacks()) {
                                        onBackPressedDispatcher.onBackPressed()
                                    } else {
                                        finish()
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        (application as? AppContainerProvider)?.container?.systemUiController?.applyImmersiveMode(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        activeCameraController?.unbind()
        activeCameraController = null
    }
}
