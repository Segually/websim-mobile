package dev.segually.websim

import android.app.Application
import dev.segually.websim.auth.AuthManager
import dev.segually.websim.platform.AndroidPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class WebsimApplication : Application() {
    lateinit var auth: AuthManager
        private set
    lateinit var background: AndroidBackground
        private set

    override fun onCreate() {
        super.onCreate()
        background = AndroidBackground(this)
        auth = AuthManager(AndroidPlatform(this, WebLoginLauncher(this), background), CoroutineScope(SupervisorJob() + Dispatchers.Default))
        AndroidBackground.resumeIfEnabled(this)
        auth.start() // restores the stored session and refreshes it if needed
    }
}
