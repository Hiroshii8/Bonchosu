package com.hiroshi.bonchosu.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Base64
import com.hiroshi.bonchosu.PhotoReader
import com.hiroshi.bonchosu.ai.AiImage
import com.hiroshi.bonchosu.core.Periods
import com.hiroshi.bonchosu.statement.OcrReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import java.io.ByteArrayOutputStream

class AndroidPhotoReader(private val context: Context, private val ocr: OcrReader) : PhotoReader {
    override suspend fun readText(file: FileRef): List<String> = withContext(Dispatchers.IO) { ocr.readImage(Uri.parse(file.uri)) }

    override suspend fun image(file: FileRef): AiImage = withContext(Dispatchers.IO) { jpeg(Uri.parse(file.uri)) }

    override suspend fun dateTaken(file: FileRef): LocalDate? = withContext(Dispatchers.IO) {
        val takenMs = runCatching {
            context.contentResolver.query(Uri.parse(file.uri), arrayOf(MediaStore.MediaColumns.DATE_TAKEN), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null
            }
        }.getOrNull()
        takenMs?.takeIf { it > 0 }?.let { Periods.toDate(it) }
    }

    /**
     * The photo, upright and at most [MAX_SIDE] px on its longest side, as JPEG. Smaller photos read just as well,
     * upload faster and cost fewer tokens.
     */
    private fun jpeg(uri: Uri): AiImage {
        val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder applies the camera's rotation, so the AI sees the receipt the right way up.
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val (w, h) = info.size.width to info.size.height
                val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(w, h))
                decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: error("can't open photo")
            val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height))
            if (scale < 1f) Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt(), (decoded.height * scale).toInt(), true) else decoded
        }
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return AiImage(Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
    }

    private companion object {
        /** Claude reads images best up to about this size; larger ones are scaled down by the API anyway. */
        const val MAX_SIDE = 1568
    }
}
