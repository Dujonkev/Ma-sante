plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Même numéro de version que l'intégration : 0.1.0 donne le code 100.
val appVersion = Regex("\"version\": \"([0-9.]+)\"")
    .find(rootProject.file("../custom_components/ma_sante/manifest.json").readText())!!.groupValues[1]
val appCode = appVersion.split(".").fold(0) { code, part -> code * 100 + part.toInt() }

// Clé de signature : fichier privé, jamais publié sur GitHub (voir android/README.md).
val keystore = rootProject.file("ma-sante.jks")
val keystorePassword: String? = System.getenv("KEYSTORE_PASSWORD")

android {
    namespace = "fr.masante.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "fr.masante.app"
        minSdk = 28
        targetSdk = 36
        versionCode = appCode
        versionName = appVersion
    }
    signingConfigs {
        if (keystore.exists() && keystorePassword != null) create("release") {
            storeFile = keystore
            storePassword = keystorePassword
            keyAlias = "masante"
            keyPassword = keystorePassword
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    testOptions { unitTests { isIncludeAndroidResources = true; isReturnDefaultValues = true } }
}

dependencies {
    implementation("androidx.health.connect:connect-client:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.10.5")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation(platform("androidx.compose:compose-bom:2025.09.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")

    testImplementation("org.json:json:20250517")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.health.connect:connect-testing:1.0.0-alpha03")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
