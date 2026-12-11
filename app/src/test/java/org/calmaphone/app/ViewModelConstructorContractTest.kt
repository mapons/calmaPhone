package org.calmaphone.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.features.home.HomeViewModel
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * `by viewModels()` and `viewModel()` resolve an AndroidViewModel through AndroidViewModelFactory,
 * which looks up a constructor taking a single Application by reflection. Adding a test seam with
 * a default value to such a constructor erases that overload from the bytecode -- Kotlin emits
 * only the full-arity constructor plus a synthetic one -- and the screen dies at runtime with
 * NoSuchMethodException. Every unit test builds its ViewModel directly with named arguments, so
 * nothing else in the suite can see it coming.
 *
 * This shipped once: the (since removed) voice assistant ViewModel gained three overrides and
 * MainActivity started crashing in onPause, where the lazy ViewModel was first touched. The guard
 * is @JvmOverloads.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ViewModelConstructorContractTest {

    private val application: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun everyAndroidViewModel_keepsTheApplicationOnlyConstructor() {
        val viewModels = discoverAndroidViewModels()

        // A scan that finds nothing would pass every assertion below without testing anything.
        assertThat(viewModels.map { it.simpleName }).containsAtLeast(
            "HomeViewModel",
            "AdminSecurityViewModel",
            "AdminSoundViewModel",
            "AdminPhoneViewModel"
        )

        val offenders = viewModels.filter { type ->
            runCatching { type.getConstructor(Application::class.java) }.isFailure
        }

        assertThat(offenders.map { it.name }).isEmpty()
    }

    @Test
    fun androidViewModelFactory_canInstantiateTheHomeViewModel() {
        // The exact path a screen takes through `viewModel()` with no factory: this is what threw
        // on the device for the assistant.
        val provider = ViewModelProvider(
            ViewModelStore(),
            ViewModelProvider.AndroidViewModelFactory.getInstance(application)
        )

        val viewModel = provider[HomeViewModel::class.java]

        assertThat(viewModel.uiState.value).isNotNull()
    }

    /** Every compiled AndroidViewModel subclass in this module, read off the build output. */
    private fun discoverAndroidViewModels(): List<Class<*>> {
        // With product flavors the classes directory is named after the variant (playDebug,
        // deviceOwnerDebug), so it is derived from the BuildConfig of the variant under test.
        val variant = BuildConfig.FLAVOR + BuildConfig.BUILD_TYPE.replaceFirstChar { it.uppercase() }
        val root = File("build/tmp/kotlin-classes/$variant")
        check(root.isDirectory) { "Compiled classes not found at ${root.absolutePath}" }

        return root.walkTopDown()
            .filter { it.isFile && it.name.endsWith("ViewModel.class") }
            .map { file ->
                file.relativeTo(root).path
                    .removeSuffix(".class")
                    .replace(File.separatorChar, '.')
            }
            .mapNotNull { name -> runCatching { Class.forName(name) }.getOrNull() }
            .filter { AndroidViewModel::class.java.isAssignableFrom(it) }
            .toList()
    }
}
