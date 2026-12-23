plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.infesto.raindrop"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.infesto.raindrop"
        minSdk = 30
        targetSdk = 37
        versionCode = 2
        versionName = "0.1"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                // Size: the default rules keep every view's getters and setters, among others. None are
                // needed: nothing uses reflection, and the manifest's classes are kept anyway
                keepRules { includeDefault = false }
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles("proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    // Size: the app is English-only, so drop the libraries' translations
    androidResources {
        @Suppress("UnstableApiUsage")
        localeFilters += "en"
    }
    // Size: Kotlin/version metadata isn't needed at runtime (no kotlin-reflect), nor are
    // the libraries' duplicated license texts
    packaging {
        resources.excludes += setOf(
            "/META-INF/*.version", "/META-INF/androidx/**", "/kotlin/**", "DebugProbesKt.bin"
        )
        // Size: store classes.dex uncompressed so ART maps it straight from the APK. Compressed,
        // ART extracts a full copy into the .vdex at install, which costs more on disk than the
        // APK saves
        dex.useLegacyPackaging = false
    }
    // Size: don't embed the (Play-only) dependency report
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

// No dependencies: the UI uses only framework views. No baseline profile either: measured
// 2026-12-09, it no longer made startup or scrolling faster, and without it R8 shrinks the code
// further (~116 KB less installed).
