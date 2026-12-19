plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

// 共通部品：ローマ字かな変換、SKK辞書によるかな漢字変換、1行入力エンジン
android {
    namespace = "com.toyamimura.rokid.ime"
    compileSdk = 34

    defaultConfig {
        minSdk = 31
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
