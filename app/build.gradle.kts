// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.soriful.inaya"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.soriful.inaya"
        minSdk = 24
        targetSdk = 35
        versionCode = 5
        versionName = "1.0.4"
        vectorDrawables {
            useSupportLibrary = true
        }
        // No native libraries are used today. If one is added later, keep only
        // the ABIs used by phones and tablets so the single APK installs everywhere.
        ndk {
            abiFilters.addAll(listOf("arm64-v8a", "armeabi-v7a"))
        }
    }

    // Always build one universal APK. No ABI splits, so no APK can be missing
    // the native library it needs on a given phone.
    splits {
        abi {
            isEnable = false
        }
    }

    signingConfigs {
        getByName("debug") {
            // Committed debug-only key so every CI build uses the same signature
            // and can update an earlier debug install. It is not a secret.
            storeFile = rootProject.file("keystore/inaya-debug.keystore")
            storePassword = "android"
            keyAlias = "inaya-debug"
            keyPassword = "android"
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
        create("release") {
            // Committed release key so CI can produce a reproducible, non-debug
            // signed APK that supports future updates. Keep this keystore and
            // its password stable; losing it breaks updates for release installs.
            // NOTE: for a real production app, move this key to a secret store.
            storeFile = rootProject.file("keystore/inaya-release.keystore")
            storePassword = "android"
            keyAlias = "inaya-release"
            keyPassword = "android"
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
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

    packaging {
        // Store native libraries compressed and let the installer extract them.
        // This classic layout (extractNativeLibs=true) is accepted by more OEM
        // installers than the newer uncompressed, non-extracted layout.
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.navigation:navigation-compose:2.8.2")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // No ui-tooling in the APK: it adds an exported PreviewActivity and extra
    // debug-only code for no runtime benefit.
}
