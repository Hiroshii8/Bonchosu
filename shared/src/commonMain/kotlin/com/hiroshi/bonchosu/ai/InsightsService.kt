package com.hiroshi.bonchosu.ai

import org.jetbrains.compose.resources.getString
import com.hiroshi.bonchosu.resources.Res
import com.hiroshi.bonchosu.resources.*
import com.hiroshi.bonchosu.core.dates.*
import com.hiroshi.bonchosu.core.Periods
import com.hiroshi.bonchosu.data.BudgetRepository
import com.hiroshi.bonchosu.data.db.AiInsightEntity
import com.hiroshi.bonchosu.core.Currency
import com.hiroshi.bonchosu.data.db.AppDatabase
import com.hiroshi.bonchosu.data.db.TxType
import com.hiroshi.bonchosu.data.settings.SettingsRepository
import com.hiroshi.bonchosu.ui.categoryText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

/** A saved insight and the language it was written in (so a language switch can offer a fresh one). */
data class SavedInsight(val insight: Insight, val language: String, val createdAt: Long)

/** Finance insights: numbers from the phone, commentary from Claude, saved per month. */
class InsightsService(
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val budgets: BudgetRepository,
    private val ai: AiClient,
    /** The app's language code, e.g. "en" or "in". */
    private val languageCode: () -> String,
) {
    fun observe(month: YearMonth): Flow<SavedInsight?> = db.aiDao().observeInsight(month.toString()).map { e ->
        e?.let { saved -> Insights.parse(saved.json)?.let { SavedInsight(it, saved.language, saved.createdAt) } }
    }

    suspend fun facts(month: YearMonth, today: LocalDate = LocalDate.now()): InsightFacts {
        val base = settings.current().baseCurrency
        val budgetFacts = if (month == YearMonth.from(today)) {
            val categories = db.categoryDao().observeAll().first().associateBy { it.id }
            budgets.observeProgress(today).first().filter { (b, _) -> b.currency == base.code }.map { (b, p) ->
                val name = b.categoryId?.let { id -> categories[id]?.let { categoryText(it.name, it.builtinKey) } }
                    ?: getString(Res.string.ai_all_spending)
                BudgetFact(name, p.limit, p.spent, p.daysLeft)
            }
        } else emptyList()
        return Insights.facts(month, spends(month, base), spends(month.minusMonths(1), base), budgetFacts, today, base)
    }

    /** Asks Claude for a fresh read on [month] and saves it. */
    suspend fun generate(month: YearMonth): AiOutcome {
        val s = settings.current()
        if (!s.aiEnabled) return AiOutcome.OFF
        val facts = facts(month)
        if (facts.entries == 0) return AiOutcome.NOTHING_TO_DO
        val language = language()
        val reply = ai.json(
            model = s.aiModel,
            system = Insights.system(language, currency = facts.currency),
            user = Insights.userMessage(facts),
            schema = Insights.schema,
            effort = AiEffort.MEDIUM,
            maxTokens = 16_000,
        )
        return when (reply) {
            is AiReply.Ok -> {
                if (Insights.parse(reply.json) == null) return AiOutcome.FAILED.also { AiLog.w("insights: answer did not match the schema (${reply.json.length} chars)") }
                db.aiDao().putInsight(AiInsightEntity(month.toString(), reply.json, s.aiModel.id, language.name))
                AiOutcome.DONE
            }
            AiReply.NoKey -> AiOutcome.NO_KEY
            AiReply.BadKey -> AiOutcome.BAD_KEY
            AiReply.NoCredit -> AiOutcome.NO_CREDIT
            AiReply.NoQuota -> AiOutcome.NO_QUOTA
            AiReply.Busy -> AiOutcome.TRY_LATER
            AiReply.Offline -> AiOutcome.OFFLINE
            AiReply.SecureConnectionFailed -> AiOutcome.SECURE_CONNECTION
            AiReply.NoAnswer, is AiReply.Failed -> AiOutcome.FAILED
        }
    }

    fun language(): Insights.Language {
        val lang = languageCode()
        return if (lang == "in" || lang == "id") Insights.Language.INDONESIAN else Insights.Language.ENGLISH
    }

    /** Confirmed entries that count in reports (no transfers, nothing excluded, no wallets left out of totals). */
    private suspend fun spends(month: YearMonth, base: Currency): List<Spend> {
        val range = Periods.month(month)
        val excluded = db.walletDao().observeWithBalance(includeArchived = true).first()
            .filter { it.wallet.excludeFromTotal }.map { it.wallet.id }.toSet()
        return db.transactionDao().observeConfirmed(range.startMs, range.endMs, null, "").first()
            .filter { it.type != TxType.TRANSFER && !it.excludeFromReport && it.walletId !in excluded && it.currency == base.code }
            .map { r ->
                Spend(Periods.toDate(r.occurredAt), r.type, r.amount, categoryText(r.categoryName, r.categoryKey), r.merchant)
            }
    }
}
