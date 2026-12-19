plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// RokidEmber: Emberのルームをグラスで読み書きするアプリ
android {
    namespace = "com.toyamimura.rokidember"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.toyamimura.rokidember"
        minSdk = 31
        targetSdk = 32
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
}

dependencies {
    implementation(project(":ime"))
}
