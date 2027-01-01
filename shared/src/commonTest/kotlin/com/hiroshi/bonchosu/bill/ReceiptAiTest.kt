package com.hiroshi.bonchosu.bill

import com.hiroshi.bonchosu.core.dates.*
import com.hiroshi.bonchosu.ai.AiEffort
import com.hiroshi.bonchosu.ai.AiImage
import com.hiroshi.bonchosu.ai.GeminiFormat
import com.hiroshi.bonchosu.ai.get
import com.hiroshi.bonchosu.ai.items
import com.hiroshi.bonchosu.ai.text
import com.hiroshi.bonchosu.ai.toJson
import com.hiroshi.bonchosu.core.BillSplit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test
import kotlinx.datetime.LocalDate

class ReceiptAiTest {

    private val answer = """
        {"merchant":"Bakmi GM Grand Indonesia","date":"2026-12-28",
         "items":[{"name":"Bakmi Goreng Spesial","quantity":2,"line_total":96000},
                  {"name":"Es Teh Manis","quantity":3,"line_total":36000},
                  {"name":"","quantity":1,"line_total":5000},
                  {"name":"Pangsit Goreng","quantity":1,"line_total":0}],
         "charges":[{"name":"Service 5%","kind":"service","amount":6600,"split":"by_order"},
                    {"name":"PB1 10%","kind":"tax","amount":13860,"split":"by_order"},
                    {"name":"Promo BCA","kind":"discount","amount":20000,"split":"by_order"},
                    {"name":"Pembulatan","kind":"rounding","amount":-460,"split":"equal"}],
         "tax_included":false,"printed_total":132000}
    """

    @Test
    fun `answers become a receipt with the right signs`() {
        val r = ReceiptAi.parse(answer)!!
        assertEquals("Bakmi GM Grand Indonesia", r.merchant)
        assertEquals(LocalDate.of(2026, 12, 28), r.date)
        // Nameless and zero lines are dropped.
        assertEquals(listOf("Bakmi Goreng Spesial", "Es Teh Manis"), r.items.map { it.name })
        assertEquals(2, r.items[0].quantity)
        // Discounts subtract, rounding keeps its sign, and how each is shared comes through.
        assertEquals(listOf(6600L, 13860L, -20000L, -460L), r.charges.map { it.amount })
        assertEquals(listOf(false, false, false, true), r.charges.map { it.equally })
        assertEquals(132_000L, r.printedTotal)
        assertTrue(ReceiptAi.adds(r))
    }

    @Test
    fun `a split from the AI reading adds up to the bill to the rupiah`() {
        val r = ReceiptAi.parse(answer)!!
        // Two people: A had the noodles, B had the drinks.
        val items = listOf(BillSplit.Item(1, r.items[0].lineTotal, mapOf(1L to 2)), BillSplit.Item(2, r.items[1].lineTotal, mapOf(2L to 3)))
        val shares = BillSplit.split(listOf(1L, 2L), items, r.charges.map { BillSplit.Charge(it.amount, it.equally) })
        assertEquals(132_000L, shares.values.sumOf { it.total })
        // Tax, service and the promo follow what each ordered; the rounding is shared equally.
        assertTrue(shares.getValue(1L).total > shares.getValue(2L).total)
    }

    @Test
    fun `junk answers are no answer`() {
        assertNull(ReceiptAi.parse("not json"))
        assertNull(ReceiptAi.parse("""{"merchant":"x","date":"","items":[],"charges":[],"tax_included":false,"printed_total":0}"""))
        val noDate = ReceiptAi.parse("""{"merchant":"","date":"kemarin","items":[{"name":"Kopi","quantity":1,"line_total":25000}],"charges":[],"tax_included":true,"printed_total":0}""")!!
        assertNull(noDate.date)
        assertNull(noDate.merchant)
        assertNull(noDate.printedTotal)
        assertTrue(noDate.taxIncluded)
    }

    @Test
    fun `the reading that matches the printed total wins`() {
        val good = ParsedReceipt("A", null, listOf(ReceiptItem("Kopi", 1, 25_000)), emptyList(), 25_000, false)
        val off = good.copy(items = listOf(ReceiptItem("Kopi", 1, 52_000)))
        assertEquals(ReceiptAi.Source.AI, ReceiptAi.choose(good, off).second)
        assertEquals(ReceiptAi.Source.PHONE, ReceiptAi.choose(off, good).second)
        // Neither adds up: the AI's reading is still the better bet.
        assertEquals(ReceiptAi.Source.AI, ReceiptAi.choose(off, off.copy(merchant = "B")).second)
        // No AI answer at all: the phone's reading.
        assertEquals(ReceiptAi.Source.PHONE, ReceiptAi.choose(null, off).second)
        assertFalse(ReceiptAi.adds(off))
    }

    @Test
    fun `Gemini gets the photo before the text`() {
        val body = GeminiFormat.request("sys", "read this", ReceiptAi.schema, AiEffort.MEDIUM, 16_000, listOf(AiImage("QUJD")))
        val parts = toJson(body)["contents"].items()[0]["parts"].items()
        assertEquals("image/jpeg", parts[0]["inlineData"]["mimeType"].text())
        assertEquals("QUJD", parts[0]["inlineData"]["data"].text())
        assertEquals("read this", parts[1]["text"].text())
    }
}
