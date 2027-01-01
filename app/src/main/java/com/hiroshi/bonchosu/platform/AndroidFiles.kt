package com.hiroshi.bonchosu.platform

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Files picked through Android's file picker, addressed by their content Uri. */
class AndroidFiles(private val context: Context) : FileAccess {
    override suspend fun read(file: FileRef, maxBytes: Int): ByteArray? = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(Uri.parse(file.uri))?.use { it.readAtMost(maxBytes) }
    }

    override suspend fun write(file: FileRef, bytes: ByteArray): Unit = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(Uri.parse(file.uri), "wt")?.use { it.write(bytes) } ?: error("can't write file")
    }

    private fun InputStream.readAtMost(limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        while (true) {
            val n = read(chunk)
            if (n < 0) return out.toByteArray()
            if (out.size() + n > limit) return null
            out.write(chunk, 0, n)
        }
    }
}
