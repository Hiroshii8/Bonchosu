package com.hiroshi.bonchosu.excel

import com.hiroshi.bonchosu.core.dates.*
import com.hiroshi.bonchosu.core.Currency
import com.hiroshi.bonchosu.core.Money
import com.hiroshi.bonchosu.data.db.TxType
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atTime
import kotlin.math.roundToLong
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.YearMonth

// Pure Kotlin: the spreadsheet layout for import/export. The Android side only supplies translated labels,
// wallets and categories, and moves bytes to and from files.

/** Words shown in the files, in the app's language. Parsing also accepts English and Indonesian whatever this says. */
data class ExcelLabels(
    val transactionsSheet: String = "Transactions",
    val summarySheet: String = "Summary",
    val listsSheet: String = "Lists",
    val instructionsSheet: String = "How to fill",
    val date: String = "Date",
    val type: String = "Type",
    val amount: String = "Amount",
    val category: String = "Category",
    val wallet: String = "Wallet",
    val toWallet: String = "To wallet",
    val merchant: String = "Merchant",
    val note: String = "Note",
    val expense: String = "Expense",
    val income: String = "Income",
    val transfer: String = "Transfer",
    val instructions: List<String> = emptyList(),
    val example: String = "Example",
    val exampleMerchant: String = "Kopi Senja",
    val exampleNote: String = "Iced latte",
    // Summary
    val summaryTitle: String = "Bonchosu summary",
    val period: String = "Period",
    val generated: String = "Generated",
    val totalIncome: String = "Income",
    val totalSpent: String = "Spent",
    val net: String = "Net",
    val savingsRate: String = "Savings rate",
    val count: String = "Transactions",
    val spendingByCategory: String = "Spending by category",
    val incomeByCategory: String = "Income by category",
    val share: String = "Share",
    val byMonth: String = "By month",
    val month: String = "Month",
    val byWallet: String = "By wallet",
    val moneyIn: String = "Money in",
    val moneyOut: String = "Money out",
    val uncategorized: String = "Uncategorized",
    val inReports: String = "In reports",
    val yes: String = "Yes",
    val no: String = "No",
    val summaryNote: String = "Totals leave out transfers and entries excluded from reports.",
)

data class SheetWallet(val id: Long, val name: String, val currency: Currency = Currency.DEFAULT)
data class SheetCategory(val id: Long, val name: String, val type: TxType, val storedName: String = name)

/** A row ready to save. [amount] is in minor units of the wallet's currency. [newCategory] is set when the sheet names a category that doesn't exist yet. */
data class ImportDraft(
    val occurredAt: LocalDateTime,
    val type: TxType,
    val amount: Long,
    val walletId: Long,
    val toWalletId: Long?,
    val categoryId: Long?,
    val newCategory: String?,
    val merchant: String?,
    val note: String,
)

enum class RowProblem { BAD_DATE, BAD_AMOUNT, UNKNOWN_TYPE, NO_WALLET, UNKNOWN_WALLET, NO_TO_WALLET, SAME_WALLET, CURRENCY_MISMATCH }

/** One filled-in row of the sheet. [line] is the row number as Excel shows it. */
data class ImportRow(val line: Int, val draft: ImportDraft?, val problems: List<RowProblem>)

class NoTransactionsSheetException : Exception("no sheet with Date and Amount columns")

/** One confirmed transaction for export. */
data class ExportTx(
    val occurredAt: LocalDateTime,
    val type: TxType,
    val amount: Long,
    val category: String?,
    val wallet: String,
    val toWallet: String?,
    val merchant: String?,
    val note: String,
    /** False for entries excluded from reports or in wallets left out of totals: they don't count in the summary. */
    val inReports: Boolean,
)

data class Total(val name: String, val amount: Long)

data class Summary(
    val income: Long,
    val spent: Long,
    val count: Int,
    val spending: List<Total>,
    val incomeByCategory: List<Total>,
    /** month, income, spent */
    val months: List<Triple<YearMonth, Long, Long>>,
    /** wallet, in, out (all money that moved, transfers included) */
    val wallets: List<Triple<String, Long, Long>>,
) {
    val net get() = income - spent
    /** Share of income kept, or null with no income. */
    val savingsRate: Double? get() = if (income > 0) net.toDouble() / income else null
}

object TransactionSheet {

    private enum class Col { DATE, TYPE, AMOUNT, CATEGORY, WALLET, TO_WALLET, MERCHANT, NOTE }

