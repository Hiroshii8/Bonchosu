package com.hiroshi.bonchosu.excel

// The little of the zip format an .xlsx needs: stored or deflated parts, no encryption.
// Compression itself is the platform's zlib (see Deflate.*).

/** Raw deflate (no zlib header). */
internal expect fun deflateRaw(data: ByteArray): ByteArray

/** Undoes [deflateRaw]. Throws [XlsxFormatException] on broken input or past [maxSize] bytes (zip bombs). */
internal expect fun inflateRaw(data: ByteArray, maxSize: Long): ByteArray

internal object Zip {
    private const val LOCAL = 0x04034b50L
    private const val CENTRAL = 0x02014b50L
    private const val END = 0x06054b50L
    private const val STORED = 0
    private const val DEFLATED = 8
    private const val UTF8_NAMES = 0x0800
    /** 1980-01-01, the earliest date the format can hold: the same input always gives the same file. */
    private const val DOS_DATE = 0x21

    fun write(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = Bytes()
        val directory = Bytes()
        for ((name, data) in entries) {
            val nameBytes = name.encodeToByteArray()
            val packed = deflateRaw(data)
            val offset = out.size
            // Version, flags, method, time, date, CRC, sizes and name length: the same in both headers.
            fun common(to: Bytes) {
                to.u16(20); to.u16(UTF8_NAMES); to.u16(DEFLATED); to.u16(0); to.u16(DOS_DATE)
                to.u32(crc32(data)); to.u32(packed.size.toLong()); to.u32(data.size.toLong()); to.u16(nameBytes.size); to.u16(0)
            }
            out.u32(LOCAL); common(out); out.add(nameBytes); out.add(packed)
            directory.u32(CENTRAL); directory.u16(20); common(directory)
            directory.u16(0); directory.u16(0); directory.u16(0); directory.u32(0); directory.u32(offset.toLong())
            directory.add(nameBytes)
        }
        val start = out.size
        val dir = directory.toByteArray()
        out.add(dir)
        out.u32(END); out.u16(0); out.u16(0); out.u16(entries.size); out.u16(entries.size)
        out.u32(dir.size.toLong()); out.u32(start.toLong()); out.u16(0)
        return out.toByteArray()
    }

    /** The parts [wanted] names, unpacked. Null when this isn't a zip file. */
    fun read(zip: ByteArray, maxPartSize: Long, wanted: (String) -> Boolean): Map<String, ByteArray>? {
        // The directory is at the end, followed only by an optional comment of at most 64 KB.
        val end = (zip.size - 22 downTo maxOf(0, zip.size - 22 - 0xFFFF)).firstOrNull { u32(zip, it) == END } ?: return null
        val count = u16(zip, end + 10)
        var at = u32(zip, end + 16).toInt()
        val parts = HashMap<String, ByteArray>()
        var total = 0L
        try {
            repeat(count) {
                if (u32(zip, at) != CENTRAL) throw XlsxFormatException("broken file")
                val method = u16(zip, at + 10)
                val packedSize = u32(zip, at + 20).toInt()
                val nameLength = u16(zip, at + 28)
                val local = u32(zip, at + 42).toInt()
                val name = zip.decodeToString(at + 46, at + 46 + nameLength).removePrefix("/")
                at += 46 + nameLength + u16(zip, at + 30) + u16(zip, at + 32)
                if (name.endsWith("/") || !wanted(name)) return@repeat
                // The local header has its own name and extra lengths.
                val data = local + 30 + u16(zip, local + 26) + u16(zip, local + 28)
                val packed = zip.copyOfRange(data, data + packedSize)
                val part = when (method) {
                    STORED -> packed
                    DEFLATED -> inflateRaw(packed, maxPartSize)
                    else -> throw XlsxFormatException("unsupported compression")
                }
                total += part.size
                if (part.size > maxPartSize || total > maxPartSize * 4) throw XlsxFormatException("file too large")
                parts[name] = part
            }
        } catch (e: IndexOutOfBoundsException) {
            throw XlsxFormatException("broken file")
        } catch (e: IllegalArgumentException) {
            throw XlsxFormatException("broken file")
        }
        return parts
    }

    private val CRC_TABLE = IntArray(256) { n ->
        var c = n
        repeat(8) { c = if (c and 1 != 0) 0xEDB88320.toInt() xor (c ushr 1) else c ushr 1 }
        c
    }

    fun crc32(data: ByteArray): Long {
        var c = -1
        for (b in data) c = CRC_TABLE[(c xor b.toInt()) and 0xFF] xor (c ushr 8)
        return c.inv().toLong() and 0xFFFFFFFFL
    }

    private fun u16(b: ByteArray, at: Int): Int = (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)

    private fun u32(b: ByteArray, at: Int): Long = u16(b, at).toLong() or (u16(b, at + 2).toLong() shl 16)

    /** A growing little-endian buffer. */
    private class Bytes {
        private var buf = ByteArray(4096)
        var size = 0
            private set

        fun add(bytes: ByteArray) {
            if (size + bytes.size > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, size + bytes.size))
            bytes.copyInto(buf, size)
            size += bytes.size
        }

        fun u16(v: Int) = add(byteArrayOf(v.toByte(), (v shr 8).toByte()))
        fun u32(v: Long) { u16((v and 0xFFFF).toInt()); u16(((v shr 16) and 0xFFFF).toInt()) }
        fun toByteArray() = buf.copyOf(size)
    }
}
