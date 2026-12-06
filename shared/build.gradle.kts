plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    android {
        namespace = "dev.segually.websim.shared"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 27
    }

    // Future targets (iOS, desktop, ...) get added here.

    sourceSets {
        commonMain.dependencies {
            // Custom UI only: no Material. Foundation + UI primitives.
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
        }
    }
}
