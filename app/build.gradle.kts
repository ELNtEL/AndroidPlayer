plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.wondle.player"
    // The API we compile against. Behaviour on the phone is decided by targetSdk below.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.wondle.player"
        minSdk = 26
        targetSdk = 37
        versionCode = 4
        versionName = "0.7.0"
        // 64-bit phones only, which covers nearly everything on Android 8 and later.
        ndk { abiFilters += "arm64-v8a" }
    }

    ndkVersion = "28.2.13676358"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Personal sideloaded app: the debug key is enough, and lets either build update the other.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true }
    // yt-dlp's Python and FFmpeg are programs, not libraries: Android must unpack them to run them.
    packaging {
        jniLibs {
            useLegacyPackaging = true
            // Only arm64 is used. Dropping the rest early saves hundreds of MB while building.
            excludes += listOf("lib/armeabi-v7a/**", "lib/x86/**", "lib/x86_64/**")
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
    implementation(libs.coil.compose)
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
