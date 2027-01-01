package com.hiroshi.bonchosu.ai

import com.hiroshi.bonchosu.capture.MerchantKey
import com.hiroshi.bonchosu.core.Periods
import com.hiroshi.bonchosu.data.TransactionRepository
import com.hiroshi.bonchosu.data.db.AiReviewEntity
import com.hiroshi.bonchosu.data.db.AppDatabase
import com.hiroshi.bonchosu.data.db.CategoryType
import com.hiroshi.bonchosu.data.db.TxType
import com.hiroshi.bonchosu.data.settings.SettingsRepository
import com.hiroshi.bonchosu.ui.categoryText
import kotlinx.coroutines.flow.first

/** How an AI run ended (capture check or insights), for the buttons that start one. */
enum class AiOutcome { DONE, NOTHING_TO_DO, OFF, NO_KEY, BAD_KEY, NO_CREDIT, NO_QUOTA, TRY_LATER, OFFLINE, SECURE_CONNECTION, FAILED }

/**
 * The AI capture check: sends review items Claude hasn't seen yet, stores what it says, and fills in categories.
 * It never confirms anything unless you turned on "auto-confirm high confidence"; unknown merchants otherwise stay in
 * review for you, now with a suggested category and a short reason.
 */
class AiCheck(
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val transactions: TransactionRepository,
    private val ai: AiClient,
    /** The app's language code, e.g. "en" or "in". */
    private val languageCode: () -> String,
) {
    suspend fun run(): AiOutcome {
        val s = settings.current()
        if (!s.aiEnabled) return AiOutcome.OFF
        var checked = 0
        // Batches until everything is checked (each batch is one request).
        repeat(MAX_BATCHES) {
            val pending = db.aiDao().unchecked(CaptureCheck.BATCH)
            if (pending.isEmpty()) return if (checked == 0) AiOutcome.NOTHING_TO_DO else AiOutcome.DONE
            val categories = db.categoryDao().observeAll().first().filter { !it.archived }.map {
                CheckCategory(it.id, categoryText(it.name, it.builtinKey), if (it.type == CategoryType.INCOME) TxType.INCOME else TxType.EXPENSE)
            }
            val items = pending.map {
                CheckItem(
                    id = it.id, type = it.type, amount = it.amount, date = Periods.toDate(it.occurredAt),
                    merchant = it.merchant, text = if (s.aiSendText) it.rawText else null, currentCategoryId = it.categoryId,
                )
            }
            val reply = ai.json(
                model = s.aiModel,
                system = CaptureCheck.system(languageName()),
                user = CaptureCheck.userMessage(items, categories),
                schema = CaptureCheck.schema,
                effort = AiEffort.LOW,
                maxTokens = 8_000,
            )
            when (reply) {
                is AiReply.Ok -> apply(CaptureCheck.parse(reply.json, items, categories), items, s.aiAutoConfirm, s.aiModel.id)
                AiReply.NoKey -> return AiOutcome.NO_KEY
                AiReply.BadKey -> return AiOutcome.BAD_KEY
                AiReply.NoCredit -> return AiOutcome.NO_CREDIT
                AiReply.NoQuota -> return AiOutcome.NO_QUOTA
                AiReply.Busy -> return AiOutcome.TRY_LATER
                AiReply.Offline -> return AiOutcome.OFFLINE
                AiReply.SecureConnectionFailed -> return AiOutcome.SECURE_CONNECTION
                // Mark them checked anyway, so one awkward batch isn't sent again and again.
                AiReply.NoAnswer -> apply(emptyList(), items, false, s.aiModel.id)
                is AiReply.Failed -> return AiOutcome.FAILED
            }
            checked += items.size
        }
        return AiOutcome.DONE
    }

    private suspend fun apply(verdicts: List<Verdict>, items: List<CheckItem>, autoConfirm: Boolean, model: String) {
        val learned = transactions.merchantRules()
        val byId = verdicts.associateBy { it.txId }
        val notes = items.map { item ->
            val v = byId[item.id]
            AiReviewEntity(item.id, v?.categoryId, (v?.confidence ?: Confidence.LOW).name, v?.reason.orEmpty(), model)
        }
        db.aiDao().putReviews(notes)
        for (v in verdicts) {
            val cat = v.categoryId ?: continue
            val tx = transactions.get(v.txId) ?: continue
            val remembered = tx.merchant?.let { learned[MerchantKey.of(it)] } != null
            when {
                // Your own past choice for this merchant always beats the AI.
                remembered -> Unit
                autoConfirm && v.confidence == Confidence.HIGH -> transactions.confirm(tx.copy(categoryId = cat))
                tx.categoryId == null && v.confidence != Confidence.LOW -> transactions.save(tx.copy(categoryId = cat))
                tx.categoryId != cat && v.confidence == Confidence.HIGH -> transactions.save(tx.copy(categoryId = cat))
            }
        }
    }

    private fun languageName(): String {
        val lang = languageCode()
        return if (lang == "in" || lang == "id") "Indonesian" else "English"
    }

    private companion object { const val MAX_BATCHES = 8 }
}

