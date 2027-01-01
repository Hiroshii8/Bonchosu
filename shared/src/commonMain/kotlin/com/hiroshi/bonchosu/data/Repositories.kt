package com.hiroshi.bonchosu.data

import com.hiroshi.bonchosu.core.dates.*
import com.hiroshi.bonchosu.data.db.ExpenseRow
import com.hiroshi.bonchosu.capture.CategoryHints
import com.hiroshi.bonchosu.capture.KeywordRule
import com.hiroshi.bonchosu.capture.Keywords
import com.hiroshi.bonchosu.capture.MerchantKey
import com.hiroshi.bonchosu.core.BudgetMath
import com.hiroshi.bonchosu.core.Currency
import com.hiroshi.bonchosu.core.BudgetProgress
import com.hiroshi.bonchosu.core.BudgetSpec
import com.hiroshi.bonchosu.core.DateRange
import com.hiroshi.bonchosu.core.ExpensePoint
import com.hiroshi.bonchosu.core.Periods
import com.hiroshi.bonchosu.core.Recurrence
import com.hiroshi.bonchosu.data.db.AppDatabase
import com.hiroshi.bonchosu.data.db.withTransaction
import com.hiroshi.bonchosu.data.db.BudgetEntity
import com.hiroshi.bonchosu.data.db.CategoryEntity
import com.hiroshi.bonchosu.data.db.CategoryTotal
import com.hiroshi.bonchosu.data.db.CategoryType
import com.hiroshi.bonchosu.data.db.KeywordRuleEntity
import com.hiroshi.bonchosu.data.db.KeywordRuleRow
import com.hiroshi.bonchosu.data.db.MerchantRuleEntity
import com.hiroshi.bonchosu.data.db.MonthTotal
import com.hiroshi.bonchosu.data.db.RecurringEntity
import com.hiroshi.bonchosu.data.db.TransactionEntity
import com.hiroshi.bonchosu.data.db.TransactionRow
import com.hiroshi.bonchosu.data.db.TxSource
import com.hiroshi.bonchosu.data.db.TxStatus
import com.hiroshi.bonchosu.data.db.TxType
import com.hiroshi.bonchosu.data.db.WalletEntity
import com.hiroshi.bonchosu.data.db.WalletWithBalance
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.LocalDate

// Repositories = the service/data-access boundary. ViewModels never touch DAOs directly.

class WalletRepository(private val db: AppDatabase) {
    private val dao = db.walletDao()

    fun observeWithBalance(includeArchived: Boolean = false): Flow<List<WalletWithBalance>> =
        dao.observeWithBalance(includeArchived)

    fun observeActive(): Flow<List<WalletEntity>> = dao.observeActive()
    suspend fun get(id: Long) = dao.get(id)

    /** A wallet's currency is fixed once anything uses it: changing it would reinterpret every amount in it. */
    suspend fun save(wallet: WalletEntity): Long = db.withTransaction {
        if (wallet.id == 0L) return@withTransaction dao.insert(wallet)
        val stored = dao.get(wallet.id)
        require(stored == null || stored.currency == wallet.currency || !currencyInUse(wallet.id)) {
            "currency can't change once the wallet is used"
        }
        dao.update(wallet)
        wallet.id
    }

    /** True when transactions, recurring rules, bills or budgets hold amounts in this wallet's currency. */
    suspend fun currencyInUse(id: Long): Boolean = dao.currencyUses(id) > 0

    /** Whether money can move between these two wallets (see [canTransfer]). */
    suspend fun canTransfer(fromId: Long, toId: Long): Boolean {
        val from = dao.get(fromId) ?: return false
        val to = dao.get(toId) ?: return false
        return canTransfer(from, to)
    }

    suspend fun delete(wallet: WalletEntity) = dao.delete(wallet)
}

class CategoryRepository(private val db: AppDatabase) {
    private val dao = db.categoryDao()
    fun observeAll(): Flow<List<CategoryEntity>> = dao.observeAll()
    suspend fun get(id: Long) = dao.get(id)
    suspend fun byKey(key: String) = dao.byKey(key)
    suspend fun save(category: CategoryEntity): Long =
        if (category.id == 0L) dao.insert(category) else { dao.update(category); category.id }

    /** Built-in categories are archived (hidden) instead of deleted, so history keeps its labels. */
    suspend fun remove(category: CategoryEntity) =
        if (category.builtinKey != null) dao.update(category.copy(archived = true)) else dao.delete(category)
}

/**
 * [baseCurrency] is the currency totals are shown in (Settings). Totals only count wallets in it: amounts in
 * another currency can't be added to these without a conversion rate, so they stay in their own wallets.
 */
class TransactionRepository(private val db: AppDatabase, private val baseCurrency: Flow<Currency> = flowOf(Currency.DEFAULT)) {
    private val dao = db.transactionDao()
    private val rules = db.merchantRuleDao()

