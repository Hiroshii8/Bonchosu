package com.hiroshi.bonchosu.excel

import com.hiroshi.bonchosu.core.dates.*
import com.hiroshi.bonchosu.core.Currency
import com.hiroshi.bonchosu.data.db.TxType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TransactionSheetTest {

    private val wallets = listOf(SheetWallet(1, "Cash"), SheetWallet(2, "BCA"))
    private val categories = listOf(
        SheetCategory(10, "Food & Drink", TxType.EXPENSE, storedName = "Food & Drink"),
        SheetCategory(11, "Makan & Minum", TxType.EXPENSE, storedName = "Food & Drink"),
        SheetCategory(20, "Salary", TxType.INCOME),
    )
    private val today = LocalDate.of(2026, 12, 29)

    private fun roundTrip(sheets: List<Sheet>) = XlsxReader.read(ByteArrayInputStream(XlsxWriter.toBytes(sheets)))

    @Test
    fun `the template reads back with its headers, lists and dropdown sources`() {
        val book = roundTrip(TransactionSheet.template(ExcelLabels(), wallets, categories, today))
        assertEquals(listOf("Transactions", "How to fill", "Lists"), book.keys.toList())
        assertEquals("Date", book.getValue("Transactions")[0][0].text)
        assertEquals("BCA", book.getValue("Lists")[2][2].text)
        // An empty template imports nothing (the example lives on the instructions sheet).
        assertTrue(TransactionSheet.parse(book, wallets, categories).isEmpty())
    }

    @Test
    fun `filled rows become drafts`() {
        val header = listOf("Date", "Type", "Amount", "Category", "Wallet", "To wallet", "Merchant", "Note").map { Cell.Text(it, true) }
        val sheet = Sheet("Transactions", listOf(
            header,
            listOf(Cell.Date(today), Cell.Text("Expense"), Cell.Money(35_000), Cell.Text("food & drink"), Cell.Text("cash"), Cell.Empty, Cell.Text("Kopi Senja"), Cell.Text("latte")),
            listOf(Cell.Text("25/12/2026"), Cell.Text("Pemasukan"), Cell.Text("Rp 8.500.000"), Cell.Text("Salary"), Cell.Text("BCA")),
            emptyList(),
            listOf(Cell.Date(today), Cell.Text("Transfer"), Cell.Money(100_000), Cell.Empty, Cell.Text("BCA"), Cell.Text("Cash")),
            listOf(Cell.Date(today), Cell.Empty, Cell.Money(12_000), Cell.Text("Jajan"), Cell.Text("Cash")),
        ))
        val rows = TransactionSheet.parse(roundTrip(listOf(sheet)), wallets, categories)
        assertEquals(listOf(2, 3, 5, 6), rows.map { it.line })
        assertTrue(rows.all { it.problems.isEmpty() })

        val coffee = rows[0].draft!!
        assertEquals(LocalDateTime.of(2026, 12, 29, 12, 0), coffee.occurredAt)
        assertEquals(TxType.EXPENSE, coffee.type)
        assertEquals(35_000L, coffee.amount)
        assertEquals(10L, coffee.categoryId)
        assertEquals(1L, coffee.walletId)
        assertEquals("Kopi Senja", coffee.merchant)

        val salary = rows[1].draft!!
        assertEquals(LocalDate.of(2026, 12, 25), salary.occurredAt.toLocalDate())
        assertEquals(TxType.INCOME, salary.type)
        assertEquals(8_500_000L, salary.amount)
        assertEquals(20L, salary.categoryId)

        val move = rows[2].draft!!
        assertEquals(2L, move.walletId)
        assertEquals(1L, move.toWalletId)
        assertNull(move.categoryId)

        // Blank type = expense; an unknown category is offered as a new one.
        val snack = rows[3].draft!!
        assertEquals(TxType.EXPENSE, snack.type)
        assertEquals("Jajan", snack.newCategory)
    }

    @Test
    fun `bad rows say what is wrong`() {
        val sheet = Sheet("Transaksi", listOf(
            listOf(Cell.Text("Tanggal"), Cell.Text("Jenis"), Cell.Text("Jumlah"), Cell.Text("Dompet"), Cell.Text("Ke dompet")),
            listOf(Cell.Text("kemarin"), Cell.Text("Expense"), Cell.Money(5_000), Cell.Text("Cash")),
            listOf(Cell.Date(today), Cell.Text("Hadiah"), Cell.Text("abc"), Cell.Text("Gopay")),
            listOf(Cell.Date(today), Cell.Text("Transfer"), Cell.Money(5_000), Cell.Text("Cash"), Cell.Text("Cash")),
            listOf(Cell.Date(today), Cell.Text("Expense"), Cell.Money(5_000)),
        ))
        val rows = TransactionSheet.parse(roundTrip(listOf(sheet)), wallets, categories)
        assertEquals(listOf(RowProblem.BAD_DATE), rows[0].problems)
        assertEquals(setOf(RowProblem.UNKNOWN_TYPE, RowProblem.BAD_AMOUNT, RowProblem.UNKNOWN_WALLET), rows[1].problems.toSet())
        assertEquals(listOf(RowProblem.SAME_WALLET), rows[2].problems)
        assertEquals(listOf(RowProblem.NO_WALLET), rows[3].problems)
        assertTrue(rows.all { it.draft == null })
    }

    @Test
    fun `files saved by Excel with shared strings and date styles are read`() {
        val bytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                fun put(n: String, s: String) { z.putNextEntry(ZipEntry(n)); z.write(s.toByteArray()); z.closeEntry() }
                put("xl/workbook.xml", """<x:workbook xmlns:x="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><x:sheets><x:sheet name="Data" sheetId="1" r:id="rId7"/></x:sheets></x:workbook>""")
                put("xl/_rels/workbook.xml.rels", """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId7" Type="worksheet" Target="/xl/worksheets/data.xml"/></Relationships>""")
                put("xl/sharedStrings.xml", """<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><si><t>Date</t></si><si><t>Amount</t></si><si><r><t>Ca</t></r><r><t>sh</t></r></si><si><t>Wallet</t></si></sst>""")
                put("xl/styles.xml", """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><numFmts><numFmt numFmtId="170" formatCode="dd/mm/yyyy;@"/></numFmts><cellXfs><xf numFmtId="0"/><xf numFmtId="170"/></cellXfs></styleSheet>""")
                put("xl/worksheets/data.xml", """<x:worksheet xmlns:x="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><x:sheetData><x:row r="1"><x:c r="A1" t="s"><x:v>0</x:v></x:c><x:c r="B1" t="s"><x:v>1</x:v></x:c><x:c r="C1" t="s"><x:v>3</x:v></x:c></x:row><x:row r="3"><x:c r="A3" s="1"><x:v>46385</x:v></x:c><x:c r="B3"><x:v>15000</x:v></x:c><x:c r="C3" t="s"><x:v>2</x:v></x:c></x:row></x:sheetData></x:worksheet>""")
            }
        }.toByteArray()
        val rows = TransactionSheet.parse(XlsxReader.read(ByteArrayInputStream(bytes)), wallets, categories)
        assertEquals(1, rows.size)
        assertEquals(3, rows[0].line)
        val d = rows[0].draft!!
        assertEquals(LocalDate.of(2026, 12, 29), d.occurredAt.toLocalDate())
        assertEquals(15_000L, d.amount)
        assertEquals(1L, d.walletId)
    }

    @Test
    fun `summary leaves out transfers and excluded entries`() {
        val dec = LocalDateTime.of(2026, 12, 1, 12, 0)
        val nov = LocalDateTime.of(2026, 11, 20, 12, 0)
        val rows = listOf(
            ExportTx(dec, TxType.INCOME, 10_000_000, "Salary", "BCA", null, null, "", true),
            ExportTx(dec, TxType.EXPENSE, 2_000_000, "Food & Drink", "BCA", null, "Kopi", "", true),
            ExportTx(nov, TxType.EXPENSE, 1_000_000, null, "Cash", null, null, "", true),
            ExportTx(dec, TxType.EXPENSE, 500_000, "Food & Drink", "Cash", null, null, "", false),
            ExportTx(dec, TxType.TRANSFER, 300_000, null, "BCA", "Cash", null, "", true),
        )
        val s = TransactionSheet.summarize(rows)
        assertEquals(10_000_000L, s.income)
        assertEquals(3_000_000L, s.spent)
        assertEquals(0.7, s.savingsRate!!, 1e-9)
        assertEquals(listOf(Total("Food & Drink", 2_000_000), Total("Uncategorized", 1_000_000)), s.spending)
        assertEquals(2, s.months.size)
        // Wallet flows count everything that moved, transfers and excluded entries included.
        assertEquals(Triple("BCA", 10_000_000L, 2_300_000L), s.wallets.first { it.first == "BCA" })
        assertEquals(Triple("Cash", 300_000L, 1_500_000L), s.wallets.first { it.first == "Cash" })

        val book = roundTrip(TransactionSheet.export(rows, ExcelLabels(), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 31), today))
        assertEquals(listOf("Summary", "Transactions"), book.keys.toList())
        // An export can be imported again: same columns.
        val again = TransactionSheet.parse(book, wallets, categories)
        assertEquals(5, again.size)
        assertTrue(again.all { it.problems.isEmpty() })
    }

    @Test
    fun `amounts follow the wallet's currency`() {
        val mixed = wallets + listOf(SheetWallet(3, "Wise", Currency.USD), SheetWallet(4, "PayPal", Currency.USD))
        val sheet = Sheet("Transactions", listOf(
            listOf("Date", "Type", "Amount", "Wallet", "To wallet").map { Cell.Text(it, true) },
            listOf(Cell.Date(today), Cell.Text("Expense"), Cell.Number(12.5), Cell.Text("Wise")),
            listOf(Cell.Date(today), Cell.Text("Expense"), Cell.Text("$1,250.05"), Cell.Text("Wise")),
            listOf(Cell.Date(today), Cell.Text("Expense"), Cell.Number(35_000.0), Cell.Text("Cash")),
            listOf(Cell.Date(today), Cell.Text("Transfer"), Cell.Number(50.0), Cell.Text("Wise"), Cell.Text("PayPal")),
            listOf(Cell.Date(today), Cell.Text("Transfer"), Cell.Number(50.0), Cell.Text("Wise"), Cell.Text("Cash")),
        ))
        val rows = TransactionSheet.parse(roundTrip(listOf(sheet)), mixed, categories)
        assertEquals(listOf(1_250L, 125_005L, 35_000L, 5_000L, null), rows.map { it.draft?.amount })
        assertEquals(listOf(RowProblem.CURRENCY_MISMATCH), rows.last().problems)
    }

    @Test
    fun `an export with cents imports back to the same amounts`() {
        val usd = listOf(SheetWallet(3, "Wise", Currency.USD))
        val at = LocalDateTime.of(2026, 12, 1, 12, 0)
        val amounts = listOf(1_250L, 7L, 125_005L, 1_000_000_029L)
        val rows = amounts.map { ExportTx(at, TxType.EXPENSE, it, "Food & Drink", "Wise", null, null, "", true) }
        val book = roundTrip(TransactionSheet.export(rows, ExcelLabels(), at.toLocalDate(), today, today, Currency.USD))
        assertEquals(12.5, book.getValue("Transactions")[1][2].number!!, 1e-9)
        assertEquals(amounts, TransactionSheet.parse(book, usd, categories).map { it.draft!!.amount })
    }
}
