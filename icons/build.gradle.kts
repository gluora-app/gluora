plugins {
    id("com.android.application")
}

android {
    namespace = "hu.gluora.icons"
    compileSdk = 35

    defaultConfig {
        applicationId = "hu.gluora.icons"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
    }

    // Same key as the main app (from GitHub Secrets), so later versions install over this one.
    val keyFile = file("../app/release.keystore")
    val hasKey = keyFile.exists() && System.getenv("SIGNING_STORE_PASSWORD") != null
    signingConfigs {
        if (hasKey) create("gluora") {
            storeFile = keyFile
            storePassword = System.getenv("SIGNING_STORE_PASSWORD")
            keyAlias = System.getenv("SIGNING_KEY_ALIAS")
            keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            if (hasKey) signingConfig = signingConfigs.getByName("gluora")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
