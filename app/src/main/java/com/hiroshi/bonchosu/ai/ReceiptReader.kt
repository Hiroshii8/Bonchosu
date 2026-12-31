package com.hiroshi.bonchosu.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import com.hiroshi.bonchosu.bill.ParsedReceipt
import com.hiroshi.bonchosu.bill.ReceiptAi
import com.hiroshi.bonchosu.bill.ReceiptParser
import com.hiroshi.bonchosu.data.settings.SettingsRepository
import com.hiroshi.bonchosu.statement.OcrReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** A receipt reading, who made it, and why the AI wasn't used when it wasn't. */
data class ReceiptReading(
    val receipt: ParsedReceipt,
    val source: ReceiptAi.Source,
    /** Why the AI wasn't used (null = it was, or it's switched off). */
    val aiOutcome: AiOutcome?,
    /** The AI answered, but its reading didn't add up to the printed total and the phone's did. */
    val aiLost: Boolean = false,
)

/**
 * Reads a receipt for Split bill and Scan receipts: the phone's OCR always runs first (offline, and it helps the AI with small print);
 * with the AI assistant on, the photo and that text go to Claude or Gemini, and the reading that matches the printed
 * total wins. Any AI trouble just means the phone's reading is used.
 */
class ReceiptReader(
    private val context: Context,
    private val settings: SettingsRepository,
    private val ocr: OcrReader,
    private val ai: AiClient,
    private val keys: AiKeyStore,
) {
    /** [useAi] = false reads on the phone only, e.g. after the AI has just failed for a reason that will repeat. */
    suspend fun read(uri: Uri, useAi: Boolean = true): ReceiptReading = withContext(Dispatchers.IO) {
        val lines = ocr.readImage(uri)
        val phone = ReceiptParser.parse(lines)
        val s = settings.current()
        if (!useAi || !s.aiEnabled || !s.aiReceipts) return@withContext ReceiptReading(phone, ReceiptAi.Source.PHONE, null)
        if (!keys.hasKey(s.aiModel.provider)) return@withContext ReceiptReading(phone, ReceiptAi.Source.PHONE, AiOutcome.NO_KEY)

        val image = runCatching { jpeg(uri) }.onFailure { AiLog.w("receipt: photo could not be prepared", it) }.getOrNull()
        val reply = ai.json(
            model = s.aiModel,
            system = ReceiptAi.SYSTEM,
            user = ReceiptAi.userMessage(lines),
            schema = ReceiptAi.schema,
            effort = AiEffort.MEDIUM, // the arithmetic check is worth a little thinking
            maxTokens = 16_000,
            images = listOfNotNull(image),
        )
        val (outcome, aiReceipt) = when (reply) {
            is AiReply.Ok -> ReceiptAi.parse(reply.json).let { (if (it == null) AiOutcome.FAILED else null) to it }
            AiReply.NoKey -> AiOutcome.NO_KEY to null
            AiReply.BadKey -> AiOutcome.BAD_KEY to null
            AiReply.NoCredit -> AiOutcome.NO_CREDIT to null
            AiReply.NoQuota -> AiOutcome.NO_QUOTA to null
            AiReply.Busy -> AiOutcome.TRY_LATER to null
            AiReply.Offline -> AiOutcome.OFFLINE to null
            AiReply.SecureConnectionFailed -> AiOutcome.SECURE_CONNECTION to null
            AiReply.NoAnswer, is AiReply.Failed -> AiOutcome.FAILED to null
        }
        val (receipt, source) = ReceiptAi.choose(aiReceipt, phone)
        ReceiptReading(receipt, source, outcome, aiLost = aiReceipt != null && source == ReceiptAi.Source.PHONE)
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
