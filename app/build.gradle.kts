import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    // Since Kotlin 2.0 the Compose compiler is a Gradle plugin of its own; it replaces
    // composeOptions.kotlinCompilerExtensionVersion, which no longer exists.
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kover)
    alias(libs.plugins.detekt)
}

val localProps = Properties()
val localPropsFile = rootProject.file("local.properties")
if (localPropsFile.exists()) {
    localPropsFile.inputStream().use { stream -> localProps.load(stream) }
}

/**
 * A build secret: local.properties first, then an environment variable of the same name. The
 * second form is what CI and any machine that keeps secrets in a password manager use, so no
 * machine ever needs the value written into a tracked file (see docs/SIGNING.md).
 */
fun buildSecret(name: String): String? =
    localProps.getProperty(name)?.trim()?.takeIf { it.isNotEmpty() }
        ?: System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() }

// Optional ECDSA P-256 public key (base64 DER) used to verify signed OTA manifests (deviceOwner).
// Absent, OTA manifest verification refuses untrusted manifests cleanly.
val licensePublicKey = buildSecret("LICENSE_PUBLIC_KEY") ?: ""

android {
    namespace = "org.calmaphone.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.calmaphone.app"
        // Android 6.0: the lowest level that keeps 100% of the features (InCallService/own dialer
        // requires API 23; Device Owner via ADB from 6.0; QR provisioning only on 7.0+)
        minSdk = 23
        // Google Play requires API 36 for new apps and updates from 31 Aug 2026. Targeting 36
        // turns on predictive back (see KioskBackContainment) and edge-to-edge, which this app
        // already drew itself; minSdk is unaffected by it.
        targetSdk = 36
        versionCode = 23
        versionName = "1.7.5"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        buildConfigField("String", "LICENSE_PUBLIC_KEY", "\"$licensePublicKey\"")
        // v1 product switches, off in both flavors (settings redesign, 2026-10-18). Read only
        // through core/policy/Distribution.kt; flipping one re-enables its feature.
        buildConfigField("boolean", "PREMIUM_ENABLED", "false")
        buildConfigField("boolean", "TTS_ENABLED", "false")
    }

    // Two distributions of the same applicationId and the same signing key (docs/google-play-release.md):
    //  - play: what Google Play ships. No self-update code, no SMS permissions, no INTERNET
    //    permission, activation codes offered only where Google Play Billing cannot run, and no
    //    device-admin "uninstall protection" (Play removes apps that resist uninstalling).
    //  - deviceOwner: provisioned kiosks (ADB or QR). Keeps the OTA installer, the SMS app and
    //    the activation-code entry, since such a phone usually has no Google account.
    // Both build types exist for both, so a Play build can be debugged and a kiosk build released.
    flavorDimensions += "distribution"
    productFlavors {
        create("play") {
            dimension = "distribution"
            isDefault = true
            manifestPlaceholders["distributionFlavor"] = "play"
            buildConfigField("String", "DISTRIBUTION", "\"play\"")
            buildConfigField("boolean", "SELF_UPDATE_SUPPORTED", "false")
            buildConfigField("boolean", "SMS_FEATURE_SUPPORTED", "false")
            buildConfigField("boolean", "SYSTEM_CALL_LOG_SUPPORTED", "false")
            buildConfigField("boolean", "ACTIVATION_CODE_ALWAYS_OFFERED", "false")
            buildConfigField("boolean", "UNINSTALL_PROTECTION_OFFERED", "false")
        }
        create("deviceOwner") {
            dimension = "distribution"
            manifestPlaceholders["distributionFlavor"] = "deviceOwner"
            buildConfigField("String", "DISTRIBUTION", "\"deviceOwner\"")
            buildConfigField("boolean", "SELF_UPDATE_SUPPORTED", "true")
            buildConfigField("boolean", "SMS_FEATURE_SUPPORTED", "true")
            buildConfigField("boolean", "SYSTEM_CALL_LOG_SUPPORTED", "true")
            buildConfigField("boolean", "ACTIVATION_CODE_ALWAYS_OFFERED", "true")
            buildConfigField("boolean", "UNINSTALL_PROTECTION_OFFERED", "true")
        }
    }

    // Release signing with the project's own keystore (never versioned). The four values come from
    // local.properties or from environment variables of the same name (RELEASE_STORE_FILE,
    // RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS, RELEASE_KEY_PASSWORD); the store path may be
    // absolute (a secrets checkout, a CI temp file) or relative to the project root.
    // The keystore determines the QR SIGNATURE_CHECKSUM, whether a kiosk OTA installs, and -- once
    // enrolled in Play App Signing -- whether Google accepts an upload. See docs/SIGNING.md.
    val releaseStorePath: String? = buildSecret("RELEASE_STORE_FILE")
    val releaseStoreFile: File? = releaseStorePath?.let { path ->
        val absolute = File(path)
        if (absolute.isAbsolute) absolute.takeIf { it.exists() } else rootProject.file(path).takeIf { it.exists() }
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = buildSecret("RELEASE_STORE_PASSWORD")
                keyAlias = buildSecret("RELEASE_KEY_ALIAS")
                keyPassword = buildSecret("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // Open-source release: no code obfuscation and no string encryption so builds remain
            // transparent, auditable, and produce readable stack traces.
            isMinifyEnabled = false
            isShrinkResources = false
            // C-02: refuse to sign a release with the DEBUG key instead of doing it silently.
            //
            // The keystore determines the QR SIGNATURE_CHECKSUM and whether an OTA will install at
            // all. A release signed with the debug key cannot update a device that was provisioned
            // with the real one -- Android rejects the mismatched signature -- so a kiosk in a
            // family's hands stops being updatable, permanently, with no signal at build time.
            //
            // This branch is the DEFAULT for anyone cloning the repo: release.keystore and
            // local.properties are both gitignored. The escape hatch keeps such a clone building.
            signingConfig = if (releaseStoreFile != null) {
                signingConfigs.getByName("release")
            } else if (project.hasProperty("allowDebugSignedRelease")) {
                logger.warn(
                    "WARNING: signing the release with the DEBUG key because " +
                        "-PallowDebugSignedRelease was passed. This APK cannot update a " +
                        "provisioned device. Never distribute it."
                )
                signingConfigs.getByName("debug")
            } else {
                throw GradleException(
                    "release.keystore is not configured, so this release would be signed with the " +
                        "debug key and could never update a provisioned device. Configure " +
                        "RELEASE_STORE_FILE and friends in local.properties (see " +
                        "docs/SIGNING.md), or pass -PallowDebugSignedRelease if you only " +
                        "need the project to compile."
                )
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all {
                it.maxHeapSize = "2560m"
            }
        }
    }
    lint {
        abortOnError = true
        warningsAsErrors = false
        baseline = file("lint-baseline.xml")
        lintConfig = file("lint.xml")
        error += setOf(
            "UnusedResources",
            "MissingTranslation",
            "HardcodedText",
            "ExportedReceiver"
        )
    }
}

