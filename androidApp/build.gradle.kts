plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

android {
    namespace = "dev.segually.websim"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "dev.segually.websim"
        minSdk = 27
        targetSdk = 37
        versionCode = 3
        versionName = "0.3.0"
    }

    // Release signing comes from the environment (WEBSIM_KEYSTORE, WEBSIM_KEYSTORE_PASSWORD, WEBSIM_KEY_ALIAS); nothing is committed.
    val keystore = System.getenv("WEBSIM_KEYSTORE")
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("WEBSIM_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("WEBSIM_KEY_ALIAS") ?: "websim"
            keyPassword = System.getenv("WEBSIM_KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            vcsInfo.include = false
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    // No build-time metadata in the APK: no dependency blob, no VCS info, no debug/native symbol tables.
    dependenciesInfo { includeInApk = false; includeInBundle = false }
    packaging {
        resources.excludes += listOf("META-INF/*.version", "META-INF/androidx/**", "META-INF/native-image/**", "META-INF/com/android/build/gradle/**", "META-INF/maven/**", "META-INF/*.md", "META-INF/*.txt", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/AL2.0", "META-INF/LGPL2.1", "DebugProbesKt.bin", "kotlin-tooling-metadata.json", "**/*.kotlin_module", "**/*.kotlin_builtins", "**/*.kotlin_metadata")
    }
}

dependencies {
    implementation(projects.shared)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)
}
