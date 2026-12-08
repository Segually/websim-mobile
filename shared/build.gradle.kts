plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    android {
        namespace = "dev.segually.websim.shared"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 27
        androidResources { enable = true }
    }

    jvm("desktop")
    // iOS: a static framework that the Xcode project in iosApp/ links (see iosApp/project.yml).
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "WebsimShared"
            isStatic = true
        }
    }

    // Future targets (iOS, ...) get added here.

    sourceSets {
        commonMain.dependencies {
            // Custom UI only: no Material. Compose primitives + the same building blocks the
            // site uses: Lucide icons and Radix-style unstyled primitives (Compose Unstyled).
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.compose.backhandler)
            implementation(libs.compose.resources)
            implementation(libs.composables.core)
            implementation(libs.lucide)

            api(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)
            api(libs.ktor.client.core)
            api(libs.ktor.client.websockets)
        }
        val desktopMain by getting
        desktopMain.dependencies {
            implementation(libs.ktor.client.cio)
            implementation(libs.kotlinx.coroutines.swing)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            implementation(libs.kotlinx.coroutines.android)
            implementation(libs.androidx.media3.exoplayer)
        }
    }
}

compose.resources {
    packageOfResClass = "dev.segually.websim.resources"
    generateResClass = always
}