// Java toolchain: Gradle uses a JDK 17 (auto-provisioned by foojay) to compile and for the
// JdkImageTransform, regardless of the JDK running the daemon. That is what makes the build work
// on any machine -- including the JBR 25 bundled with Android Studio -- without fixed paths.
// The toolchain also fixes the Kotlin jvmTarget (17); `kotlinOptions` is gone since KGP 2.x.
kotlin {
    jvmToolchain(17)
}

composeCompiler {
    stabilityConfigurationFile.set(rootProject.file("stability_config.conf"))
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    // Compose
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // DataStore (Settings, PIN Hash, Kiosk state)
    implementation(libs.androidx.datastore.preferences)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)

    // CameraX. 1.5+ ships 16 KB page-aligned native libraries, which Google Play requires of
    // every app targeting Android 15+ (1.3.x's libimage_processing_util_jni.so was 4 KB aligned).
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    // Coil for Image & Contact Photo loading
    implementation(libs.coil.compose)

    // OkHttp: only the kiosk distribution downloads anything (OTA updates from Google Drive /
    // HTTP). The Play distribution has no network code and no INTERNET permission.
    "deviceOwnerImplementation"(libs.okhttp)
    "deviceOwnerImplementation"(libs.androidx.work.runtime.ktx)
    "testDeviceOwnerImplementation"(libs.androidx.work.testing)

    // Testing
    testImplementation(composeBom)
    // Compose gesture tests run on Robolectric, in the JVM suite: the design system's touch
    // handling (seniorClickable, longPressGate) is where the senior-facing behaviour lives, and
    // it cannot be covered by pure unit tests. Instrumented tests would need a device.
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.compose.ui.test.manifest)
    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.truth)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core.ktx)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

kover {
    reports {
        filters {
            excludes {
                classes(
                    "*BuildConfig",
                    "*Manifest*",
                    "*ComposableSingletons*",
                    "org.calmaphone.app.R",
                    "org.calmaphone.app.R$*"
                )
            }
        }
        total {
            xml {
                onCheck = true
            }
            html {
                onCheck = true
            }
        }
    }
}

detekt {
    buildUponDefaultConfig = false
    allRules = false
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    baseline = rootProject.file("config/detekt/baseline.xml")
}

