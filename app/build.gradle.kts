plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Firma con chiave fissa se le variabili sono presenti (CI con secret, o in locale).
// Senza, si usa la chiave debug standard della macchina.
val rcKeystore: String? = System.getenv("RC_KEYSTORE")

android {
    namespace = "it.repcountergym"
    compileSdk = 35
    defaultConfig {
        applicationId = "it.repcountergym"
        minSdk = 26
        targetSdk = 35
        versionCode = System.getenv("RC_VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = "1.1"
    }
    signingConfigs {
        if (rcKeystore != null && file(rcKeystore).exists()) {
            create("fixed") {
                storeFile = file(rcKeystore)
                storePassword = System.getenv("RC_STORE_PASSWORD")
                keyAlias = System.getenv("RC_KEY_ALIAS")
                keyPassword = System.getenv("RC_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        getByName("debug") {
            signingConfigs.findByName("fixed")?.let { signingConfig = it }
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
