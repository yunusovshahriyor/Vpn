import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.paparazzi)
}

// Backend connection, from gradle.properties or local.properties (printed by install-backend.sh):
//   sipar.apiUrl=https://1.2.3.4:8443
//   sipar.apiPin=<base64 SHA-256 of the backend certificate>
// Leave empty to build a "manual keys only" app.
//   sipar.googleClientId=<OAuth "Web application" client ID>  (optional Google sign-in)
// Release signing (keep the keystore forever: a lost key means users must reinstall):
//   sipar.keystore=/path/to/sipar-release.p12  sipar.keystorePassword=…  sipar.keyAlias=sipar
//   (or the password in the SIPAR_KEYSTORE_PASSWORD environment variable)
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun siparProp(name: String): String =
    (project.findProperty(name) as String?) ?: localProps.getProperty(name) ?: ""

android {
    namespace = "tj.sipar.vpn"
    compileSdk = 36

    defaultConfig {
        applicationId = "tj.sipar.vpn"
        minSdk = 26
        targetSdk = 36
        versionCode = 17
        versionName = "1.0.1"
        buildConfigField("String", "API_URL", "\"${siparProp("sipar.apiUrl").trimEnd('/')}\"")
        buildConfigField("String", "API_PIN", "\"${siparProp("sipar.apiPin")}\"")
        buildConfigField("String", "GOOGLE_CLIENT_ID", "\"${siparProp("sipar.googleClientId")}\"")
        // Yandex ad units (R-M-XXXXXX-Y); for testing demo-interstitial-yandex / demo-banner-yandex.
        // Empty = that ad is off.
        buildConfigField("String", "YANDEX_INTERSTITIAL", "\"${siparProp("sipar.yandexInterstitial")}\"")
        buildConfigField("String", "YANDEX_REWARDED", "\"${siparProp("sipar.yandexRewarded")}\"")
        buildConfigField("String", "YANDEX_BANNER", "\"${siparProp("sipar.yandexBanner")}\"")
    }

    val keystore = siparProp("sipar.keystore")
    signingConfigs {
        if (keystore.isNotBlank()) create("release") {
            storeFile = file(keystore)
            // The password may also come from the SIPAR_KEYSTORE_PASSWORD environment variable.
            val pw = siparProp("sipar.keystorePassword").ifBlank { System.getenv("SIPAR_KEYSTORE_PASSWORD").orEmpty() }
            storePassword = pw
            keyAlias = siparProp("sipar.keyAlias").ifBlank { "sipar" }
            keyPassword = pw
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            // R8 stays off until a minified build has been tried on a real phone: the
            // Xray native library is ~35 MB anyway, the Kotlin code is a small part.
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // Xray ships one ~35 MB native library per CPU type: build one APK per ABI
    // (plus a universal one) so users download only what their phone needs.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }
    packaging {
        jniLibs.useLegacyPackaging = true
    }
}

dependencies {
    // Xray-core (AndroidLibXrayLite, LGPL-3.0). Rebuild: scripts/build-libv2ray.sh
    implementation(files("libs/libv2ray.aar"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play)
    implementation(libs.googleid)
    implementation(libs.yandex.mobileads)
    debugImplementation(libs.androidx.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.json)
}

// Paparazzi 1.3.5's layoutlib knows Android 35 at most: the screenshot tests render with the
// android-35 platform while the app itself compiles against and targets 36 (Google Play requirement).
tasks.matching { it.name.startsWith("preparePaparazzi") && it.name.endsWith("Resources") }.configureEach {
    doLast {
        outputs.files.files.filter { it.name == "resources.json" }.forEach { f ->
            f.writeText(f.readText().replace(Regex("\"targetSdkVersion\"\\s*:\\s*\"36\""), "\"targetSdkVersion\": \"35\""))
        }
    }
}
tasks.withType<Test>().configureEach {
    doFirst {
        // swap AGP's mockable android.jar (API 36) for one made from the android-35 platform
        val platform35 = android.sdkDirectory.resolve("platforms/android-35/android.jar")
        val mockable35 = layout.buildDirectory.file("paparazzi-android-35/android.jar").get().asFile
        if (platform35.exists()) {
            if (!mockable35.exists()) {
                mockable35.parentFile.mkdirs()
                com.android.builder.testing.MockableJarGenerator(false).createMockableJar(platform35, mockable35)
            }
            classpath = files(classpath.files.map { if (it.name == "android.jar") mockable35 else it })
        }
    }
}
