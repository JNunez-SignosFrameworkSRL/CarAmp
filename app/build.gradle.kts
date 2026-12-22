import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

plugins {
    alias(libs.plugins.android.app)
    alias(libs.plugins.android.kotlin)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    namespace = "com.junior0310.caramp"
    compileSdk = libs.versions.compile.sdk.get().toInt()
    // BigCar: NDK relocated to an ASCII path (user home contains non-ASCII chars that break Clang/libc++).
    ndkPath = "C:\\Android\\ndk\\27.0.12077973"

    defaultConfig {
        applicationId = "com.junior0310.caramp"
        minSdk = libs.versions.min.sdk.get().toInt()
        targetSdk = libs.versions.target.sdk.get().toInt()

        // BigCar: minutes since 2025-01-01 at build time, so every build is higher than the last and
        // Android always accepts it as an update (was a fixed 115 from Symphony).
        versionCode = ChronoUnit.MINUTES.between(LocalDateTime.of(2025, 1, 1, 0, 0), LocalDateTime.now()).toInt()
        // BigCar: the name upstream left fixed at "2024.12.115" is now the build date and time as
        // YY.MDD.HHMM (month without a leading zero), so every APK shows when it was built:
        // 2026-12-14 22:09 -> 26.1214.2209, 2027-01-05 08:30 -> 27.105.0830.
        versionName = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yy.Mdd.HHmm"))
        versionName = System.getenv("APP_VERSION_NAME") ?: versionName
        // BigCar: public Nextcloud share link where every release is saved; the app updates itself
        // from it. Comes from secrets/secrets.txt (CARAMP_UPDATE_URL) so the link stays out of git.
        buildConfigField("String", "UPDATE_SHARE_URL", "\"${System.getenv("CARAMP_UPDATE_URL") ?: ""}\"")
        // BigCar: edit link of the Nextcloud "Pendientes" folder (the user's list of fixes to do,
        // PendingFixes.md). Only that folder: it can't touch the releases. From CARAMP_FIXES_URL.
        buildConfigField("String", "FIXES_SHARE_URL", "\"${System.getenv("CARAMP_FIXES_URL") ?: ""}\"")

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        register("release") {
            storeFile = System.getenv("SIGNING_KEYSTORE_FILE")?.let { rootProject.file(it) }
            storePassword = System.getenv("SIGNING_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("SIGNING_KEY_ALIAS")
            keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
        }
        // BigCar: debug builds sign with a key kept in the project (secrets/debug.keystore, a copy
        // of the 2026-12-07 machine debug key), not the per-machine ~/.android one. When that one
        // was regenerated, the car could only install the update after uninstalling, which wiped
        // every setting. With a fixed key, updates install over the old app and keep its data.
        rootProject.file("secrets/debug.keystore").takeIf { it.exists() }?.let { keystore ->
            register("pinnedDebug") {
                storeFile = keystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
            ndk {
                debugSymbolLevel = "FULL"
            }
        }
        create("nightly") {
            initWith(getByName("release"))
        }
        create("canary") {
            initWith(getByName("release"))
            applicationIdSuffix = ".canary"
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // BigCar: non-debuggable so Android 15 drops the "app compatibility / 16 KB" warning dialog.
            isDebuggable = false
            signingConfigs.findByName("pinnedDebug")?.let { signingConfig = it }
        }
    }

    splits {
        abi {
            // BigCar: phone (S25 Ultra) and car (UNISOC uis7862a) are arm64; the Altice TV box
            // (Sagemcom DIW377) has a 64-bit CPU but runs 32-bit Android -> armeabi-v7a too. The
            // universal APK carries both and Android picks the matching one when installing.
            isEnable = true
            isUniversalApk = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
        }
    }

    compileOptions {
        // BigCar: NewPipeExtractor calls Java APIs newer than the car head unit Android
        // (e.g. URLEncoder.encode(String, Charset), API 33). Desugaring backports them.
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += "-opt-in=kotlin.RequiresOptIn"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes.add("/META-INF/{AL2.0,LGPL2.1}")
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    testOptions {
        unitTests.all {
            it.useJUnitPlatform()
        }
    }

    room {
        schemaDirectory("$projectDir/room-schemas")
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs.nio)
    implementation(project(":metaphony"))
    implementation(libs.activity.compose)
    implementation(libs.coil)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.material3)
    implementation(libs.compose.navigation)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.core)
    implementation(libs.core.splashscreen)
    implementation(libs.fuzzywuzzy)
    // BigCar: drag to reorder songs in the queue and in lists.
    implementation(libs.reorderable)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.lifecycle.runtime)
    implementation(libs.media)
    implementation(libs.okhttp3)
    // BigCar: YouTube search + playback.
    implementation(libs.media3.exoplayer)
    // BigCar: HLS (.m3u8) internet radio stations.
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.newpipe.extractor)
    ksp(libs.room.compiler)
    implementation(libs.room.ktx)
    implementation(libs.room.runtime)

    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit.jupiter)
}
