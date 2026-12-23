import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// 64-bit ARM covers most phones with Android 8 or later. Some, such as the Galaxy A13 and M13, have a 32-bit
// Android and need armeabi-v7a, which releases have in a file of its own. Virtual phones need x86 and x86_64.
val abis = (findProperty("abis") as String? ?: "arm64-v8a").split(',')

// Another version of the app is a folder outside this project. The README describes what is in it.
val edition = (findProperty("edition") as String?)?.let(rootProject::file)
val editionSettings = Properties().apply { edition?.resolve("edition.properties")?.reader()?.use(::load) }

// The key that releases are signed with stays outside the project: on GitHub it is in the repository's
// secrets, and on the owner's PC in the AndroidPlayer-key folder. Without it, the debug key is used.
val keyFolder = File(System.getProperty("user.home"), "AndroidPlayer-key")
val releaseKey = System.getenv("RELEASE_KEY_FILE")?.let(::File) ?: File(keyFolder, "player.jks")
val releasePassword = System.getenv("RELEASE_KEY_PASSWORD")
    ?: File(keyFolder, "password.txt").takeIf { it.exists() }?.readText()?.trim()
val hasReleaseKey = releaseKey.exists() && !releasePassword.isNullOrEmpty()

android {
    namespace = "com.wondle.player"
    // The API we compile against. Behaviour on the phone is decided by targetSdk below.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = editionSettings.getProperty("id") ?: "com.wondle.player"
        minSdk = 26
        targetSdk = 37
        versionCode = editionSettings.getProperty("versionCode")?.toInt() ?: 8
        versionName = "1.0.1"
        ndk { abiFilters += abis }
    }

    sourceSets {
        named("main") { kotlin.directories += (edition?.resolve("kotlin") ?: file("src/standard/java")).path }
        if (edition != null) {
            named("test") { kotlin.directories += edition.resolve("test").path }
            // Resources of a build type replace those in main that have the same name.
            for (type in listOf("debug", "release")) named(type) { res.directories += edition.resolve("res").path }
        }
    }

    ndkVersion = "28.2.13676358"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    signingConfigs {
        if (hasReleaseKey) create("release") {
            storeFile = releaseKey
            storePassword = releasePassword
            keyAlias = "player"
            keyPassword = releasePassword
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (hasReleaseKey) "release" else "debug")
        }
    }
    buildFeatures { compose = true }
    // yt-dlp's Python and FFmpeg are programs, not libraries: Android must unpack them to run them.
    packaging {
        jniLibs {
            useLegacyPackaging = true
            // Dropping unused processors early saves hundreds of MB while building.
            excludes += (listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64") - abis.toSet()).map { "lib/$it/**" }
            // These are zip files with a library's name, so there is nothing to strip from them.
            keepDebugSymbols += "**/*.zip.so"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Two test classes at a time: faster, and still fits in 8 GB of RAM.
        unitTests.all {
            it.maxParallelForks = 2
            // Built from the same C++ sources by dsp-tests/build.sh
            it.systemProperty("player.eq.desktop", rootProject.file("dsp-tests/build/playereq.dll").path)
        }
    }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)
    implementation(libs.coroutines.android)
    implementation(libs.coroutines.guava)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.reorderable)
    implementation(libs.youtubedl)
    implementation(libs.youtubedl.ffmpeg)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.test.core)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    debugImplementation(libs.compose.ui.test.manifest)
}
