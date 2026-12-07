package dev.segually.websim.desktop

import me.friwi.jcefmaven.CefAppBuilder
import me.friwi.jcefmaven.EnumProgress
import org.cef.CefApp
import java.io.File

/** The one Chromium (JCEF) engine of the process, shared by the sign-in window and the project pages. Downloaded once into `~/.cache/websim-mobile/jcef`. */
object DesktopCef {
    @Volatile private var app: CefApp? = null

    @Synchronized
    fun app(progress: (String, Int) -> Unit = { _, _ -> }): CefApp {
        app?.let { return it }
        val cache = File(System.getenv("XDG_CACHE_HOME") ?: "${System.getProperty("user.home")}/.cache", "websim-mobile/jcef")
        val builder = CefAppBuilder()
        builder.setInstallDir(cache)
        builder.addJcefArgs("--no-sandbox")
        // WebGL: use the GPU even if Chromium's blocklist distrusts the driver, and fall back to software (SwiftShader) rather than
        // having no WebGL at all. `WEBSIM_CEF_ARGS` adds more switches (space separated) for diagnosing a machine.
        builder.addJcefArgs("--ignore-gpu-blocklist", "--enable-unsafe-swiftshader", "--enable-webgl")
        System.getenv("WEBSIM_CEF_ARGS")?.split(' ')?.filter { it.startsWith("--") }?.forEach { builder.addJcefArgs(it) }
        // A persistent HTTP cache: projects (their scripts, models, textures, audio) load from disk the second time.
        val http = File(cache.parentFile, "cef-cache").apply { mkdirs() }
        builder.cefSettings.cache_path = http.absolutePath
        builder.cefSettings.windowless_rendering_enabled = false
        // development aid: set WEBSIM_CEF_DEBUG_PORT to attach DevTools / Playwright to the embedded browser (off unless set)
        System.getenv("WEBSIM_CEF_DEBUG_PORT")?.toIntOrNull()?.let { builder.cefSettings.remote_debugging_port = it }
        builder.setProgressHandler { state, percent ->
            val text = when (state) {
                EnumProgress.LOCATING -> "Looking for the browser engine…"
                EnumProgress.DOWNLOADING -> "Downloading the browser engine (one time)…"
                EnumProgress.EXTRACTING -> "Unpacking the browser engine…"
                EnumProgress.INSTALL -> "Installing the browser engine…"
                EnumProgress.INITIALIZING -> "Starting the browser…"
                else -> "Starting the browser…"
            }
            progress(text, if (percent < 0f) -1 else percent.toInt())
        }
        return builder.build().also { app = it }
    }
}
