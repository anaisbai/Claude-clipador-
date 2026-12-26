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
        versionCode = 5
        versionName = "2.3"
        // usa icone.png da raiz do repositório, se existir
        val icone = rootProject.file("icone.png")
        if (icone.exists()) icone.copyTo(file("src/main/res/drawable-nodpi/icone.png"), overwrite = true)
        manifestPlaceholders["appIcon"] = if (icone.exists()) "@drawable/icone" else "@android:drawable/sym_def_app_icon"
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
