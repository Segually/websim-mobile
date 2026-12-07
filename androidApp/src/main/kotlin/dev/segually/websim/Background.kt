package dev.segually.websim

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ServiceCompat
import dev.segually.websim.data.LiveEvent
import dev.segually.websim.data.LiveSocket
import dev.segually.websim.platform.BackgroundNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** Whether [MainActivity] is on screen; the service skips system notifications while it is. */
object AppVisibility { @Volatile var visible = false }

private const val CHANNEL_NOTES = "notifications"
private const val CHANNEL_KEEP = "background"
private const val PREFS = "websim_background"

/** The Settings switch: a foreground service that keeps the account socket open so notifications arrive with the app closed. */
class AndroidBackground(private val app: Context) : BackgroundNotifications {
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    override val label = "Notify me when the app is closed"
    override fun isEnabled(): Boolean = prefs.getBoolean("enabled", false)

    override fun setEnabled(on: Boolean) {
        if (!on) { prefs.edit().putBoolean("enabled", false).apply(); app.stopService(Intent(app, LiveNotificationService::class.java)); return }
        // Notification permission and the battery-optimisation exemption both need a screen to ask on.
        app.startActivity(Intent(app, BackgroundSetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun commitEnabled() { prefs.edit().putBoolean("enabled", true).apply(); startService(app) }

    companion object {
        fun startService(context: Context) {
            runCatching {
                val i = Intent(context, LiveNotificationService::class.java)
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
            }
        }
        fun resumeIfEnabled(context: Context) {
            if (context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", false)) startService(context)
        }
    }
}

/** Asks for notification permission (Android 13+) then the battery-optimisation exemption, then starts the service. */
class BackgroundSetupActivity : ComponentActivity() {
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { askBattery() }
    private val battery = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { finish(activate = true) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        else askBattery()
    }

    private fun askBattery() {
        val pm = getSystemService(PowerManager::class.java)
        if (pm.isIgnoringBatteryOptimizations(packageName)) return finish(activate = true)
        runCatching { battery.launch(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }.onFailure { finish(activate = true) }
    }

    private fun finish(activate: Boolean) {
        if (activate) ((application as WebsimApplication).background).commitEnabled()
        finish()
    }
}

class LiveNotificationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var live: LiveSocket? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_KEEP, "Background connection", NotificationManager.IMPORTANCE_MIN))
            nm.createNotificationChannel(NotificationChannel(CHANNEL_NOTES, "Notifications", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val keep = Notification.Builder(this).setSmallIcon(R.drawable.ic_stat_websim).setContentTitle("websim").setContentText("Listening for notifications").setOngoing(true).setContentIntent(open()).apply { if (Build.VERSION.SDK_INT >= 26) setChannelId(CHANNEL_KEEP) }.build()
        ServiceCompat.startForeground(this, 1, keep, if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        val auth = (application as WebsimApplication).auth
        live = LiveSocket(auth, scope).also { it.start(::onEvent) }
    }

    private fun open(): PendingIntent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun onEvent(e: LiveEvent) {
        if (e !is LiveEvent.Notification || AppVisibility.visible) return
        val text = e.body.ifBlank { e.title }.take(300)
        val n = Notification.Builder(this).setSmallIcon(R.drawable.ic_stat_websim).setContentTitle(e.title.ifBlank { "websim" }.take(120)).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(open()).apply { if (Build.VERSION.SDK_INT >= 26) setChannelId(CHANNEL_NOTES) }.build()
        runCatching { getSystemService(NotificationManager::class.java).notify(e.id.hashCode(), n) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() { live?.stop(); scope.cancel(); super.onDestroy() }
}

/** Restarts the service after a reboot when the switch is on. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { if (intent.action == Intent.ACTION_BOOT_COMPLETED) AndroidBackground.resumeIfEnabled(context) }
}