    fun observe(range: DateRange, walletId: Long? = null, query: String = ""): Flow<List<TransactionRow>> =
        dao.observeConfirmed(range.startMs, range.endMs, walletId, query.trim())

    /** The currency totals use right now. */
    suspend fun currentBaseCurrency(): Currency = baseCurrency.first()

    fun observePending(): Flow<List<TransactionRow>> = dao.observePending()
    fun observePendingCount(): Flow<Int> = dao.observePendingCount()
    suspend fun get(id: Long) = dao.get(id)

    suspend fun save(tx: TransactionEntity): Long {
        require(tx.amount > 0) { "amount must be positive" }
        require(tx.type != TxType.TRANSFER || (tx.toWalletId != null && tx.toWalletId != tx.walletId)) {
            "transfer needs a different destination wallet"
        }
        return if (tx.id == 0L) dao.insert(tx) else { dao.update(tx); tx.id }
    }

    suspend fun delete(id: Long) = dao.delete(id)

    /**
     * Confirm a captured transaction; if a category was set on a merchant, remember it for next time.
     * [autoConfirm]: your answer to "auto-confirm this merchant next time" (null = leave it as it was).
     */
    suspend fun confirm(tx: TransactionEntity, autoConfirm: Boolean? = null) {
        dao.update(tx.copy(status = TxStatus.CONFIRMED))
        learn(tx, autoConfirm)
    }

    suspend fun confirmAll(ids: List<Long>) {
        if (ids.isNotEmpty()) dao.confirm(ids)
    }

    /**
     * Remembers the merchant's category. Auto-confirm stays on only while the category stays the same: pick a different
     * category and the merchant goes back to review until you say yes again.
     */
    suspend fun learn(tx: TransactionEntity, autoConfirm: Boolean? = null) {
        val key = tx.merchant?.let(MerchantKey::of)?.takeIf { it.isNotEmpty() } ?: return
        val cat = tx.categoryId ?: return
        val existing = rules.get(key)
        val keep = existing != null && existing.categoryId == cat && existing.autoConfirm
        rules.put(MerchantRuleEntity(key, cat, autoConfirm = autoConfirm ?: keep))
    }

    suspend fun merchantRules(): Map<String, Long> = rules.all().associate { it.merchantKey to it.categoryId }

    fun observeMerchantRules() = rules.observeAll()
    fun observeAutoMerchants() = rules.observeAutoKeys()
    suspend fun setMerchantAutoConfirm(key: String, on: Boolean) = rules.setAutoConfirm(key, on)
    suspend fun forgetMerchant(key: String) = rules.delete(key)

    /** Everything the category guesser uses: your corrections, your own words and the built-in list. Load once per batch. */
    suspend fun categoryHints(): CategoryHints {
        val categories = db.categoryDao().observeAll().first()
        val builtinIds = categories
            .filter { !it.archived && it.builtinKey != null }
            .associate { it.builtinKey!! to it.id }
        val types = categories.associate { it.id to if (it.type == CategoryType.INCOME) TxType.INCOME else TxType.EXPENSE }
        val all = rules.all()
        return CategoryHints(
            all.associate { it.merchantKey to it.categoryId },
            db.keywordRuleDao().active().map { it.toRule() },
            builtinIds,
            types,
            autoKeys = all.filter { it.autoConfirm }.map { it.merchantKey }.toSet(),
        )
    }

    /**
     * One-time upgrade of the merchant memory: re-keys old rules with the current [MerchantKey] (which now drops
     * reference numbers) and adds a rule for every merchant you already confirmed but that has none yet, using the
     * category of its latest entry.
     */
    suspend fun rebuildMerchantRules() = db.withTransaction {
        val existing = rules.all()
        existing.sortedBy { it.updatedAt }.forEach { rule ->
            val key = MerchantKey.of(rule.merchantKey)
            if (key != rule.merchantKey) {
                rules.delete(rule.merchantKey)
                rules.put(rule.copy(merchantKey = key))
            }
        }
        val known = rules.all().map { it.merchantKey }.toSet()
        val fromHistory = LinkedHashMap<String, Long>()
        dao.confirmedWithMerchant().forEach { tx -> // oldest first, so the latest entry wins
            val key = tx.merchant?.let(MerchantKey::of)?.takeIf { it.isNotEmpty() } ?: return@forEach
            tx.categoryId?.let { fromHistory[key] = it }
        }
        fromHistory.filterKeys { it !in known }.forEach { (key, cat) -> rules.put(MerchantRuleEntity(key, cat)) }
    }

    fun observeCategoryTotals(type: TxType, range: DateRange): Flow<List<CategoryTotal>> =
        baseCurrency.flatMapLatest { c -> dao.observeCategoryTotals(type, range.startMs, range.endMs, c.code) }

    fun observeMonthTotals(range: DateRange): Flow<List<MonthTotal>> =
        baseCurrency.flatMapLatest { c -> dao.observeMonthTotals(range.startMs, range.endMs, c.code) }

