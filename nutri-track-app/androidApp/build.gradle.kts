plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The one host the app talks to: our server with the app food API (/api/app/v1). Given per build with
// -PAPP_API_BASE_URL=<address> or the environment variable of the same name; there is no other address in the app.
// A debug build without it talks to a server on the developer's machine, as the emulator sees it.
val appApiBaseUrl = providers.gradleProperty("APP_API_BASE_URL").orElse(providers.environmentVariable("APP_API_BASE_URL")).orElse("")
// Only when the server operator set APP_API_KEY on the server. It is not a secret: it ships inside the app.
val appApiKey = providers.gradleProperty("APP_API_KEY").orElse(providers.environmentVariable("APP_API_KEY")).orElse("")
val debugApiBaseUrl = "http://10.0.2.2:8080"
// Lite mode, the same settings as the bot's (application.yml, .env.example): the energy-dense threshold in kcal per
// 100 g, and when the one-time offer of lite mode is due. Configuration, not nutrition data; -P<NAME>=<value> or env.
fun setting(name: String, default: String) =
    providers.gradleProperty(name).orElse(providers.environmentVariable(name)).orElse(default).get().trim()
val liteEnergyDenseKcal = setting("LITE_ENERGY_DENSE_KCAL", "250").toDouble()
val liteOfferMinDaysOfUse = setting("LITE_OFFER_MIN_DAYS_OF_USE", "7").toInt()
val liteOfferWindowDays = setting("LITE_OFFER_WINDOW_DAYS", "7").toInt()
val liteOfferMinMissedDays = setting("LITE_OFFER_MIN_MISSED_DAYS", "3").toInt()

fun quoted(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

// A thin shell: the activity, the manifest and the build's settings. All UI is in :composeApp (commonMain).
android {
    namespace = "com.nutritrack.app"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "com.nutritrack.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
        buildConfigField("String", "APP_API_BASE_URL", quoted(appApiBaseUrl.get().trim()))
        buildConfigField("String", "APP_API_KEY", quoted(appApiKey.get().trim()))
        buildConfigField("double", "LITE_ENERGY_DENSE_KCAL", liteEnergyDenseKcal.toString())
        buildConfigField("int", "LITE_OFFER_MIN_DAYS_OF_USE", liteOfferMinDaysOfUse.toString())
        buildConfigField("int", "LITE_OFFER_WINDOW_DAYS", liteOfferWindowDays.toString())
        buildConfigField("int", "LITE_OFFER_MIN_MISSED_DAYS", liteOfferMinMissedDays.toString())
        // The decoder test (src/androidTest) runs on a device; see DecoderRobustnessTest.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        debug {
            buildConfigField("String", "APP_API_BASE_URL", quoted(appApiBaseUrl.get().trim().ifEmpty { debugApiBaseUrl }))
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
}

// A release without a server finds no foods on a clean install, and Android refuses plain HTTP in a release
// build (only the debug manifest allows it), so neither is built by accident.
tasks.matching { it.name == "generateReleaseBuildConfig" }.configureEach {
    val url = appApiBaseUrl
    doFirst {
        val address = url.get().trim()
        check(address.isNotEmpty()) {
            "APP_API_BASE_URL is not set. A release build needs the address of the server: " +
                "-PAPP_API_BASE_URL=<address> or the environment variable APP_API_BASE_URL."
        }
        check(address.startsWith("https:")) { "APP_API_BASE_URL of a release build must be an https address, not $address" }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":composeApp"))
    implementation(libs.activity.compose)
    // MainActivity is an AppCompatActivity: the app's language on Android 8-12.
    implementation(libs.appcompat)
    // Lets Android Studio render the @Preview functions of :composeApp.
    debugImplementation(libs.androidx.compose.ui.tooling)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.junit4)
}
