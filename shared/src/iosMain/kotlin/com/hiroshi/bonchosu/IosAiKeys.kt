@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.hiroshi.bonchosu

import com.hiroshi.bonchosu.data.settings.AiProvider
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
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleWhenUnlockedThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

private const val SERVICE = "com.hiroshi.bonchosu.ai"

/** AI keys in the iOS Keychain, readable only on this phone while it is unlocked. */
class IosAiKeys : AiKeys {
    override fun get(p: AiProvider): String? = withQuery(p) { query ->
        CFDictionaryAddValue(query, kSecReturnData, kCFBooleanTrue)
        CFDictionaryAddValue(query, kSecMatchLimit, kSecMatchLimitOne)
        memScoped {
            val result = alloc<CFTypeRefVar>()
            if (SecItemCopyMatching(query, result.ptr) != errSecSuccess) null
            else (CFBridgingRelease(result.value) as? NSData)?.toByteArray()?.decodeToString()
        }
    }

    override fun hasKey(p: AiProvider): Boolean = get(p) != null

    override fun set(p: AiProvider, apiKey: String) {
        clear(p)
        withQuery(p) { query ->
            val data = CFBridgingRetain(apiKey.encodeToByteArray().toNSData())
            CFDictionaryAddValue(query, kSecValueData, data)
            CFDictionaryAddValue(query, kSecAttrAccessible, kSecAttrAccessibleWhenUnlockedThisDeviceOnly)
            val status = SecItemAdd(query, null)
            CFRelease(data)
            check(status == errSecSuccess) { "Keychain error $status" }
        }
    }

    override fun clear(p: AiProvider) {
        withQuery(p) { SecItemDelete(it) }
    }

    /** Runs [block] with a query naming this provider's item. */
    private fun <T> withQuery(p: AiProvider, block: (CFMutableDictionaryRef) -> T): T {
        val query = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)!!
        val service = CFBridgingRetain(SERVICE)
        val account = CFBridgingRetain(p.name)
        CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionaryAddValue(query, kSecAttrService, service)
        CFDictionaryAddValue(query, kSecAttrAccount, account)
        return try {
            block(query)
        } finally {
            CFRelease(query)
            CFRelease(service)
            CFRelease(account)
        }
    }
}
