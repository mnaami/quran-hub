plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.quranhub.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.quranhub.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        // The one place for the pack manifest URL; override with -PquranHubManifestUrl=https://... .
        // Dev default: 127.0.0.1 works on a phone or emulator after `adb reverse tcp:8080 tcp:8080`.
        // A release build needs an HTTPS/CDN host (see README).
        val manifestUrl = providers.gradleProperty("quranHubManifestUrl").getOrElse("http://127.0.0.1:8080/manifest.json")
        buildConfigField("String", "DEFAULT_MANIFEST_URL", "\"$manifestUrl\"")
        // ARM phones only: ONNX Runtime (from the Tilawa SDK) is 26-36 MB per ABI, stored uncompressed, and the x86
        // builds would add ~90 MB for emulators we don't use (the Mac's are arm64).
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
    androidResources {
        // The SQLite pack is read as a raw file; keep it uncompressed.
        noCompress += "db"
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    // Recite and check: runs Tilawa's listener model (downloaded on demand, never bundled).
    // Tilawa (recitation tracking and mistakes): its own engine in QuickJS with ONNX Runtime, from Maven Central.
    implementation(libs.tilawa.android)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.sqlite.jdbc)
    // Android's org.json is a stub in local unit tests; use the real one.
    testImplementation(libs.json)
}
