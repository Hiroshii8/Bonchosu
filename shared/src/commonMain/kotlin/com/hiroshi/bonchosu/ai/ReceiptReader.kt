package com.hiroshi.bonchosu.ai

import com.hiroshi.bonchosu.bill.ParsedReceipt
import com.hiroshi.bonchosu.bill.ReceiptAi
import com.hiroshi.bonchosu.bill.ReceiptParser
import com.hiroshi.bonchosu.data.settings.SettingsRepository
import com.hiroshi.bonchosu.AiKeys
import com.hiroshi.bonchosu.PhotoReader
import com.hiroshi.bonchosu.platform.FileRef
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    private val settings: SettingsRepository,
    private val photos: PhotoReader,
    private val ai: AiClient,
    private val keys: AiKeys,
) {
    /** [useAi] = false reads on the phone only, e.g. after the AI has just failed for a reason that will repeat. */
    suspend fun read(file: FileRef, useAi: Boolean = true): ReceiptReading = withContext(Dispatchers.IO) {
        val lines = photos.readText(file)
        val phone = ReceiptParser.parse(lines)
        val s = settings.current()
        if (!useAi || !s.aiEnabled || !s.aiReceipts) return@withContext ReceiptReading(phone, ReceiptAi.Source.PHONE, null)
        if (!keys.hasKey(s.aiModel.provider)) return@withContext ReceiptReading(phone, ReceiptAi.Source.PHONE, AiOutcome.NO_KEY)

        val image = runCatching { photos.image(file) }.onFailure { AiLog.w("receipt: photo could not be prepared", it) }.getOrNull()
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
}
