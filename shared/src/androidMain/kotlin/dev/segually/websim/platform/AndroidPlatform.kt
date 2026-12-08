package dev.segually.websim.platform

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class AndroidPlatform(context: Context, override val browser: ExternalBrowser, override val background: BackgroundNotifications? = null) : PlatformServices {
    private val app = context.applicationContext
    private val random = SecureRandom()

    override val sessionStore: SessionStore = EncryptedSessionStore(app)

    override fun randomBytes(size: Int): ByteArray = ByteArray(size).also(random::nextBytes)
    override fun sha256(input: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(input)

    override fun pickMedia(onPicked: (PickedFile?) -> Unit) = AndroidFilePicker.pick(app, onPicked = onPicked)
    override fun pickFile(onPicked: (PickedFile?) -> Unit) = AndroidFilePicker.pick(app, arrayOf("*/*"), onPicked)
    override val blobCache: BlobCache = FileBlobCache(java.io.File(app.cacheDir, "images"))
    override val preferences: Preferences = object : Preferences {
        private val prefs = app.getSharedPreferences("websim_prefs", Context.MODE_PRIVATE)
        override fun get(key: String): String? = prefs.getString(key, null)
        override fun put(key: String, value: String) { prefs.edit().putString(key, value).apply() }
    }
    override val videoSurface: VideoSurface = AndroidVideoSurface
    override val projectRuntime: ProjectRuntime = AndroidProjectRuntime(app)
    override fun download(url: String, fileName: String) {
        runCatching {
            val dm = app.getSystemService(Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
            dm.enqueue(android.app.DownloadManager.Request(android.net.Uri.parse(url)).setTitle(fileName).setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, fileName))
        }
    }

    override fun saveFile(bytes: ByteArray, fileName: String, mime: String): Boolean = runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(android.provider.MediaStore.Downloads.MIME_TYPE, mime)
                put(android.provider.MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = app.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
            app.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return@runCatching false
            true
        } else {
            val dir = app.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS) ?: return@runCatching false
            java.io.File(dir, fileName).writeBytes(bytes)
            true
        }
    }.getOrDefault(false)

    private var player: android.media.MediaPlayer? = null
    override fun playSound(url: String) {
        runCatching {
            player?.release()
            player = android.media.MediaPlayer().apply {
                setDataSource(url)
                setOnPreparedListener { it.start() }
                setOnCompletionListener { it.release(); if (player === it) player = null }
                setOnErrorListener { mp, _, _ -> mp.release(); if (player === mp) player = null; true }
                prepareAsync()
            }
        }
    }
}

/**
 * Session and PKCE verifier in SharedPreferences, sealed with an AES-GCM key that lives in the
 * Android Keystore (never exported, never backed up). Anything that fails to decrypt is dropped.
 */
class EncryptedSessionStore(context: Context) : SessionStore {
    private val prefs = context.getSharedPreferences("websim_auth", Context.MODE_PRIVATE)

    override fun loadSession(): String? = read(KEY_SESSION)
    override fun saveSession(json: String) = write(KEY_SESSION, json)
    override fun clearSession() { prefs.edit().remove(KEY_SESSION).apply() }
    override fun loadPkceVerifier(): String? = read(KEY_PKCE)
    override fun savePkceVerifier(verifier: String?) {
        if (verifier == null) prefs.edit().remove(KEY_PKCE).apply() else write(KEY_PKCE, verifier)
    }

    private fun write(key: String, plain: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        val blob = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(key, Base64.encodeToString(blob, Base64.NO_WRAP)).apply()
    }

    private fun read(key: String): String? {
        val encoded = prefs.getString(key, null) ?: return null
        return try {
            val blob = Base64.decode(encoded, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, blob, 0, IV_SIZE))
            }
            String(cipher.doFinal(blob, IV_SIZE, blob.size - IV_SIZE), Charsets.UTF_8)
        } catch (_: Exception) {
            prefs.edit().remove(key).apply()
            null
        }
    }

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val ALIAS = "websim_session_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val KEY_SESSION = "session"
        const val KEY_PKCE = "pkce_verifier"
    }
}
