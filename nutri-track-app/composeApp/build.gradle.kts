plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    compilerOptions {
        optIn.add("kotlin.time.ExperimentalTime")
    }

    android {
        namespace = "com.nutritrack.app.compose"
        compileSdk { version = release(37) { minorApiLevel = 2 } }
        minSdk = 26
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
        // Compose Multiplatform resources (strings, fonts, drawables) are packaged as Android assets.
        androidResources { enable = true }
        // commonTest runs on the host JVM: ./gradlew :composeApp:testAndroidHostTest. With the Android resources, so
        // Robolectric can start an AppCompat activity (ui/onboarding/AppLanguageTest).
        withHostTest { isIncludeAndroidResources = true }
    }
    // Declared so commonMain is compiled as real common code; they build on macOS only.
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            api(project(":shared"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.compose.ui.backhandler)
            implementation(libs.compose.material3)
            implementation(libs.compose.material3.navigation.suite)
            implementation(libs.compose.resources)
            implementation(libs.compose.ui.tooling.preview)
            implementation(libs.navigation.compose)
            implementation(libs.serialization.json)
        }
        androidMain.dependencies {
            // The system file picker for backup files (ActivityResultContracts.OpenDocument / CreateDocument).
            implementation(libs.activity.compose)
            // Downloads of the offline food databases that go on when the app is left (packs/PackDownloadWorker).
            implementation(libs.work.runtime)
            // The language chosen on Welcome on Android 8-12 (ui/onboarding/AppLanguage.android.kt).
            implementation(libs.appcompat)
            // The barcode scanner (ui/scanner/ScannerPlatform.android.kt): camera preview and frames, decoded on the phone.
            implementation(libs.camera.camera2)
            implementation(libs.camera.lifecycle)
            implementation(libs.camera.view)
            implementation(libs.zxing.cpp)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        // Tests of Android-only code on the host JVM: data/AndroidDriverFactoryTest opens databases with Android's
        // own helper (Robolectric downloads the Android classes it runs once, about 150 MB).
        getByName("androidHostTest").dependencies {
            implementation(libs.robolectric)
            // Layout tests of shared components (ui/components/NutriListRowLayoutTest).
            implementation(libs.compose.ui.test.junit4)
            implementation(libs.compose.ui.test.manifest)
        }
    }
}

compose.resources {
    packageOfResClass = "com.nutritrack.app.resources"
}
