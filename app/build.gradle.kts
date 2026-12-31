plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "sa.drivescan.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "sa.drivescan.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 5
        versionName = "1.1.3"
    }

    signingConfigs {
        create("release") {
            val keystoreFile = file("drivescan-release.jks")
            if (keystoreFile.exists()) {
                storeFile = keystoreFile
                storePassword = "DriveScan2026!"
                keyAlias = "drivescan"
                keyPassword = "DriveScan2026!"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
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
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
}
