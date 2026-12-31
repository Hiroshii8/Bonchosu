package com.hiroshi.bonchosu.excel

import com.hiroshi.bonchosu.data.money
import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.hiroshi.bonchosu.R
import com.hiroshi.bonchosu.capture.MerchantKey
import com.hiroshi.bonchosu.core.DateRange
import com.hiroshi.bonchosu.core.Periods
import com.hiroshi.bonchosu.data.TransactionRepository
import com.hiroshi.bonchosu.data.db.AppDatabase
import com.hiroshi.bonchosu.data.db.CategoryEntity
import com.hiroshi.bonchosu.data.db.CategoryType
import com.hiroshi.bonchosu.data.db.TransactionEntity
import com.hiroshi.bonchosu.data.db.TxSource
import com.hiroshi.bonchosu.data.db.TxStatus
import com.hiroshi.bonchosu.data.db.TxType
import com.hiroshi.bonchosu.ui.categoryLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

/** What a picked file holds, before anything is saved. */
data class ImportPreview(
    val rows: List<ImportRow>,
    /** Lines (as in [ImportRow.line]) already recorded: same wallet, type and amount on the same day. Skipped. */
    val duplicates: Set<Int>,
) {
    val ready get() = rows.filter { it.draft != null && it.line !in duplicates }
    val problems get() = rows.filter { it.draft == null }
    /** Categories the sheet names that don't exist yet, with their side. */
    val newCategories get() = ready.mapNotNull { r -> r.draft!!.newCategory?.let { it to r.draft.type } }
        .distinctBy { it.first.lowercase() to it.second }
}

