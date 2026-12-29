plugins {
    id("com.android.application") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.0.21"
}

android {
    namespace = "com.soultechnologies.soulseen"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.soultechnologies.soulseen"
        // His phone: Redmi Note 7, Android 10 (API 29).
        minSdk = 26
        // 29 on purpose: on Android 10 it keeps legacy storage, which is the only
        // way to read WhatsApp's .Statuses folder there without root.
        targetSdk = 29
        versionCode = 12
        versionName = "1.2.6"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
        }
        debug {
            applicationIdSuffix = ".debug"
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
        buildConfig = true
    }
    lint {
        abortOnError = false
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

// No AndroidX, no third-party libraries: the app uses the platform only.
dependencies {
    testImplementation("junit:junit:4.13.2")
}