    private val ALIASES = mapOf(
        Col.DATE to setOf("date", "tanggal", "tgl", "waktu"),
        Col.TYPE to setOf("type", "jenis", "tipe"),
        Col.AMOUNT to setOf("amount", "jumlah", "nominal", "nilai"),
        Col.CATEGORY to setOf("category", "kategori"),
        Col.WALLET to setOf("wallet", "dompet", "account", "akun", "rekening", "from wallet", "dari dompet"),
        Col.TO_WALLET to setOf("to wallet", "ke dompet", "dompet tujuan", "tujuan"),
        Col.MERCHANT to setOf("merchant", "toko", "payee", "penerima"),
        Col.NOTE to setOf("note", "notes", "catatan", "keterangan", "description", "deskripsi"),
    )

    private val EXPENSE_WORDS = setOf("expense", "pengeluaran", "keluar", "out", "debit", "spend", "spent")
    private val INCOME_WORDS = setOf("income", "pemasukan", "masuk", "in", "kredit", "credit")
    private val TRANSFER_WORDS = setOf("transfer", "pindah", "pindah dana")

    const val TEMPLATE_ROWS = 1000

    private fun norm(s: String) = s.lowercase().trim().replace(Regex("""\s+"""), " ").removeSuffix("*").trim()

    // ---------- Template ----------

    fun template(l: ExcelLabels, wallets: List<SheetWallet>, categories: List<SheetCategory>, today: LocalDate): List<Sheet> {
        val headers = listOf(l.date, l.type, l.amount, l.category, l.wallet, l.toWallet, l.merchant, l.note)
        val expense = categories.filter { it.type == TxType.EXPENSE }.map { it.name }
        val income = categories.filter { it.type == TxType.INCOME }.map { it.name }
        val catNames = (expense + income).distinct()
        val walletNames = wallets.map { it.name }
        val types = listOf(l.expense, l.income, l.transfer)

        val last = TEMPLATE_ROWS + 1
        fun list(col: String, n: Int) = "'${l.listsSheet}'!\$$col\$2:\$$col\$${(n + 1).coerceAtLeast(2)}"
        val main = Sheet(
            name = l.transactionsSheet,
            rows = listOf(headers.map { Cell.Text(it, bold = true) }),
            widths = listOf(12, 12, 14, 20, 16, 16, 22, 30),
            freezeHeader = true,
            dropdowns = listOf(
                Dropdown("B2:B$last", list("A", types.size)),
                Dropdown("D2:D$last", list("B", catNames.size)),
                Dropdown("E2:E$last", list("C", walletNames.size)),
                Dropdown("F2:F$last", list("C", walletNames.size)),
            ),
        )
        val listRows = buildList {
            add(listOf(Cell.Text(l.type, true), Cell.Text(l.category, true), Cell.Text(l.wallet, true)))
            val n = maxOf(types.size, catNames.size, walletNames.size)
            for (i in 0 until n) add(listOf(text(types.getOrNull(i)), text(catNames.getOrNull(i)), text(walletNames.getOrNull(i))))
        }
        val lists = Sheet(l.listsSheet, listRows, widths = listOf(14, 24, 20))

        val example = listOf(
            Cell.Date(today), Cell.Text(l.expense), Cell.Money(35_000), text(expense.firstOrNull()),
            text((wallets.firstOrNull { it.currency == Currency.IDR } ?: wallets.firstOrNull())?.name), Cell.Empty, Cell.Text(l.exampleMerchant), Cell.Text(l.exampleNote),
        )
        val howTo = Sheet(
            l.instructionsSheet,
            rows = buildList {
                l.instructions.forEach { add(listOf(Cell.Text(it))) }
                add(emptyList())
                add(listOf(Cell.Text(l.example, bold = true)))
                add(headers.map { Cell.Text(it, bold = true) })
                add(example)
            },
            widths = listOf(14, 12, 14, 20, 16, 16, 22, 30),
        )
        return listOf(main, howTo, lists)
    }

    private fun text(s: String?): Cell = if (s.isNullOrEmpty()) Cell.Empty else Cell.Text(s)

    // ---------- Import ----------

