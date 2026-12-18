plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.lockin.app"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.lockin.app"
        minSdk = 26
        targetSdk = 33
        versionCode = 26
        versionName = "2.0.0-holdfast"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
