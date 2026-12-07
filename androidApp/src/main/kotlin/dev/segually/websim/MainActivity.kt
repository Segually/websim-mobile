package dev.segually.websim

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    private val auth get() = (application as WebsimApplication).auth

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { App(auth) }
    }


    override fun onStart() {
        super.onStart()
        auth.onForeground() // timers don't tick while the device sleeps; re-check expiry now
    }

}
