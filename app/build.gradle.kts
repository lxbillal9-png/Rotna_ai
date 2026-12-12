plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ratna.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ratna.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 29
        versionName = "4.2"
        // Redmi 12C ইত্যাদি আধুনিক ফোন arm64; APK ছোট রাখতে শুধু এটি
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    buildTypes {
        // Release: debuggable নয় → debug APK-এর চেয়ে দ্রুত/ঠান্ডা। ইনস্টলের জন্য debug-কী দিয়ে সাইন (নিজের ব্যবহারের APK)।
        release {
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false   // Filament-এ reflection আছে, তাই R8 বন্ধ
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
}
