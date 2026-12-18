plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.obfusc8.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.obfusc8.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "0.1.1"
    }

    flavorDimensions += "edition"
    productFlavors {
        create("full") {
            dimension = "edition"
            applicationId = "com.obfusc8.app"
            resValue("string", "app_name", "Obfusc8 Full")
            buildConfigField("long", "MAX_DECODED_PIXELS", "12_000_000L")
            buildConfigField("int", "MAX_SOURCE_BYTES", (50 * 1024 * 1024).toString())
        }
        create("lite") {
            dimension = "edition"
            applicationId = "com.obfusc8.lite"
            resValue("string", "app_name", "Obfusc8 Lite")
            buildConfigField("long", "MAX_DECODED_PIXELS", "8_000_000L")
            buildConfigField("int", "MAX_SOURCE_BYTES", (32 * 1024 * 1024).toString())
        }
    }

    buildTypes {
        getByName("debug") {
            // Separate preview IDs keep both test editions alongside production apps.
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.biometric:biometric:1.2.0-alpha05")
    // Bundled ML Kit models: inference runs on-device without network access.
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:face-detection:16.1.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
