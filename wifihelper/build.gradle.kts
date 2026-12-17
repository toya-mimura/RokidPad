plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Android 10以降のアプリはWi-Fiのオン/オフを切り替えられないため、
// この補助アプリだけ targetSdk 28 で作る（RokidPadからだけ呼べる）。
android {
    namespace = "com.toyamimura.rokidpad.wifi"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.toyamimura.rokidpad.wifi"
        minSdk = 28
        @Suppress("ExpiredTargetSdkVersion")
        targetSdk = 28
        versionCode = 1
        versionName = "0.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}