    /** Expenses in every currency; budgets pick out their own. */
    fun observeExpenses(range: DateRange): Flow<List<ExpenseRow>> = dao.observeExpenses(range.startMs, range.endMs)
}

fun KeywordRuleRow.toRule() = KeywordRule(
    keyword, categoryId, if (categoryType == CategoryType.INCOME) TxType.INCOME else TxType.EXPENSE,
)

/** Your own category words. They live in the database, so a backup carries them along. */
class KeywordRuleRepository(private val db: AppDatabase, private val transactions: TransactionRepository) {
    private val dao = db.keywordRuleDao()

    fun observeAll(): Flow<List<KeywordRuleRow>> = dao.observeActive()

    /**
     * Saves [rawKeyword] for [categoryId] (moving it if the word was already used) and fills in review items that
     * still have no category and now match. Returns how many review items got a category.
     */
    suspend fun add(rawKeyword: String, categoryId: Long): Int {
        val keyword = Keywords.normalize(rawKeyword)
        require(keyword.isNotEmpty()) { "empty keyword" }
        dao.put(KeywordRuleEntity(keyword = keyword, categoryId = categoryId))
        return applyToReview()
    }

    suspend fun delete(id: Long) = dao.delete(id)

    private suspend fun applyToReview(): Int {
        val hints = transactions.categoryHints()
        var filled = 0
        db.withTransaction {
            dao.uncategorizedPending().forEach { tx ->
                val (categoryId, _) = hints.guess(tx.type, tx.merchant, tx.rawText.orEmpty())
                if (categoryId != null) { dao.setCategory(tx.id, categoryId); filled++ }
            }
        }
        return filled
    }
}

class BudgetRepository(private val db: AppDatabase, private val transactions: TransactionRepository) {
    private val dao = db.budgetDao()

    fun observeAll(): Flow<List<BudgetEntity>> = dao.observeAll()
    suspend fun get(id: Long) = dao.get(id)
    suspend fun save(budget: BudgetEntity) = dao.upsert(budget)
    suspend fun delete(id: Long) = dao.delete(id)

    /** Live progress for every budget in its current period. */
    fun observeProgress(today: LocalDate = LocalDate.now()): Flow<List<Pair<BudgetEntity, BudgetProgress>>> {
        val window = BudgetMath.queryRange(today)
        return combine(dao.observeAll(), transactions.observeExpenses(window)) { budgets, expenses ->
            val points = expenses.map { ExpensePoint(it.amount, it.walletId, it.categoryId, it.occurredAt, Currency.fromCode(it.currency)) }
            val specs = budgets.map { BudgetSpec(it.id, it.categoryId, it.walletId, it.amount, it.period, Currency.fromCode(it.currency)) }
            budgets.zip(BudgetMath.progress(specs, points, today))
        }
    }
}

class RecurringRepository(private val db: AppDatabase) {
    private val dao = db.recurringDao()

    fun observeAll(): Flow<List<RecurringEntity>> = dao.observeAll()
    suspend fun get(id: Long) = dao.get(id)
    suspend fun save(rule: RecurringEntity) = dao.upsert(rule)
    suspend fun delete(id: Long) = dao.delete(id)

    /**
     * Creates the transactions that are due (including missed ones) and moves each rule forward.
     * Called daily by RecurringWorker and when the app opens. Returns how many were created.
     */
    suspend fun runDue(today: LocalDate = LocalDate.now()): Int {
        var created = 0
        val zone = Periods.zone()
        for (rule in dao.due(Periods.endOfDay(today, zone))) {
            val start = Periods.toDate(rule.startDate, zone)
            val end = rule.endDate?.let { Periods.toDate(it, zone) }
            var current = rule
            for (date in Recurrence.dueDates(Periods.toDate(rule.nextRunAt, zone), start, rule.frequency, rule.everyN, today, end)) {
                val nextDate = Recurrence.next(date, start, rule.frequency, rule.everyN)
                val stillActive = end == null || !nextDate.isAfter(end)
                current = current.copy(nextRunAt = Periods.startOfDay(nextDate, zone), active = stillActive)
                val tx = TransactionEntity(
                    type = rule.type,
                    amount = rule.amount,
                    walletId = rule.walletId,
                    toWalletId = rule.toWalletId,
                    categoryId = rule.categoryId,
                    // Noon, so the date never shifts across time zones.
                    occurredAt = Periods.startOfDay(date, zone) + 12 * 60 * 60 * 1000L,
                    note = rule.note,
                    source = TxSource.RECURRING,
                    recurringId = rule.id,
                )
                db.atomicDao().runRecurring(tx, current)
                created++
            }
            // Past its end date with nothing left to create: switch it off.
            if (current.active && end != null && Periods.toDate(current.nextRunAt, zone).isAfter(end)) {
                dao.upsert(current.copy(active = false))
            }
        }
        return created
    }
}
