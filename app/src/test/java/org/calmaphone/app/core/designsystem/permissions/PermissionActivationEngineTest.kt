package org.calmaphone.app.core.designsystem.permissions

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.policy.features.FeatureCatalogParser
import org.calmaphone.app.core.policy.features.FeatureStateManager
import org.calmaphone.app.core.policy.features.model.PermissionDefinition
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.core.telephony.CalmaInCallService
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PermissionActivationEngineTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class SimpleTestLifecycleOwner(initialState: Lifecycle.State = Lifecycle.State.RESUMED) : LifecycleOwner {
        val registry = LifecycleRegistry(this).apply { currentState = initialState }
        override val lifecycle: Lifecycle = registry
    }

    private lateinit var context: Context
    private lateinit var stateManager: FeatureStateManager
    private val testDispatcher = UnconfinedTestDispatcher()
    private var testScope = TestScope(testDispatcher)

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        context.dataStore.edit { it.clear() }
        val catalog = FeatureCatalogParser.loadFromAssets(context)
        stateManager = FeatureStateManager(
            context = context,
            catalog = catalog,
            scope = testScope
        )
        CalmaInCallService.resetOverridesForTesting()
    }

    @After
    fun tearDown() {
        if (::stateManager.isInitialized) {
            stateManager.close()
        }
        testScope.cancel()
        CalmaInCallService.resetOverridesForTesting()
    }

    @Test
    fun testBatchRuntimePermissionsRequestedInOnePlatformPrompt() {
        val permCamera = stateManager.catalog.getPermission("perm_camera")!!
        val permMic = stateManager.catalog.getPermission("perm_record_audio")!!

        shadowOf(context as android.app.Application).denyPermissions(
            "android.permission.CAMERA",
            "android.permission.RECORD_AUDIO"
        )
        stateManager.refreshSystemPermissions()

        var launchedInput: Any? = null
        val testRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?
            ) {
                launchedInput = input
            }
        }
        val registryOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = testRegistry
        }

        var engineState: PermissionActivationState? = null

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                engineState = rememberPermissionActivationEngine(
                    permissions = listOf(permCamera, permMic)
                )
            }
        }
        composeRule.waitForIdle()

        checkNotNull(engineState).requestAllMissing()
        composeRule.waitForIdle()

        assertThat(launchedInput).isInstanceOf(Array<String>::class.java)
        val requestedArray = (launchedInput as Array<*>).filterIsInstance<String>()
        assertThat(requestedArray).containsExactly(
            "android.permission.CAMERA",
            "android.permission.RECORD_AUDIO"
        )
    }

    @Test
    fun testCascadeAcrossRuntimeAndRoleWithoutOnResumePrematureCancellation() {
        val permCamera = stateManager.catalog.getPermission("perm_camera")!!
        val permDialer = stateManager.catalog.getPermission("perm_default_dialer")!!

        shadowOf(context as android.app.Application).denyPermissions("android.permission.CAMERA")
        CalmaInCallService.isDefaultDialerOverride = false
        stateManager.refreshSystemPermissions()

        var allResolvedCalled = false
        var lastRequestCode = -1
        var lastContract: ActivityResultContract<*, *>? = null
        var lastInput: Any? = null

        val testRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?
            ) {
                lastRequestCode = requestCode
                lastContract = contract
                lastInput = input
            }
        }
        val registryOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = testRegistry
        }

        var engineState: PermissionActivationState? = null
        val lifecycleOwner = SimpleTestLifecycleOwner()

        composeRule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides registryOwner,
                LocalLifecycleOwner provides lifecycleOwner
            ) {
                engineState = rememberPermissionActivationEngine(
                    permissions = listOf(permCamera, permDialer),
                    onAllResolved = { allResolvedCalled = true }
                )
            }
        }
        val state = checkNotNull(engineState)

        // 1. Start grant-all cascade
        state.requestAllMissing()
        composeRule.waitForIdle()

        assertThat(checkNotNull(engineState).isCascading).isTrue()
        assertThat(lastInput).isInstanceOf(Array<String>::class.java)
        val runtimeCode = lastRequestCode

        // 2. Simulate platform granting runtime permissions
        shadowOf(context as android.app.Application).grantPermissions("android.permission.CAMERA")
        @Suppress("UNCHECKED_CAST")
        testRegistry.dispatchResult(
            runtimeCode,
            mapOf("android.permission.CAMERA" to true)
        )
        composeRule.waitForIdle()

        // 3. PM-10 Regression simulation:
        // Android immediately delivers ON_RESUME when the permission dialog dismisses.
        // In the buggy flow, ON_RESUME checked the next permission before it was granted and aborted cascade.
        // Here, verify that delivering ON_RESUME does NOT cancel the cascade!
        lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        composeRule.waitForIdle()

        assertThat(checkNotNull(engineState).isCascading).isTrue()

        // 4. Role contract was launched next in cascade
        assertThat(lastInput).isInstanceOf(Intent::class.java)
        val roleCode = lastRequestCode

        // 5. Simulate role being granted
        CalmaInCallService.isDefaultDialerOverride = true
        testRegistry.dispatchResult(
            roleCode,
            androidx.activity.result.ActivityResult(Activity.RESULT_OK, null)
        )
        composeRule.waitForIdle()

        // 6. Cascade successfully finished all items!
        assertThat(checkNotNull(engineState).isCascading).isFalse()
        assertThat(allResolvedCalled).isTrue()
    }

    @Test
    fun testPermanentDenialDirectsToAppSettings() = runTest {
        val permCamera = stateManager.catalog.getPermission("perm_camera")!!
        shadowOf(context as android.app.Application).denyPermissions("android.permission.CAMERA")
        stateManager.markPermissionRequested(permCamera.id)
        stateManager.markPermissionPermanentlyDenied(permCamera.id, true)
        stateManager.refreshSystemPermissions()

        var engineState: PermissionActivationState? = null

        composeRule.setContent {
            engineState = rememberPermissionActivationEngine(
                permissions = listOf(permCamera)
            )
        }
        composeRule.waitForIdle()

        checkNotNull(engineState).requestPermission(permCamera)
        composeRule.waitForIdle()

        val nextStartedIntent = shadowOf(context as android.app.Application).nextStartedActivity
        assertThat(nextStartedIntent).isNotNull()
        assertThat(nextStartedIntent!!.action).isEqualTo(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        assertThat(nextStartedIntent.data.toString()).isEqualTo("package:${context.packageName}")
    }
}
