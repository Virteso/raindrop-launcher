plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "com.infesto.raindrop"
    compileSdk {
        // 37.1: required by the Compose BOM in use
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.infesto.raindrop"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            optimization {
                enable = true
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt")
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }

    // Size: the app is English-only, so drop the libraries' translations
    androidResources {
        localeFilters += "en"
    }
    // Size: Kotlin/version metadata isn't needed at runtime (no kotlin-reflect), nor are
    // the libraries' duplicated license texts
    packaging {
        resources.excludes += setOf(
            "/META-INF/*.version", "/META-INF/androidx/**", "/kotlin/**", "DebugProbesKt.bin"
        )
    }
    // Size: don't embed the (Play-only) dependency report
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

// The baseline profile plugin's profiling build (a copy of release) must keep the real class names,
// or the profile won't match the release build. The plugin only turns off isMinifyEnabled, not the
// optimization block. Runs after the plugin has created the build type.
androidComponents {
    finalizeDsl { android ->
        android.buildTypes.findByName("nonMinifiedRelease")?.apply {
            optimization { enable = false }
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.compose.icons.core)
    implementation(libs.androidx.lifecycle.runtime.compose)
    // Applies the baseline profile on sideloaded installs too (Play does it itself)
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))
}
