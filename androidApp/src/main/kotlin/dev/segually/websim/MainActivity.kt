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
        val picker = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri -> dev.segually.websim.platform.AndroidFilePicker.deliver(uri) }
        dev.segually.websim.platform.AndroidFilePicker.launcher = { picker.launch(arrayOf("image/*", "video/*", "application/mp4")) }
        setContent { App(auth) }
    }


    override fun onStart() {
        super.onStart()
        AppVisibility.visible = true
        auth.onForeground() // timers don't tick while the device sleeps; re-check expiry now
    }

    override fun onStop() {
        AppVisibility.visible = false
        super.onStop()
    }

}
