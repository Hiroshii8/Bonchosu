package com.hiroshi.bonchosu.excel

import java.io.ByteArrayOutputStream
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater

internal actual fun deflateRaw(data: ByteArray): ByteArray {
    val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
    try {
        deflater.setInput(data)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        while (!deflater.finished()) out.write(chunk, 0, deflater.deflate(chunk))
        return out.toByteArray()
    } finally {
        deflater.end()
    }
}

internal actual fun inflateRaw(data: ByteArray, maxSize: Long): ByteArray {
    val inflater = Inflater(true)
    try {
        // zlib may want one byte past the end of raw deflate data.
        inflater.setInput(data.copyOf(data.size + 1))
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        while (!inflater.finished()) {
            val n = inflater.inflate(chunk)
            if (n == 0 && !inflater.finished()) throw XlsxFormatException("broken file")
            out.write(chunk, 0, n)
            if (out.size() > maxSize) throw XlsxFormatException("file too large")
        }
        return out.toByteArray()
    } catch (e: DataFormatException) {
        throw XlsxFormatException("broken file: ${e.message}")
    } finally {
        inflater.end()
    }
}
