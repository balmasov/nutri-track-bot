plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
}

kotlin {
    compilerOptions {
        optIn.add("kotlin.time.ExperimentalTime")
    }

    android {
        namespace = "com.nutritrack.shared"
        compileSdk { version = release(37) { minorApiLevel = 2 } }
        minSdk = 26
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    }
    // JVM: the tests run here (and a desktop build could use it).
    jvm {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    }
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            implementation(libs.coroutines.core)
            implementation(libs.serialization.json)
            api(libs.datetime)
            // api: the app modules hand an HTTP engine and a database driver to NutriCore.
            api(libs.ktor.client.core)
            api(libs.sqldelight.runtime)
            implementation(libs.io.core)
            implementation(libs.libsodium.bindings)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        androidMain.dependencies {
            implementation(libs.sqldelight.android.driver)
            implementation(libs.ktor.client.okhttp)
        }
        jvmMain.dependencies {
            implementation(libs.sqldelight.sqlite.driver)
            implementation(libs.ktor.client.okhttp)
        }
        jvmTest.dependencies {
            implementation(libs.snakeyaml)
            implementation(libs.testcontainers)
            implementation(libs.testcontainers.postgresql)
                implementation(libs.zxing.core)
        }
        iosMain.dependencies {
            implementation(libs.sqldelight.native.driver)
            implementation(libs.ktor.client.darwin)
        }
    }
}

sqldelight {
    databases {
        create("NutriDatabase") {
            packageName.set("com.nutritrack.shared.db")
            // Schema snapshots (<version>.db) for checking the .sqm migrations: verifySqlDelightMigration.
            schemaOutputDirectory.set(file("src/commonMain/sqldelight/databases"))
            verifyMigrations.set(true)
        }
    }
}

tasks.withType<Test>().configureEach {
    // Where the tests find the app's sources (URL check, schema snapshots) and the server's files they compare the
    // app with: the API contract and the pack schema. Those two are in the repository once the server part
    // (S2-01) is merged; until then, or to test against another checkout: -Pnutritrack.server.checkout=<dir>.
    // The tests that need them are skipped when the files are not there.
    systemProperty("nutritrack.app.root", rootDir.absolutePath)
    systemProperty(
        "nutritrack.server.checkout",
        providers.gradleProperty("nutritrack.server.checkout").orNull ?: rootDir.parentFile.absolutePath,
    )
}

// Store screenshots: a backup file with a made-up week, restored in the app like any backup (docs/release/README.md).
// ./gradlew :shared:demoBackup -PdemoLang=ru -PdemoServer=<address>   needs a server with the USDA foods
tasks.register<JavaExec>("demoBackup") {
    val lang = providers.gradleProperty("demoLang").orElse("en").get()
    val main = kotlin.jvm().compilations.getByName("main")
    val test = kotlin.jvm().compilations.getByName("test")
    classpath(main.output.allOutputs, test.output.allOutputs, test.runtimeDependencyFiles)
    mainClass.set("com.nutritrack.shared.demo.DemoBackupKt")
    args(
        providers.gradleProperty("demoServer").orElse("http://localhost:8080").get(), lang,
        layout.buildDirectory.file("demo/nutritrack-demo-$lang.json").get().asFile.path,
    )
}

tasks.withType<JavaCompile>().configureEach {
    sourceCompatibility = "17"
    targetCompatibility = "17"
}
