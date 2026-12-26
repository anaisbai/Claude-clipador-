plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.claude.clipador"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.claude.clipador"
        minSdk = 29
        targetSdk = 35
        versionCode = 2
        versionName = "2.0"
    }
    signingConfigs {
        getByName("debug") {
            storeFile = file(System.getenv("KEYSTORE_FILE") ?: "clipador.jks")
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = "clipador"
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
