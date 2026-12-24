import java.util.Properties

val LIVE_MANIFEST_URL = "https://quranhub.verathic.com/manifest.json"

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Release signing (Play upload key). quran-hub-android/keystore.properties is gitignored and holds
// storeFile, storePassword, keyAlias, keyPassword. Without it, release builds come out unsigned.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.quranhub.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // Store id (permanent once on Play). The Kotlin namespace stays com.quranhub.app.
        applicationId = "com.verathic.quranhub.app"
        // A test build beside the normal app: -PappIdSuffix=.test -PappLabel="Quran Hub Test".
        applicationIdSuffix = providers.gradleProperty("appIdSuffix").orNull
        manifestPlaceholders["appLabel"] = providers.gradleProperty("appLabel").getOrElse("@string/app_name")
        minSdk = 26
        targetSdk = 37
        // Play needs a higher versionCode for every upload: -PversionCode=N (or bump the default here).
        versionCode = providers.gradleProperty("versionCode").map { it.toInt() }.getOrElse(1)
        versionName = providers.gradleProperty("versionName").getOrElse("0.1.0")
        // The one place for the pack manifest URL: the live packs server (quran-hub-server/deploy.sh).
        // For the local dev server: -PquranHubManifestUrl=http://127.0.0.1:8080/manifest.json
        // and `adb reverse tcp:8080 tcp:8080`.
        val manifestUrl = providers.gradleProperty("quranHubManifestUrl").getOrElse(LIVE_MANIFEST_URL)
        buildConfigField("String", "DEFAULT_MANIFEST_URL", "\"$manifestUrl\"")
        // ARM phones only: ONNX Runtime (from the Tilawa SDK) is 26-36 MB per ABI, stored uncompressed, and the x86
        // builds would add ~90 MB for emulators we don't use (the Mac's are arm64).
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    signingConfigs {
        if (keystoreProps.getProperty("storeFile") != null) {
            create("upload") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8 shrinks and obfuscates; Play gets the mapping file inside the bundle to de-obfuscate crash reports.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Native symbol tables (ONNX Runtime, Tilawa) go into the bundle so Play can symbolicate native crashes.
            ndk { debugSymbolLevel = "SYMBOL_TABLE" }
            signingConfig = signingConfigs.findByName("upload")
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

// A store build must fetch packs from a public HTTPS host, never the local dev server.
if (gradle.startParameter.taskNames.any { it.contains("Release") }) {
    val url = providers.gradleProperty("quranHubManifestUrl").getOrElse(LIVE_MANIFEST_URL)
    check(url.startsWith("https://")) {
        "Release builds need -PquranHubManifestUrl=https://.../manifest.json"
    }
}
