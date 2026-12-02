@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.loopthread.ferocastclient.data.storage

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVarOf
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.plus
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.Foundation.NSUserDefaults
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecDuplicateItem
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

private const val SERVICE = "io.github.loopthread.ferocastclient.auth"
private const val LEGACY_DEFAULTS_KEY = "ferocast_token"

/** Keychain-backed bearer-token storage. The value is unavailable after a device restore. */
actual class TokenStorage : TokenStore {
    private val service: CFStringRef = SERVICE.encodeToByteArray().usePinned { pinned ->
        CFStringCreateWithCString(null, pinned.addressOf(0), kCFStringEncodingUTF8)
    } ?: error("Could not create Keychain service name")

    actual override fun getToken(): String? {
        // Migrate the old plaintext value once, then remove it even when it is blank.
        val legacy = NSUserDefaults.standardUserDefaults.stringForKey(LEGACY_DEFAULTS_KEY)
        if (legacy != null) {
            if (legacy.isNotBlank()) writeKeychain(legacy)
            NSUserDefaults.standardUserDefaults.removeObjectForKey(LEGACY_DEFAULTS_KEY)
        }
        return readKeychain()
    }

    actual override fun setToken(token: String?) {
        NSUserDefaults.standardUserDefaults.removeObjectForKey(LEGACY_DEFAULTS_KEY)
        if (token.isNullOrBlank()) {
            deleteKeychain()
            return
        }
        writeKeychain(token)
    }

    private fun writeKeychain(token: String) {
        val bytes = token.encodeToByteArray().toUByteArray()
        val data = bytes.usePinned { pinned ->
            CFDataCreate(null, pinned.addressOf(0), bytes.size.convert())
        } ?: error("Could not create Keychain data")
        try {
            val attributes = baseQuery()
            CFDictionarySetValue(attributes, kSecValueData, data)
            val status = try {
                SecItemAdd(attributes, null)
            } finally {
                CFRelease(attributes)
            }
            if (status == errSecDuplicateItem) {
                val query = baseQuery()
                val update = CFDictionaryCreateMutable(null, 2, null, null) ?: error("Could not create Keychain update")
                try {
                    CFDictionarySetValue(update, kSecValueData, data)
                    CFDictionarySetValue(update, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
                    checkStatus(SecItemUpdate(query, update), "update")
                } finally {
                    CFRelease(query)
                    CFRelease(update)
                }
            } else {
                checkStatus(status, "add")
            }
        } finally {
            CFRelease(data)
        }
    }

    private fun readKeychain(): String? {
        val query = baseQuery()
        try {
            CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)
            CFDictionarySetValue(query, kSecMatchLimit, kSecMatchLimitOne)
            memScoped {
                val result = alloc<CPointerVarOf<CFTypeRef>>()
                val status = SecItemCopyMatching(query, result.ptr)
                if (status == errSecItemNotFound) return null
                checkStatus(status, "read")
                val value = result.value ?: return null
                return try {
                    val data = value as CFDataRef
                    val bytes: CPointer<UByteVar>? = CFDataGetBytePtr(data)
                    val length = CFDataGetLength(data).toInt()
                    if (bytes == null || length == 0) null else ByteArray(length) { index ->
                        (bytes + index)!!.pointed.value.toByte()
                    }.decodeToString()
                } finally {
                    CFRelease(value)
                }
            }
        } finally {
            CFRelease(query)
        }
    }

    private fun deleteKeychain() {
        val query = baseQuery()
        try {
            val status = SecItemDelete(query)
            if (status != errSecSuccess && status != errSecItemNotFound) checkStatus(status, "delete")
        } finally {
            CFRelease(query)
        }
    }

    private fun baseQuery(): CFDictionaryRef = mutableQuery().apply {
        CFDictionarySetValue(this, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
    }

    private fun mutableQuery(): CFDictionaryRef =
        CFDictionaryCreateMutable(null, 4, null, null)?.apply {
            CFDictionarySetValue(this, kSecClass, kSecClassGenericPassword)
            CFDictionarySetValue(this, kSecAttrService, service)
        } ?: error("Could not create Keychain query")

    private fun checkStatus(status: Int, operation: String) {
        check(status == errSecSuccess) { "Keychain $operation failed (OSStatus $status)" }
    }

}
