plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Signing: repo secrets (KEYSTORE_FILE env) win; otherwise the committed signing/ci-release.jks is used,
// so every CI build carries the SAME key and installs as an update over the previous one.
val ciKeystore = rootProject.file("signing/ci-release.jks")
val releaseKeystore: String? = System.getenv("KEYSTORE_FILE") ?: ciKeystore.takeIf { it.exists() }?.absolutePath
val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

android {
    namespace = "com.rbxevents.tracker"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.rbxevents.tracker"
        minSdk = 26
        targetSdk = 35
        versionCode = runNumber
        versionName = "1.1.$runNumber"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("KEYSTORE_PASSWORD") ?: "eventtracker"
                keyAlias = System.getenv("KEY_ALIAS") ?: "eventtracker"
                keyPassword = System.getenv("KEY_PASSWORD") ?: "eventtracker"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Falls back to the debug key so CI artifacts are always installable.
            signingConfig = if (releaseKeystore != null) signingConfigs.getByName("release")
            else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    packaging { jniLibs.useLegacyPackaging = false }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
}
