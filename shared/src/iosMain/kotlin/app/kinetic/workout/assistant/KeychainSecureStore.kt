package app.kinetic.workout.assistant

import app.kinetic.workout.assistant.settings.SecureStore
import app.kinetic.workout.core.logging.Logger
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

private const val TAG = "AssistantStore"
private const val SERVICE = "app.kinetic.workout.assistant"
private const val ACCOUNT = "settings"

/** Assistant settings as one generic-password Keychain item, readable after first unlock and never synced or migrated. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class KeychainSecureStore(private val logger: Logger) : SecureStore {
    // Retained for the lifetime of this singleton; the query dictionaries do not retain their values.
    private val service: CFTypeRef? = CFBridgingRetain(SERVICE)
    private val account: CFTypeRef? = CFBridgingRetain(ACCOUNT)

    private val itemQuery: List<Pair<CFStringRef?, CFTypeRef?>>
        get() = listOf(kSecClass to kSecClassGenericPassword, kSecAttrService to service, kSecAttrAccount to account)

    override fun read(): String? = memScoped {
        val result = alloc<CFTypeRefVar>()
        val status = withDictionary(itemQuery + listOf(kSecReturnData to kCFBooleanTrue, kSecMatchLimit to kSecMatchLimitOne)) {
            SecItemCopyMatching(it, result.ptr)
        }
        when (status) {
            errSecSuccess -> (CFBridgingRelease(result.value) as? NSData)?.let { NSString.create(data = it, encoding = NSUTF8StringEncoding)?.toString() }
            errSecItemNotFound -> null
            else -> {
                logger.w(TAG, "Could not read assistant settings (OSStatus $status)")
                null
            }
        }
    }

    override fun write(value: String) {
        val data = (value as NSString).dataUsingEncoding(NSUTF8StringEncoding) ?: return
        val dataRef = CFBridgingRetain(data)
        try {
            var status = withDictionary(itemQuery) { query ->
                withDictionary(listOf(kSecValueData to dataRef)) { attributes -> SecItemUpdate(query, attributes) }
            }
            if (status == errSecItemNotFound) {
                status = withDictionary(itemQuery + listOf(kSecValueData to dataRef, kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)) {
                    SecItemAdd(it, null)
                }
            }
            if (status != errSecSuccess) logger.e(TAG, "Could not save assistant settings (OSStatus $status)")
        } finally {
            CFBridgingRelease(dataRef)
        }
    }

    private inline fun <T> withDictionary(pairs: List<Pair<CFStringRef?, CFTypeRef?>>, block: (CFMutableDictionaryRef?) -> T): T {
        val dictionary = CFDictionaryCreateMutable(null, 0, null, null)
        pairs.forEach { (key, value) -> CFDictionaryAddValue(dictionary, key, value) }
        try {
            return block(dictionary)
        } finally {
            CFRelease(dictionary)
        }
    }
}
