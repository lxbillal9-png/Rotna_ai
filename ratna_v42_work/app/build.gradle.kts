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
        versionCode = 43
        versionName = "5.7"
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
    testOptions { unitTests.isReturnDefaultValues = true }

    // Islamic bundle dataset (quran.tsv.gzip / hadith_bundled.tsv.gzip) APK-তে
    // অসংকুচিত (stored) রাখা হয়, যাতে AssetManager সরাসরি gzip stream দেয়।
    // ".gz" extension ব্যবহার করা যাবে না: AAPT সেটা decompress করে নাম বদলে দেয়।
    androidResources { noCompress += "gzip" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // ব্যাকগ্রাউন্ড এজেন্ট (ব্যাটারি-বান্ধব নির্ধারিত কাজ)
    implementation("androidx.work:work-runtime:2.9.1")
    // JVM ইউনিট টেস্ট (আঞ্চলিক নমুনা-ডেটাবেস)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
}