    /**
     * Reads the transactions sheet of a workbook. Picks the sheet named like [ExcelLabels.transactionsSheet]
     * ("Transactions"/"Transaksi") if there is one, otherwise the first sheet with a Date and an Amount column.
     */
    fun parse(
        workbook: Map<String, List<List<ReadCell>>>,
        wallets: List<SheetWallet>,
        categories: List<SheetCategory>,
        labels: ExcelLabels = ExcelLabels(),
    ): List<ImportRow> {
        val preferred = setOf(norm(labels.transactionsSheet), "transactions", "transaksi")
        val ordered = workbook.entries.sortedByDescending { norm(it.key) in preferred }
        for ((_, rows) in ordered) {
            val header = findHeader(rows, labels) ?: continue
            return parseRows(rows, header, wallets, categories, labels)
        }
        throw NoTransactionsSheetException()
    }

    /** Header row index and column of each field. Looks at the first 10 rows. */
    private fun findHeader(rows: List<List<ReadCell>>, l: ExcelLabels): Pair<Int, Map<Col, Int>>? {
        val own = mapOf(
            Col.DATE to l.date, Col.TYPE to l.type, Col.AMOUNT to l.amount, Col.CATEGORY to l.category,
            Col.WALLET to l.wallet, Col.TO_WALLET to l.toWallet, Col.MERCHANT to l.merchant, Col.NOTE to l.note,
        )
        rows.take(10).forEachIndexed { r, row ->
            val cols = HashMap<Col, Int>()
            row.forEachIndexed { c, cell ->
                val h = norm(cell.text)
                Col.entries.firstOrNull { col -> col !in cols && (h == norm(own.getValue(col)) || h in ALIASES.getValue(col)) }
                    ?.let { cols[it] = c }
            }
            if (Col.DATE in cols && Col.AMOUNT in cols) return r to cols
        }
        return null
    }

    private fun parseRows(
        rows: List<List<ReadCell>>,
        header: Pair<Int, Map<Col, Int>>,
        wallets: List<SheetWallet>,
        categories: List<SheetCategory>,
        l: ExcelLabels,
    ): List<ImportRow> {
        val (headerRow, cols) = header
        val walletByName = wallets.associateBy { norm(it.name) }
        val out = ArrayList<ImportRow>()
        for (r in headerRow + 1 until rows.size) {
            val row = rows[r]
            fun cell(col: Col): ReadCell? = cols[col]?.let { row.getOrNull(it) }
            fun str(col: Col) = cell(col)?.text?.trim().orEmpty()
            if (cols.values.all { row.getOrNull(it)?.text.isNullOrBlank() }) continue // empty row

            val problems = ArrayList<RowProblem>()
            val date = date(cell(Col.DATE)).also { if (it == null) problems += RowProblem.BAD_DATE }
            val type = type(str(Col.TYPE), l)
            if (type == null) problems += RowProblem.UNKNOWN_TYPE

            val walletName = str(Col.WALLET)
            val wallet = when {
                walletName.isNotEmpty() -> walletByName[norm(walletName)].also { if (it == null) problems += RowProblem.UNKNOWN_WALLET }
                wallets.size == 1 -> wallets.first() // only one wallet: no need to type it
                else -> null.also { problems += RowProblem.NO_WALLET }
            }
            // The wallet decides what a typed 12.50 means: cents for USD, a rounded whole number for rupiah.
            val amount = amount(cell(Col.AMOUNT), wallet?.currency ?: Currency.DEFAULT)?.let { kotlin.math.abs(it) }?.takeIf { it > 0 }
            if (amount == null) problems += RowProblem.BAD_AMOUNT
            var toWallet: SheetWallet? = null
            if (type == TxType.TRANSFER) {
                val toName = str(Col.TO_WALLET)
                toWallet = if (toName.isEmpty()) null.also { problems += RowProblem.NO_TO_WALLET }
                else walletByName[norm(toName)].also { if (it == null) problems += RowProblem.UNKNOWN_WALLET }
                if (wallet != null && toWallet != null && wallet.id == toWallet.id) problems += RowProblem.SAME_WALLET
                if (wallet != null && toWallet != null && wallet.currency != toWallet.currency) problems += RowProblem.CURRENCY_MISMATCH
            }

            var categoryId: Long? = null
            var newCategory: String? = null
            val catName = str(Col.CATEGORY)
            if (type != null && type != TxType.TRANSFER && catName.isNotEmpty()) {
                val match = categories.firstOrNull { it.type == type && (norm(it.name) == norm(catName) || norm(it.storedName) == norm(catName)) }
                if (match != null) categoryId = match.id else newCategory = catName.trim()
            }

            val draft = if (problems.isEmpty()) ImportDraft(
                occurredAt = date!!, type = type!!, amount = amount!!, walletId = wallet!!.id, toWalletId = toWallet?.id,
                categoryId = categoryId, newCategory = newCategory,
                merchant = str(Col.MERCHANT).takeIf { it.isNotEmpty() }, note = str(Col.NOTE),
            ) else null
            out += ImportRow(r + 1, draft, problems)
        }
        return out
    }

