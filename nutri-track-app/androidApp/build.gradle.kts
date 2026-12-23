import java.net.URI
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.aboutlibraries.android)
    alias(libs.plugins.kotlin.compose)
}

// The one host the app talks to: our server with the app food API (/api/app/v1). Given per build with
// -PAPP_API_BASE_URL=<address> or the environment variable of the same name; there is no other address in the app.
// A debug build without it talks to a server on the developer's machine, as the emulator sees it.
val appApiBaseUrl = providers.gradleProperty("APP_API_BASE_URL").orElse(providers.environmentVariable("APP_API_BASE_URL")).orElse("")
// Only when the server operator set APP_API_KEY on the server. It is not a secret: it ships inside the app.
val appApiKey = providers.gradleProperty("APP_API_KEY").orElse(providers.environmentVariable("APP_API_KEY")).orElse("")
val debugApiBaseUrl = "http://10.0.2.2:8080"
// The second place the food packs can be downloaded from, used only when our server cannot be reached and only for
// pack files (shared/net/PackMirror): the folder of the GitHub release that .github/workflows/packs.yml publishes.
// Every pack from there is checked against the signature of the pack list like one from our server. A fork gives its
// own folder with -PPACK_MIRROR_URL=<address> (and its own signing keys); empty switches the second place off.
val packMirrorUrl = providers.gradleProperty("PACK_MIRROR_URL").orElse(providers.environmentVariable("PACK_MIRROR_URL"))
    .orElse("https://github.com/balmasov/nutri-track-bot/releases/download/packs-latest")
// The last step of a lookup while our server cannot be reached: Open Food Facts asked by the phone itself, for one
// product by its barcode or a search by name (shared/net/OpenFoodFactsApi). The user can switch it off in Privacy,
// and offline-only mode never does it. Empty switches the step off for the build; a debug build can point it at a
// stand-in with -POFF_DIRECT_URL=<address>.
val offDirectUrl = providers.gradleProperty("OFF_DIRECT_URL").orElse(providers.environmentVariable("OFF_DIRECT_URL"))
    .orElse("https://world.openfoodfacts.org")
// The project's page, sent to Open Food Facts in the User-Agent of those lookups ("NutriTrack/1.0 (Android; +<page>)")
// so that they can tell who asks. A placeholder: empty until the project has a page to name; then the User-Agent is
// "NutriTrack/1.0 (Android)". Never an email address and never anything about the user.
val projectUrl = providers.gradleProperty("PROJECT_URL").orElse(providers.environmentVariable("PROJECT_URL")).orElse("")
// Lite mode, the same settings as the bot's (application.yml, .env.example): the energy-dense threshold in kcal per
// 100 g, and when the one-time offer of lite mode is due. Configuration, not nutrition data; -P<NAME>=<value> or env.
fun setting(name: String, default: String) =
    providers.gradleProperty(name).orElse(providers.environmentVariable(name)).orElse(default).get().trim()
val liteEnergyDenseKcal = setting("LITE_ENERGY_DENSE_KCAL", "250").toDouble()
val liteOfferMinDaysOfUse = setting("LITE_OFFER_MIN_DAYS_OF_USE", "7").toInt()
val liteOfferWindowDays = setting("LITE_OFFER_WINDOW_DAYS", "7").toInt()
val liteOfferMinMissedDays = setting("LITE_OFFER_MIN_MISSED_DAYS", "3").toInt()

// The one place of the app's version: version.properties.
val appVersion = Properties().apply {
    load(providers.fileContents(rootProject.layout.projectDirectory.file("version.properties")).asText.get().reader())
}

// The upload key of Google Play lives outside the repository: NUTRITRACK_UPLOAD_STORE_FILE, _STORE_PASSWORD,
// _KEY_ALIAS and _KEY_PASSWORD, in ~/.gradle/gradle.properties or as environment variables. Without them a release
// build is unsigned (CI), and Google Play does not take it.
val uploadKey = listOf("STORE_FILE", "STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")
    .associateWith { setting("NUTRITRACK_UPLOAD_$it", "") }
