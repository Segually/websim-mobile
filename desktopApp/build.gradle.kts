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
            // The sign-in window: Chromium (JCEF) in a Swing window; the engine itself is downloaded on first use.
            implementation("me.friwi:jcefmaven:132.3.1")
            // Video playback (JavaFX Media) is shown through a Swing panel.
            val fx = "21.0.5"
            val os = System.getProperty("os.name").lowercase()
            val fxPlatform = when {
                os.contains("win") -> "win"
                os.contains("mac") -> if (System.getProperty("os.arch") == "aarch64") "mac-aarch64" else "mac"
                else -> "linux"
            }
            implementation("org.openjfx:javafx-base:$fx:$fxPlatform")
            implementation("org.openjfx:javafx-graphics:$fx:$fxPlatform")
            implementation("org.openjfx:javafx-controls:$fx:$fxPlatform")
            implementation("org.openjfx:javafx-media:$fx:$fxPlatform")
            implementation("org.openjfx:javafx-swing:$fx:$fxPlatform")
        }
    }
}

compose.desktop {
    application {
        mainClass = "dev.segually.websim.desktop.MainKt"
        jvmArgs("--add-opens=java.desktop/sun.awt=ALL-UNNAMED", "--add-opens=java.desktop/java.awt.peer=ALL-UNNAMED")
        // The X11 toolkit package only exists on Linux.
        if (System.getProperty("os.name").lowercase().contains("linux")) jvmArgs("--add-opens=java.desktop/sun.awt.X11=ALL-UNNAMED")
        nativeDistributions {
            packageVersion = "0.3.0"
            // The jlink'd runtime only holds what Compose needs; JavaFX WebView (the sign-in window) also needs these.
            modules("jdk.unsupported", "jdk.unsupported.desktop", "jdk.jsobject", "jdk.xml.dom", "java.net.http", "java.sql", "java.naming")
            linux { iconFile.set(project.file("icons/websim.png")) }
            windows { iconFile.set(project.file("icons/websim.ico")) }
        }
    }
}
