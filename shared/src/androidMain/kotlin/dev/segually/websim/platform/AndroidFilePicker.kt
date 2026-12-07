package dev.segually.websim.platform

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns

/** The foreground activity registers [launcher]; [AndroidPlatform.pickMedia] goes through it and reads the chosen document. */
object AndroidFilePicker {
    var launcher: ((Array<String>) -> Unit)? = null
    val mediaTypes = arrayOf("image/*", "video/*", "application/mp4")
    private var pending: ((PickedFile?) -> Unit)? = null
    private var context: Context? = null

    fun pick(context: Context, types: Array<String> = mediaTypes, onPicked: (PickedFile?) -> Unit) {
        this.context = context
        val l = launcher
        if (l == null) { onPicked(null); return }
        pending = onPicked
        l(types)
    }

    fun deliver(uri: Uri?) {
        val cb = pending ?: return
        pending = null
        val ctx = context
        if (uri == null || ctx == null) { cb(null); return }
        Thread {
            val r = runCatching {
                val mime = ctx.contentResolver.getType(uri) ?: "application/octet-stream"
                val name = ctx.contentResolver.query(uri, null, null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null } ?: "attachment"
                PickedFile(name, mime, ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
            }.getOrNull()
            cb(r)
        }.start()
    }
}