val uploadKeySet = uploadKey.values.all { it.isNotEmpty() }

/**
 * Why [address] cannot be the server of a store build; null: it can. A store build talks to a real host over HTTPS,
 * never to a developer's machine, an IP address or a name that only a test network knows.
 */
fun releaseAddressProblem(address: String): String? {
    val example = "-PAPP_API_BASE_URL=<address> or the environment variable APP_API_BASE_URL"
    if (address.isEmpty()) return "APP_API_BASE_URL is not set. A release build needs the address of the server: $example."
    val uri = runCatching { URI(address) }.getOrNull()
    val host = uri?.host?.lowercase()?.trimEnd('.')
    return when {
        uri == null || host == null || uri.scheme?.lowercase() != "https" ->
            "APP_API_BASE_URL of a release build must be an https address, not $address"
        uri.userInfo != null || uri.query != null || uri.fragment != null || uri.path.orEmpty().trim('/').isNotEmpty() ->
            "APP_API_BASE_URL is scheme, host and port only, not $address"
        host.startsWith("[") || host.all { it.isDigit() || it == '.' } ->
            "APP_API_BASE_URL of a release build must be a host name, not the IP address $host"
        '.' !in host || host.substringAfterLast('.') in setOf("localhost", "test", "local", "internal", "invalid") ->
            "APP_API_BASE_URL of a release build must be a public host, not $host"
        else -> null
    }
}

/**
 * Why [address] cannot be the pack mirror of a store build; null: it can. A store build downloads packs from our
 * server or from a release folder on GitHub over HTTPS, and from nowhere else.
 */
fun releaseMirrorProblem(address: String): String? {
    if (address.isEmpty()) return null
    val uri = runCatching { URI(address) }.getOrNull()
    val folder = Regex("/[A-Za-z0-9._-]+/[A-Za-z0-9._-]+/releases/download/[A-Za-z0-9._-]+/?")
    val fits = uri != null && uri.scheme == "https" && uri.host == "github.com" && uri.port == -1 && uri.userInfo == null &&
        uri.query == null && uri.fragment == null && folder.matches(uri.path.orEmpty()) && ".." !in uri.path
    return if (fits) null else "PACK_MIRROR_URL of a release build is https://github.com/<owner>/<repo>/releases/download/<tag> or empty, not $address"
}

/**
 * Why these cannot be the direct lookup settings of a store build; null: they can. A store build asks Open Food
 * Facts itself or nobody, and names a page, not a person.
 */
fun releaseDirectProblem(address: String, page: String): String? {
    val uri = runCatching { URI(page) }.getOrNull()
    return when {
        address.isNotEmpty() && address.trimEnd('/') != "https://world.openfoodfacts.org" ->
            "OFF_DIRECT_URL of a release build is https://world.openfoodfacts.org or empty, not $address"
        page.isEmpty() -> null
        uri == null || uri.scheme != "https" || uri.host == null || uri.userInfo != null || '@' in page || page.any { it.isWhitespace() } ->
            "PROJECT_URL is the https address of the project's page (no email address), not $page"
        else -> null
    }
}