    /** A blank type means expense, the common case. A minus sign on the amount is simply ignored. */
    private fun type(raw: String, l: ExcelLabels): TxType? {
        val t = norm(raw)
        return when {
            t.isEmpty() -> TxType.EXPENSE
            t == norm(l.expense) || t in EXPENSE_WORDS -> TxType.EXPENSE
            t == norm(l.income) || t in INCOME_WORDS -> TxType.INCOME
            t == norm(l.transfer) || t in TRANSFER_WORDS -> TxType.TRANSFER
            else -> null
        }
    }

    /** A cell's amount in minor units of [currency]. */
    private fun amount(c: ReadCell?, currency: Currency): Long? {
        c ?: return null
        c.number?.let { return (it * currency.scale).roundToLong() }
        val t = c.text.trim()
        if (t.isEmpty()) return null
        val negative = t.startsWith("-") || t.startsWith("−") || (t.startsWith("(") && t.endsWith(")"))
        return Money.parseAmount(t, currency)?.let { if (negative) -it else it }
    }

    private val YEAR_FIRST = Regex("""(\d{4})([-/])(\d{1,2})\2(\d{1,2})""")
    private val DAY_FIRST = Regex("""(\d{1,2})([-/.])(\d{1,2})\2(\d{4})""")
    private val SHORT_YEAR = Regex("""(\d{1,2})/(\d{1,2})/(\d{2})""")

    /** A day past the month's end (31/04) is pulled back to the last day; anything further off is rejected. */
    private fun dateOf(year: String, month: String, day: String): LocalDate? {
        val y = year.toInt()
        val m = month.toInt()
        val d = day.toInt()
        if (m !in 1..12 || d !in 1..31) return null
        return LocalDate(y, m, minOf(d, YearMonth(y, m).numberOfDays))
    }

    private fun parseDate(t: String): LocalDate? {
        YEAR_FIRST.matchEntire(t)?.destructured?.let { (y, _, m, d) -> return dateOf(y, m, d) }
        DAY_FIRST.matchEntire(t)?.destructured?.let { (d, _, m, y) -> return dateOf(y, m, d) }
        SHORT_YEAR.matchEntire(t)?.destructured?.let { (d, m, y) -> return dateOf("20$y", m, d) }
        return null
    }

    /** A date cell, an Excel day number, or text like 2026-12-29 / 29/12/2026 (day first, as written in Indonesia). */
    private fun date(c: ReadCell?): LocalDateTime? {
        c ?: return null
        c.date?.let { return noonIfMidnight(it) }
        c.number?.let { n -> if (n in 20_000.0..80_000.0) return noonIfMidnight(ExcelSerial.fromSerial(n)) }
        val t = c.text.trim().substringBefore(' ').substringBefore('T')
        return parseDate(t)?.atTime(LocalTime.NOON)
    }


    /** A date typed without a time lands at noon (like statement imports), so time zones can't move it a day. */
    private fun noonIfMidnight(d: LocalDateTime) = if (d.toLocalTime() == LocalTime.MIDNIGHT) d.toLocalDate().atTime(LocalTime.NOON) else d

    // ---------- Export ----------

    fun summarize(rows: List<ExportTx>, uncategorized: String = "Uncategorized"): Summary {
        val counted = rows.filter { it.inReports && it.type != TxType.TRANSFER }
        val spentRows = counted.filter { it.type == TxType.EXPENSE }
        val incomeRows = counted.filter { it.type == TxType.INCOME }
        fun byCategory(list: List<ExportTx>) = list.groupBy { it.category ?: uncategorized }
            .map { (k, v) -> Total(k, v.sumOf { it.amount }) }.sortedByDescending { it.amount }
        val months = counted.groupBy { YearMonth.from(it.occurredAt) }.entries.sortedBy { it.key }.map { (m, v) ->
            Triple(m, v.filter { it.type == TxType.INCOME }.sumOf { it.amount }, v.filter { it.type == TxType.EXPENSE }.sumOf { it.amount })
        }
        val flows = LinkedHashMap<String, LongArray>()
        rows.forEach { t ->
            when (t.type) {
                TxType.INCOME -> flows.getOrPut(t.wallet) { LongArray(2) }[0] += t.amount
                TxType.EXPENSE -> flows.getOrPut(t.wallet) { LongArray(2) }[1] += t.amount
                TxType.TRANSFER -> {
                    flows.getOrPut(t.wallet) { LongArray(2) }[1] += t.amount
                    t.toWallet?.let { flows.getOrPut(it) { LongArray(2) }[0] += t.amount }
                }
            }
        }
        return Summary(
            income = incomeRows.sumOf { it.amount },
            spent = spentRows.sumOf { it.amount },
            count = rows.size,
            spending = byCategory(spentRows),
            incomeByCategory = byCategory(incomeRows),
            months = months,
            wallets = flows.entries.sortedBy { it.key.lowercase() }.map { Triple(it.key, it.value[0], it.value[1]) },
        )
    }