/** Excel template, import and export, on top of the pure [TransactionSheet]. */
class ExcelService(
    private val context: Context,
    private val db: AppDatabase,
    private val transactions: TransactionRepository,
) {
    private val resolver get() = context.contentResolver

    suspend fun writeTemplate(target: Uri) = withContext(Dispatchers.IO) {
        val sheets = TransactionSheet.template(labels(), wallets(), categories(), LocalDate.now())
        resolver.openOutputStream(target, "wt")?.use { XlsxWriter.write(sheets, it) } ?: error("can't write file")
    }

    /** Every confirmed entry in [range], plus the summary sheet. Returns how many entries were written. */
    suspend fun export(target: Uri, range: DateRange): Int = withContext(Dispatchers.IO) {
        val excludedWallets = db.walletDao().observeWithBalance(includeArchived = true).first()
            .filter { it.wallet.excludeFromTotal }.map { it.wallet.id }.toSet()
        // The summary adds everything up, so the workbook only carries the totals currency. Other wallets are left out.
        val base = transactions.currentBaseCurrency()
        val rows = db.transactionDao().observeConfirmed(range.startMs, range.endMs, null, "").first()
            .filter { it.currency == base.code }.map { r ->
            ExportTx(
                occurredAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(r.occurredAt), Periods.zone()),
                type = r.type,
                amount = r.amount,
                category = if (r.categoryId == null) null else categoryLabel(context, r.categoryName, r.categoryKey),
                wallet = r.walletName,
                toWallet = r.toWalletName,
                merchant = r.merchant,
                note = r.note,
                inReports = !r.excludeFromReport && r.walletId !in excludedWallets,
            )
        }
        val sheets = TransactionSheet.export(rows, labels(), Periods.toDate(range.startMs), Periods.toDate(range.endMs), LocalDate.now(), base)
        resolver.openOutputStream(target, "wt")?.use { XlsxWriter.write(sheets, it) } ?: error("can't write file")
        rows.size
    }

    /** Reads a filled-in sheet. Throws [XlsxFormatException] or [NoTransactionsSheetException] for files it can't use. */
    suspend fun preview(source: Uri): ImportPreview = withContext(Dispatchers.IO) {
        val book = resolver.openInputStream(source)?.use(XlsxReader::read) ?: throw XlsxFormatException("can't open file")
        val rows = TransactionSheet.parse(book, wallets(), categories(), labels())
        ImportPreview(rows, duplicates(rows))
    }

    /**
     * Saves the ready rows as confirmed entries (you typed them yourself, so there's nothing to review).
     * With [createCategories] off, rows naming an unknown category are saved without one.
     * Each merchant + category is remembered, so later captures from that merchant are categorized the same way.
     */
    suspend fun import(preview: ImportPreview, createCategories: Boolean): Int = withContext(Dispatchers.IO) {
        val ready = preview.ready.map { it.draft!! }
        db.withTransaction {
            val created = HashMap<Pair<String, TxType>, Long>()
            if (createCategories) {
                val used = db.categoryDao().observeAll().first().size
                preview.newCategories.forEachIndexed { i, (name, type) ->
                    val id = db.categoryDao().insert(
                        CategoryEntity(
                            name = name,
                            type = if (type == TxType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE,
                            colorIndex = (used + i) % PALETTE_SIZE,
                        )
                    )
                    created[name.lowercase() to type] = id
                }
            }
            ready.forEach { d ->
                val tx = TransactionEntity(
                    type = d.type,
                    amount = d.amount,
                    walletId = d.walletId,
                    toWalletId = d.toWalletId,
                    categoryId = d.categoryId ?: d.newCategory?.let { created[it.lowercase() to d.type] },
                    occurredAt = d.occurredAt.atZone(Periods.zone()).toInstant().toEpochMilli(),
                    note = d.note,
                    merchant = d.merchant?.let(MerchantKey::pretty),
                    source = TxSource.IMPORT,
                    status = TxStatus.CONFIRMED,
                )
                db.transactionDao().insert(tx)
                transactions.learn(tx)
            }
        }
        ready.size
    }

    /** Same check as statement imports: same wallet, type and amount on the same day, counted one for one. */
    private suspend fun duplicates(rows: List<ImportRow>): Set<Int> {
        val dao = db.transactionDao()
        val remaining = HashMap<List<Any>, Int>()
        return rows.filter { it.draft != null }.filter { r ->
            val d = r.draft!!
            val day = d.occurredAt.toLocalDate()
            val key = listOf(d.walletId, d.type, d.amount, day)
            val left = remaining.getOrPut(key) {
                dao.countSimilar(d.walletId, d.type, d.amount, Periods.startOfDay(day), Periods.endOfDay(day))
            }
            if (left > 0) remaining[key] = left - 1
            left > 0
        }.map { it.line }.toSet()
    }

    private suspend fun wallets() = db.walletDao().observeActive().first().map { SheetWallet(it.id, it.name, it.money) }

    private suspend fun categories() = db.categoryDao().observeAll().first().filter { !it.archived }.map {
        SheetCategory(
            id = it.id,
            name = categoryLabel(context, it.name, it.builtinKey),
            type = if (it.type == CategoryType.INCOME) TxType.INCOME else TxType.EXPENSE,
            storedName = it.name,
        )
    }

    fun labels(): ExcelLabels {
        fun s(id: Int) = context.getString(id)
        return ExcelLabels(
            transactionsSheet = s(R.string.xl_sheet_transactions),
            summarySheet = s(R.string.xl_sheet_summary),
            listsSheet = s(R.string.xl_sheet_lists),
            instructionsSheet = s(R.string.xl_sheet_howto),
            date = s(R.string.xl_date), type = s(R.string.xl_type), amount = s(R.string.xl_amount),
            category = s(R.string.xl_category), wallet = s(R.string.xl_wallet), toWallet = s(R.string.xl_to_wallet),
            merchant = s(R.string.xl_merchant), note = s(R.string.xl_note),
            expense = s(R.string.type_expense), income = s(R.string.type_income), transfer = s(R.string.type_transfer),
            instructions = context.resources.getStringArray(R.array.xl_instructions).toList(),
            example = s(R.string.xl_example), exampleMerchant = "Kopi Senja", exampleNote = s(R.string.xl_example_note),
            summaryTitle = s(R.string.xl_summary_title), period = s(R.string.xl_period), generated = s(R.string.xl_generated),
            totalIncome = s(R.string.xl_income), totalSpent = s(R.string.xl_spent), net = s(R.string.xl_net),
            savingsRate = s(R.string.xl_savings_rate), count = s(R.string.xl_count),
            spendingByCategory = s(R.string.xl_spending_by_category), incomeByCategory = s(R.string.xl_income_by_category),
            share = s(R.string.xl_share), byMonth = s(R.string.xl_by_month), month = s(R.string.xl_month),
            byWallet = s(R.string.xl_by_wallet), moneyIn = s(R.string.xl_money_in), moneyOut = s(R.string.xl_money_out),
            uncategorized = s(R.string.uncategorized), inReports = s(R.string.xl_in_reports),
            yes = s(R.string.xl_yes), no = s(R.string.xl_no), summaryNote = s(R.string.xl_summary_note),
        )
    }

    private companion object {
        /** Number of entries in ui/theme Palette's category colours. */
        const val PALETTE_SIZE = 12
    }
}