fun quoted(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

// A thin shell: the activity, the manifest and the build's settings. All UI is in :composeApp (commonMain).
android {
    namespace = "com.nutritrack.app"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "com.nutritrack.app"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersion.getProperty("versionCode").trim().toInt()
        versionName = appVersion.getProperty("versionName").trim()
        manifestPlaceholders["appLabel"] = "NutriTrack"
        buildConfigField("String", "APP_API_BASE_URL", quoted(appApiBaseUrl.get().trim()))
        buildConfigField("String", "APP_API_KEY", quoted(appApiKey.get().trim()))
        buildConfigField("String", "PACK_MIRROR_URL", quoted(packMirrorUrl.get().trim()))
        buildConfigField("String", "OFF_DIRECT_URL", quoted(offDirectUrl.get().trim()))
        buildConfigField("String", "PROJECT_URL", quoted(projectUrl.get().trim()))
        buildConfigField("double", "LITE_ENERGY_DENSE_KCAL", liteEnergyDenseKcal.toString())
        buildConfigField("int", "LITE_OFFER_MIN_DAYS_OF_USE", liteOfferMinDaysOfUse.toString())
        buildConfigField("int", "LITE_OFFER_WINDOW_DAYS", liteOfferWindowDays.toString())
        buildConfigField("int", "LITE_OFFER_MIN_MISSED_DAYS", liteOfferMinMissedDays.toString())
        // The decoder test (src/androidTest) runs on a device; see DecoderRobustnessTest.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        if (uploadKeySet) {
            create("upload") {
                storeFile = file(uploadKey.getValue("STORE_FILE"))
                storePassword = uploadKey.getValue("STORE_PASSWORD")
                keyAlias = uploadKey.getValue("KEY_ALIAS")
                keyPassword = uploadKey.getValue("KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        debug {
            buildConfigField("String", "APP_API_BASE_URL", quoted(appApiBaseUrl.get().trim().ifEmpty { debugApiBaseUrl }))
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("upload")
        }
        // The release build for a test server: the same code, R8 and all, but it takes any https address and trusts
        // the certificate authorities the user installed (src/rehearsal), and it is signed with the debug key. Its
        // own application id keeps it off the store and beside the app that is installed. -PREHEARSAL_SAME_ID keeps
        // the id, to test an update over a debug build.
        create("rehearsal") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            signingConfig = signingConfigs.getByName("debug")
            if (!providers.gradleProperty("REHEARSAL_SAME_ID").isPresent) applicationIdSuffix = ".rehearsal"
            versionNameSuffix = "-rehearsal"
            manifestPlaceholders["appLabel"] = "NutriTrack R"
        }
    }
    sourceSets {
        // No debug tools here either.
        getByName("rehearsal").kotlin.directories.add("src/release/kotlin")
    }
    packaging {
        // JNA still brings libraries for processors no Android 8 phone has.
        jniLibs.excludes += listOf("lib/armeabi/**", "lib/mips/**", "lib/mips64/**")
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
// build (res/xml/network_security_config.xml), so neither is built by accident.
tasks.matching { it.name == "generateReleaseBuildConfig" }.configureEach {
    val problem = releaseAddressProblem(appApiBaseUrl.get().trim()) ?: releaseMirrorProblem(packMirrorUrl.get().trim())
        ?: releaseDirectProblem(offDirectUrl.get().trim(), projectUrl.get().trim())
    doFirst { check(problem == null) { problem!! } }
}
tasks.matching { it.name == "generateRehearsalBuildConfig" }.configureEach {
    val address = appApiBaseUrl.get().trim()
    val mirror = packMirrorUrl.get().trim()
    val direct = offDirectUrl.get().trim()
    doFirst {
        check(direct.isEmpty() || direct.startsWith("https://")) { "OFF_DIRECT_URL of a rehearsal build must be an https address or empty, not '$direct'" }
        check(address.startsWith("https://")) { "APP_API_BASE_URL of a rehearsal build must be an https address, not '$address'" }
        check(mirror.isEmpty() || mirror.startsWith("https://")) { "PACK_MIRROR_URL of a rehearsal build must be an https address or empty, not '$mirror'" }
    }
}

// The rule above, tried on addresses it must take and refuse.
tasks.register("checkReleaseAddressRule") {
    group = "verification"
    description = "Checks which server addresses a release build takes."
    val wrong = listOf(
        "https://api.example.com" to true, "https://api.example.com/" to true, "https://api.example.com:8443" to true,
        "" to false, "http://api.example.com" to false, "api.example.com" to false, "https://" to false,
        "https://localhost" to false, "https://localhost:8443" to false, "https://app.localhost" to false,
        "https://10.0.2.2" to false, "https://192.168.1.5:8080" to false, "https://[::1]" to false,
        "https://api.nutritrack.test" to false, "https://nas.local" to false,
        "https://api.example.com/api/app/v1" to false, "https://user@api.example.com" to false,
    ).filter { (address, taken) -> (releaseAddressProblem(address) == null) != taken }
    val github = "https://github.com/owner/repo/releases/download"
    val wrongMirrors = listOf(
        "" to true, "$github/packs-latest" to true, "$github/packs-latest/" to true, "$github/packs-2026-12-27" to true,
        "http://github.com/owner/repo/releases/download/packs-latest" to false, "$github/packs-latest/more" to false,
        "$github/" to false, "https://github.com/owner/repo" to false, "https://github.com" to false,
        "https://github.com:8443/owner/repo/releases/download/packs-latest" to false,
        "https://github.com.example.com/owner/repo/releases/download/packs-latest" to false,
        "https://user@github.com/owner/repo/releases/download/packs-latest" to false,
        "$github/packs-latest?x=1" to false, "https://github.com/owner/../releases/download/packs-latest" to false,
        "https://mirror.example.com/owner/repo/releases/download/packs-latest" to false, "http://10.0.2.2:8090/packs-latest" to false,
    ).filter { (address, taken) -> (releaseMirrorProblem(address) == null) != taken }
    val off = "https://world.openfoodfacts.org"
    val wrongDirect = listOf(
        ("" to "") to true, (off to "") to true, ("$off/" to "") to true, (off to "https://project.example.com/nutritrack") to true,
        ("" to "https://project.example.com") to true,
        ("http://world.openfoodfacts.org" to "") to false, ("https://world.openfoodfacts.net" to "") to false,
        ("https://world.openfoodfacts.org.example.com" to "") to false, ("http://10.0.2.2:8091" to "") to false,
        (off to "http://project.example.com") to false, (off to "someone@example.com") to false,
        (off to "https://someone@example.com") to false, (off to "mailto:someone@example.com") to false,
        (off to "https://project.example.com/?contact=someone@example.com") to false, (off to "not a page") to false,
    ).filter { (settings, taken) -> (releaseDirectProblem(settings.first, settings.second) == null) != taken }
    doLast {
        check(wrongDirect.isEmpty()) { "Wrong answer for the direct lookup: " + wrongDirect.joinToString { "${it.first.first.ifEmpty { "(empty)" }} with ${it.first.second.ifEmpty { "(empty)" }}" } }
        check(wrong.isEmpty()) { "Wrong answer for: " + wrong.joinToString { it.first.ifEmpty { "(empty)" } } }
        check(wrongMirrors.isEmpty()) { "Wrong answer for the pack mirror: " + wrongMirrors.joinToString { it.first.ifEmpty { "(empty)" } } }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// About → Open-source licences: res/raw/aboutlibraries.json, made in every build from the libraries that are really in
// it. A library under a licence that is not on this list stops the build, so that somebody looks at it first.
aboutLibraries {
    offlineMode = true
    // The licence texts; the libraries with a copyright line of their own have a file in licences/libraries.
    collect { configPath = file("licences") }
    library { requireLicense = true }
    license {
        allowedLicenses.addAll("Apache-2.0", "MIT", "BSD-3-Clause", "ISC")
        // JNA is offered under Apache 2.0 or the LGPL; we take Apache 2.0.
        allowedLicensesMap.put("LGPL-2.1-or-later", listOf("net.java.dev.jna:jna"))
        strictMode = com.mikepenz.aboutlibraries.plugin.StrictMode.FAIL
    }
}

dependencies {
    implementation(project(":composeApp"))
    implementation(libs.activity.compose)
    // MainActivity is an AppCompatActivity: the app's language on Android 8-12.
    implementation(libs.appcompat)
    // Lets Android Studio render the @Preview functions of :composeApp.
    debugImplementation(libs.androidx.compose.ui.tooling)
    // The empty activity the Compose tests show their screens in; not in a release build.
    debugImplementation(libs.compose.ui.test.manifest)
    androidTestImplementation(libs.compose.ui.test.accessibility)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.junit4)
}