    /**
     * Summary sheet first (what you open the file for), then every entry in the same columns as the template.
     * All [rows] must be in [currency].
     */
    fun export(
        rows: List<ExportTx>, l: ExcelLabels, from: LocalDate, to: LocalDate, today: LocalDate,
        currency: Currency = Currency.DEFAULT,
    ): List<Sheet> {
        fun money(v: Long, bold: Boolean = false) = Cell.Money(v, bold, currency.exponent)
        val sorted = rows.sortedBy { it.occurredAt }
        val s = summarize(sorted, l.uncategorized)
        fun typeLabel(t: TxType) = when (t) { TxType.EXPENSE -> l.expense; TxType.INCOME -> l.income; TxType.TRANSFER -> l.transfer }

        val summary = buildList<List<Cell>> {
            add(listOf(Cell.Text(l.summaryTitle, bold = true)))
            add(listOf(Cell.Text(l.period), Cell.Text("${from} – ${to}")))
            add(listOf(Cell.Text(l.generated), Cell.Date(today)))
            add(emptyList())
            add(listOf(Cell.Text(l.totalIncome, true), money(s.income, bold = true)))
            add(listOf(Cell.Text(l.totalSpent, true), money(s.spent, bold = true)))
            add(listOf(Cell.Text(l.net, true), money(s.net, bold = true)))
            add(listOf(Cell.Text(l.savingsRate), s.savingsRate?.let { Cell.Number(it, percent = true) } ?: Cell.Text("–")))
            add(listOf(Cell.Text(l.count), Cell.Number(s.count.toDouble())))
            add(listOf(Cell.Text(l.summaryNote)))
            add(emptyList())
            fun categoryTable(title: String, totals: List<Total>, whole: Long) {
                add(listOf(Cell.Text(title, true), Cell.Text(l.amount, true), Cell.Text(l.share, true)))
                totals.forEach { add(listOf(Cell.Text(it.name), money(it.amount), Cell.Number(if (whole > 0) it.amount.toDouble() / whole else 0.0, percent = true))) }
                add(emptyList())
            }
            categoryTable(l.spendingByCategory, s.spending, s.spent)
            categoryTable(l.incomeByCategory, s.incomeByCategory, s.income)
            add(listOf(Cell.Text(l.byMonth, true), Cell.Text(l.totalIncome, true), Cell.Text(l.totalSpent, true), Cell.Text(l.net, true)))
            s.months.forEach { (m, inc, sp) -> add(listOf(Cell.Text(m.toString()), money(inc), money(sp), money(inc - sp))) }
            add(emptyList())
            add(listOf(Cell.Text(l.byWallet, true), Cell.Text(l.moneyIn, true), Cell.Text(l.moneyOut, true)))
            s.wallets.forEach { (w, i, o) -> add(listOf(Cell.Text(w), money(i), money(o))) }
        }

        val headers = listOf(l.date, l.type, l.amount, l.category, l.wallet, l.toWallet, l.merchant, l.note, l.inReports)
        val entries = buildList {
            add(headers.map { Cell.Text(it, bold = true) })
            sorted.forEach { t ->
                add(listOf(
                    Cell.Date(t.occurredAt.toLocalDate()), Cell.Text(typeLabel(t.type)), money(t.amount),
                    text(if (t.type == TxType.TRANSFER) null else t.category ?: l.uncategorized), Cell.Text(t.wallet),
                    text(t.toWallet), text(t.merchant), text(t.note), Cell.Text(if (t.inReports) l.yes else l.no),
                ))
            }
        }
        return listOf(
            Sheet(l.summarySheet, summary, widths = listOf(26, 16, 16, 16)),
            Sheet(l.transactionsSheet, entries, widths = listOf(12, 12, 14, 20, 16, 16, 22, 30, 10), freezeHeader = true),
        )
    }
}
