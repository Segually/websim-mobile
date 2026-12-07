plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    jvm()
    sourceSets {
        jvmMain.dependencies {
            implementation(projects.shared)
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutines.swing)
            implementation(libs.ktor.client.cio)
            // The sign-in window: a WebKit view (JavaFX WebView) hosted in a Swing window.
            val fx = "21.0.5"
            implementation("org.openjfx:javafx-base:$fx:linux")
            implementation("org.openjfx:javafx-graphics:$fx:linux")
            implementation("org.openjfx:javafx-controls:$fx:linux")
            implementation("org.openjfx:javafx-web:$fx:linux")
            implementation("org.openjfx:javafx-media:$fx:linux")
            implementation("org.openjfx:javafx-swing:$fx:linux")
        }
    }
}

compose.desktop {
    application {
        mainClass = "dev.segually.websim.desktop.MainKt"
    }
}
