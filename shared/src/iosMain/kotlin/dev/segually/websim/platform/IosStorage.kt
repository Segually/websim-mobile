package dev.segually.websim.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecRandomDefault
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * Session and PKCE verifier in the Keychain (this device only, after first unlock, never in backups): the iOS counterpart of the
 * Android Keystore store. Anything that can't be read back is treated as absent.
 */
@OptIn(ExperimentalForeignApi::class)
class KeychainSessionStore : SessionStore {
    override fun loadSession(): String? = read(KEY_SESSION)
    override fun saveSession(json: String) = write(KEY_SESSION, json)
    override fun clearSession() = delete(KEY_SESSION)
    override fun loadPkceVerifier(): String? = read(KEY_PKCE)
    override fun savePkceVerifier(verifier: String?) { if (verifier == null) delete(KEY_PKCE) else write(KEY_PKCE, verifier) }

    /** Builds the query CFDictionary (service + account + [extra]), runs [block] with it and releases everything. */
    private fun <T> withQuery(account: String, extra: List<Pair<CFTypeRef?, CFTypeRef?>>, block: (CFMutableDictionaryRef?) -> T): T {
        val dict = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        val accountRef = CFBridgingRetain(account)
        val serviceRef = CFBridgingRetain(SERVICE)
        CFDictionaryAddValue(dict, kSecClass, kSecClassGenericPassword)
        CFDictionaryAddValue(dict, kSecAttrService, serviceRef)
        CFDictionaryAddValue(dict, kSecAttrAccount, accountRef)
        for ((k, v) in extra) CFDictionaryAddValue(dict, k, v)
        try { return block(dict) } finally {
            CFRelease(accountRef)
            CFRelease(serviceRef)
            CFRelease(dict)
        }
    }

    private fun read(account: String): String? = memScoped {
        withQuery(account, listOf(kSecReturnData to kCFBooleanTrue, kSecMatchLimit to kSecMatchLimitOne)) { query ->
            val result = alloc<CFTypeRefVar>()
            if (SecItemCopyMatching(query, result.ptr) != errSecSuccess) return@withQuery null
            val data = CFBridgingRelease(result.value) as? NSData ?: return@withQuery null
            data.toByteArray().decodeToString()
        }
    }

    private fun write(account: String, plain: String) {
        delete(account)
        val data = plain.encodeToByteArray().toNSData()
        val dataRef = CFBridgingRetain(data)
        try {
            withQuery(account, listOf(kSecValueData to dataRef, kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)) { query ->
                SecItemAdd(query, null)
            }
        } finally { CFRelease(dataRef) }
    }

    private fun delete(account: String) {
        withQuery(account, emptyList()) { query -> SecItemDelete(query) }
    }

    private companion object {
        const val SERVICE = "dev.segually.websim"
        const val KEY_SESSION = "session"
        const val KEY_PKCE = "pkce"
    }
}

/** Non-secret settings in UserDefaults. */
class UserDefaultsPreferences : Preferences {
    private val defaults = NSUserDefaults.standardUserDefaults
    override fun get(key: String): String? = defaults.stringForKey("ws.$key")
    override fun put(key: String, value: String) { defaults.setObject(value, forKey = "ws.$key") }
}

@OptIn(ExperimentalForeignApi::class)
internal fun secureRandomBytes(size: Int): ByteArray {
    val out = ByteArray(size)
    if (size > 0) out.usePinned { SecRandomCopyBytes(kSecRandomDefault, size.convert(), it.addressOf(0)) }
    return out
}

@OptIn(ExperimentalForeignApi::class)
internal fun sha256Bytes(input: ByteArray): ByteArray {
    val digest = ByteArray(CC_SHA256_DIGEST_LENGTH)
    digest.usePinned { out ->
        if (input.isEmpty()) CC_SHA256(null, 0.convert(), out.addressOf(0).reinterpret())
        else input.usePinned { inp -> CC_SHA256(inp.addressOf(0), input.size.convert(), out.addressOf(0).reinterpret()) }
    }
    return digest
}

/** Files in the app's Caches folder (the system may reclaim it), oldest-touched removed once the folder passes [maxBytes]. */
@OptIn(ExperimentalForeignApi::class)
class IosBlobCache(private val maxBytes: Long = 256L * 1024 * 1024) : BlobCache {
    private val fm = NSFileManager.defaultManager
    private val dir: String = run {
        val base = (NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).firstOrNull() as? String) ?: "/tmp"
        "$base/images".also { fm.createDirectoryAtPath(it, withIntermediateDirectories = true, attributes = null, error = null) }
    }
    private var written = 0L

    override fun get(key: String): ByteArray? {
        val path = "$dir/$key"
        val data = NSData.dataWithContentsOfFile(path) ?: return null
        fm.setAttributes(mapOf(NSFileModificationDate to NSDate()), ofItemAtPath = path, error = null)
        return data.toByteArray()
    }

    override fun put(key: String, bytes: ByteArray) {
        bytes.toNSData().writeToFile("$dir/$key", atomically = true)
        written += bytes.size
        if (written > 8L * 1024 * 1024) { written = 0; trim() }
    }

    private fun trim() {
        val names = fm.contentsOfDirectoryAtPath(dir, error = null)?.mapNotNull { it as? String } ?: return
        class Entry(val path: String, val size: Long, val touched: Double)
        val entries = names.mapNotNull { n ->
            val attrs = fm.attributesOfItemAtPath("$dir/$n", error = null) ?: return@mapNotNull null
            Entry("$dir/$n", (attrs[NSFileSize] as? NSNumber)?.longLongValue ?: 0L, (attrs[NSFileModificationDate] as? NSDate)?.timeIntervalSinceReferenceDate ?: 0.0)
        }
        var total = entries.sumOf { it.size }
        if (total <= maxBytes) return
        for (e in entries.sortedBy { it.touched }) {
            if (total <= maxBytes * 3 / 4) break
            total -= e.size
            fm.removeItemAtPath(e.path, error = null)
        }
    }
}
