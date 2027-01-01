@file:OptIn(ExperimentalForeignApi::class)

package com.hiroshi.bonchosu.excel

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import platform.posix.memset
import platform.zlib.MAX_WBITS
import platform.zlib.Z_BUF_ERROR
import platform.zlib.Z_DEFAULT_COMPRESSION
import platform.zlib.Z_DEFAULT_STRATEGY
import platform.zlib.Z_DEFLATED
import platform.zlib.Z_FINISH
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.deflate
import platform.zlib.deflateEnd
import platform.zlib.deflateInit2
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2
import platform.zlib.z_stream

private const val CHUNK = 16 * 1024

internal actual fun deflateRaw(data: ByteArray): ByteArray = memScoped {
    val stream = alloc<z_stream>()
    memset(stream.ptr, 0, sizeOf<z_stream>().convert())
    check(deflateInit2(stream.ptr, Z_DEFAULT_COMPRESSION, Z_DEFLATED, -MAX_WBITS, 8, Z_DEFAULT_STRATEGY) == Z_OK)
    try {
        // Pinned arrays must not be empty; avail_in says how much of it is real.
        val input = if (data.isEmpty()) ByteArray(1) else data
        val chunks = ArrayList<ByteArray>()
        val chunk = ByteArray(CHUNK)
        input.usePinned { src ->
            chunk.usePinned { dst ->
                stream.next_in = src.addressOf(0).reinterpret()
                stream.avail_in = data.size.convert()
                do {
                    stream.next_out = dst.addressOf(0).reinterpret()
                    stream.avail_out = CHUNK.convert()
                    val result = deflate(stream.ptr, Z_FINISH)
                    check(result == Z_OK || result == Z_STREAM_END || result == Z_BUF_ERROR)
                    chunks.add(chunk.copyOf(CHUNK - stream.avail_out.toInt()))
                } while (result != Z_STREAM_END)
            }
        }
        join(chunks)
    } finally {
        deflateEnd(stream.ptr)
    }
}

internal actual fun inflateRaw(data: ByteArray, maxSize: Long): ByteArray = memScoped {
    if (data.isEmpty()) throw XlsxFormatException("broken file")
    val stream = alloc<z_stream>()
    memset(stream.ptr, 0, sizeOf<z_stream>().convert())
    check(inflateInit2(stream.ptr, -MAX_WBITS) == Z_OK)
    try {
        val chunks = ArrayList<ByteArray>()
        val chunk = ByteArray(CHUNK)
        var total = 0L
        data.usePinned { src ->
            chunk.usePinned { dst ->
                stream.next_in = src.addressOf(0).reinterpret()
                stream.avail_in = data.size.convert()
                do {
                    stream.next_out = dst.addressOf(0).reinterpret()
                    stream.avail_out = CHUNK.convert()
                    val result = inflate(stream.ptr, Z_NO_FLUSH)
                    val n = CHUNK - stream.avail_out.toInt()
                    if (result != Z_OK && result != Z_STREAM_END) throw XlsxFormatException("broken file")
                    total += n
                    if (total > maxSize) throw XlsxFormatException("file too large")
                    chunks.add(chunk.copyOf(n))
                } while (result != Z_STREAM_END)
            }
        }
        join(chunks)
    } finally {
        inflateEnd(stream.ptr)
    }
}

private fun join(chunks: List<ByteArray>): ByteArray {
    val out = ByteArray(chunks.sumOf { it.size })
    var at = 0
    for (c in chunks) { c.copyInto(out, at); at += c.size }
    return out
}
