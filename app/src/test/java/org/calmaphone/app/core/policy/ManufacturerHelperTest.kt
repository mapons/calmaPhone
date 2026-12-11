package org.calmaphone.app.core.policy

import android.content.Context
import org.calmaphone.app.R
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ManufacturerHelperTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    private fun appName() = context.applicationInfo.loadLabel(context.packageManager).toString()

    /** A-15: the Xiaomi background-start guidance names its own switch, not Autostart. */
    @Test
    fun getOemGuidance_xiaomiBackgroundStart_hasItsOwnSteps() {
        ShadowBuild.setManufacturer("Xiaomi")
        val guidance = ManufacturerHelper.getOemGuidance(context, "perm_xiaomi_background_start")
        assertThat(guidance.steps).contains(context.getString(R.string.oem_xiaomi_bg_start_step2))
        assertThat(guidance.steps).doesNotContain(context.getString(R.string.oem_xiaomi_autostart_step2))
    }

    @Test
    fun getOemGuidance_returnsXiaomiSpecificInstructions_whenManufacturerIsXiaomi() {
        ShadowBuild.setManufacturer("Xiaomi")

        val guidance = ManufacturerHelper.getOemGuidance(context)

        assertThat(guidance.brandTitle).contains("Xiaomi")
        assertThat(guidance.steps).isNotEmpty()
        assertThat(guidance.steps).contains(context.getString(R.string.oem_xiaomi_autostart_step2))
        assertThat(guidance.note).isNotNull()
    }

    @Test
    fun getOemGuidance_returnsSamsungSpecificInstructions_whenManufacturerIsSamsung() {
        ShadowBuild.setManufacturer("samsung")

        val guidance = ManufacturerHelper.getOemGuidance(context)

        assertThat(guidance.brandTitle).contains("Samsung")
        assertThat(guidance.steps.any { it == context.getString(R.string.oem_samsung_step2, appName()) }).isTrue()
    }

    @Test
    fun getOemGuidance_returnsHuaweiSpecificInstructions_whenManufacturerIsHuawei() {
        ShadowBuild.setManufacturer("HUAWEI")

        val guidance = ManufacturerHelper.getOemGuidance(context)

        assertThat(guidance.brandTitle).contains("Huawei")
        assertThat(guidance.steps).contains(context.getString(R.string.oem_huawei_step1, appName()))
    }

    @Test
    fun needsAutostart_returnsTrueForKnownOemVendors() {
        ShadowBuild.setManufacturer("Xiaomi")
        assertThat(ManufacturerHelper.needsAutostart()).isTrue()

        ShadowBuild.setManufacturer("samsung")
        assertThat(ManufacturerHelper.needsAutostart()).isTrue()

        ShadowBuild.setManufacturer("oppo")
        assertThat(ManufacturerHelper.needsAutostart()).isTrue()
    }
}
