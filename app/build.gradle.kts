plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "hu.gluko.teszt"
    compileSdk = 35

    defaultConfig {
        applicationId = "hu.gluko.teszt"
        minSdk = 26
        targetSdk = 35
        versionCode = 43
        versionName = "1.3.1"
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++20"
            }
        }
    }

    // Official builds are signed with the project's key, which is kept in GitHub Secrets (never in the repository),
    // so every release installs over the previous one. Without the key (e.g. a fork) the normal debug key is used.
    val keyFile = file("release.keystore")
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

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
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
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    // QR codes: drawing them and the camera scanner.
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
}
