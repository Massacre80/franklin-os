plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.jio.franklin.ime"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.jio.franklin.ime"
        minSdk = 35
        targetSdk = 37
        versionCode = 4
        versionName = "1.3-m3e"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
}

dependencies {
    implementation(project(":core-ui"))
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation("androidx.savedstate:savedstate-ktx:1.3.0")
}
