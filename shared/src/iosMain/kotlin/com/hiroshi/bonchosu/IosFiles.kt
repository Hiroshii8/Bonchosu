@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.hiroshi.bonchosu

import com.hiroshi.bonchosu.platform.FileAccess
import com.hiroshi.bonchosu.platform.FileRef
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.writeToURL
import platform.posix.memcpy

internal fun ByteArray.toNSData(): NSData = memScoped { NSData.create(bytes = allocArrayOf(this@toNSData), length = size.toULong()) }

internal fun NSData.toByteArray(): ByteArray = ByteArray(length.toInt()).also { out ->
    if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
}

/** Writes [bytes] to a temporary file called [name], ready to be shared. */
internal fun temporaryFile(name: String, bytes: ByteArray): NSURL {
    val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + name)
    check(bytes.toNSData().writeToURL(url, atomically = true)) { "can't write file" }
    return url
}

/** A file that doesn't exist yet: writing it opens the share sheet, which has "Save to Files". */
internal const val EXPORT = "export:"

class IosFiles : FileAccess {
    override suspend fun read(file: FileRef, maxBytes: Int): ByteArray? = withContext(Dispatchers.Default) {
        val url = NSURL.URLWithString(file.uri) ?: return@withContext null
        val data = NSData.dataWithContentsOfURL(url) ?: return@withContext null
        if (data.length > maxBytes.toULong()) null else data.toByteArray()
    }

    override suspend fun write(file: FileRef, bytes: ByteArray) {
        require(file.uri.startsWith(EXPORT)) { "can only write exports" }
        val url = withContext(Dispatchers.Default) { temporaryFile(file.uri.removePrefix(EXPORT), bytes) }
        withContext(Dispatchers.Main) { present(shareSheet(listOf(url))) }
    }
}
