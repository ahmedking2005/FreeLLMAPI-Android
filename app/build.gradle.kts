import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties()
if (keystorePropsFile.exists()) {
    keystoreProps.load(FileInputStream(keystorePropsFile))
}

android {
    namespace = "com.ahmed.freellmapi"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ahmed.freellmapi"
        minSdk = 26
        targetSdk = 35
        // versionName stays "0.16.55" (the bundled upstream release,
        // commit 6a5705a). versionCode is a plain monotonic counter:
        // 1 = v1.0.0, 2 = v1.0.1 (CA bundle TLS fix).
        versionCode = 2
        versionName = "0.16.55"

        // arm64-v8a ONLY (checklist §ب/§و): the bundled Termux Node 24 runtime
        // is aarch64-only; a single-ABI APK is also the XOS-proven shape.
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        create("release") {
            if (keystorePropsFile.exists()) {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Assign the signing config ONLY when keystore.properties exists.
            // An assigned-but-empty SigningConfig fails :app:packageRelease
            // ("missing required property storeFile") — an unsigned CI build
            // needs signingConfig == null, not an empty one (CI run #3,
            // 2026-11-30).
            if (keystorePropsFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    packaging {
        jniLibs {
            // The Node runtime lives in jniLibs under .so names so Android
            // extracts it into nativeLibraryDir — the only app-writable-code
            // location Android 10+ (W^X) still allows execve() from.
            useLegacyPackaging = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // Deliberately minimal (checklist §أ): framework Android APIs + Kotlin
    // stdlib. The ONLY AndroidX dependency is androidx.core (notification
    // compat helpers not required — used for ContextCompat.startForegroundService).
    // Version 1.16.0 verified present in the local Gradle cache before adoption
    // (same version as Mersal). No ads, no analytics.
    implementation("androidx.core:core:1.16.0")
    testImplementation("junit:junit:4.13.2")
}
