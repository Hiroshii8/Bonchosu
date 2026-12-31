package com.hiroshi.bonchosu.ai

import com.hiroshi.bonchosu.core.dates.*
import com.fasterxml.jackson.databind.ObjectMapper
import com.hiroshi.bonchosu.data.db.TxType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

class AiTest {

    private val day = LocalDate.of(2026, 12, 20)
    private val items = listOf(
        CheckItem(1, TxType.EXPENSE, 35_000, day, "Kopi Kenangan", "Pembayaran QRIS Rp35.000 ke KOPI KENANGAN", null),
        CheckItem(2, TxType.INCOME, 500_000, day, "Budi", null, null),
    )
    private val categories = listOf(
        CheckCategory(10, "Food & Drink", TxType.EXPENSE),
        CheckCategory(11, "Transport", TxType.EXPENSE),
        CheckCategory(20, "Salary", TxType.INCOME),
    )

    @Test
    fun `the request carries the items as JSON data`() {
        val msg = CaptureCheck.userMessage(items, categories)
        val json = ObjectMapper().readTree(msg.substringAfter("\n\n"))
        assertEquals(3, json["categories"].size())
        assertEquals("Kopi Kenangan", json["transactions"][0]["merchant"].asText())
        assertTrue(json["transactions"][0].has("notification_text"))
        assertFalse(json["transactions"][1].has("notification_text")) // not sent when you turn it off
    }

    @Test
    fun `answers are checked against what was sent`() {
        val answer = """
            {"results": [
              {"id": 1, "category_id": 10, "confidence": "high", "reason": "Coffee chain"},
              {"id": 2, "category_id": 10, "confidence": "high", "reason": "wrong side"},
              {"id": 99, "category_id": 11, "confidence": "high", "reason": "not ours"},
              {"id": 1, "category_id": 11, "confidence": "high", "reason": "duplicate"}
            ]}
        """
        val v = CaptureCheck.parse(answer, items, categories)
        assertEquals(2, v.size)
        assertEquals(Verdict(1, 10, Confidence.HIGH, "Coffee chain"), v[0])
        // An expense category on an income is dropped, and a verdict without a category is never "high".
        assertNull(v[1].categoryId)
        assertEquals(Confidence.LOW, v[1].confidence)
    }

    @Test
    fun `zero or unknown categories mean none, and junk answers mean nothing`() {
        val v = CaptureCheck.parse("""{"results":[{"id":1,"category_id":0,"confidence":"low","reason":"QRIS only"},{"id":2,"category_id":555,"confidence":"medium","reason":"x"}]}""", items, categories)
        assertTrue(v.all { it.categoryId == null })
        assertTrue(CaptureCheck.parse("not json", items, categories).isEmpty())
    }

    @Test
    fun `facts compare months and spot repeat charges`() {
        val dec = YearMonth.of(2026, 12)
        val current = listOf(
            Spend(LocalDate.of(2026, 12, 1), TxType.INCOME, 8_000_000, "Salary", null),
            Spend(LocalDate.of(2026, 12, 3), TxType.EXPENSE, 186_000, "Entertainment", "Netflix"),
            Spend(LocalDate.of(2026, 12, 5), TxType.EXPENSE, 50_000, "Food & Drink", "GoFood"),
            Spend(LocalDate.of(2026, 12, 9), TxType.EXPENSE, 70_000, "Food & Drink", "gofood"),
        )
        val previous = listOf(
            Spend(LocalDate.of(2026, 11, 3), TxType.EXPENSE, 186_000, "Entertainment", "Netflix"),
            Spend(LocalDate.of(2026, 11, 8), TxType.EXPENSE, 60_000, "Food & Drink", "GoFood"),
        )
        val f = Insights.facts(dec, current, previous, emptyList(), today = LocalDate.of(2026, 12, 10))
        assertEquals(8_000_000L, f.income)
        assertEquals(306_000L, f.spent)
        assertEquals(10, f.daysCounted)
        assertEquals(30_600L * 31, f.projectedSpent)
        assertEquals(CategoryChange("Entertainment", 186_000, 186_000), f.categories.first())
        assertEquals(MerchantFact("GoFood", 120_000, 2), f.topMerchants.first { it.name == "GoFood" })
        assertEquals(listOf(RepeatCharge("Netflix", 186_000)), f.repeatCharges)

        val json = ObjectMapper().readTree(Insights.userMessage(f).substringAfter("\n\n"))
        assertEquals(306_000, json["spent"].asInt())
        assertEquals(96.2, json["savings_rate_percent"].asDouble(), 0.01)
    }

    @Test
    fun `the chat app share is a short message, a brief file and a CSV file`() {
        val f = Insights.facts(
            YearMonth.of(2026, 12),
            listOf(Spend(day, TxType.EXPENSE, 50_000, "Food & Drink", "GoFood"), Spend(day, TxType.EXPENSE, 20_000, "Food & Drink", "Warung \"Bu Tin\", Cikini")),
            emptyList(), listOf(BudgetFact("All spending", 3_000_000, 70_000, 11)), day,
        )
        val share = Insights.chatShare(f, Insights.Language.INDONESIAN)
        // Only a one-liner shows in the chat box; the long brief is a file.
        assertEquals("Ini angka Bonchosu-ku buat Desember 2026 📊 Baca file brief-nya terus kasih insight keuanganku ya.", share.message)
        assertEquals("bonchosu-2026-12.csv", share.csvName)
        assertTrue(share.brief.contains("not JSON"))
        assertTrue(share.brief.contains("bonchosu-2026-12.csv"))
        assertFalse(share.brief.lines().any { it.startsWith("        ") }) // indentation trimmed
        // One rectangular CSV table.
        val rows = share.csv.trimEnd().lines()
        assertEquals("section,name,value,previous_month,times,budget_limit,days_left", rows[0])
        assertTrue("summary,spent,70000,0" in rows)
        assertTrue("category,Food & Drink,70000,0" in rows)
        // A merchant with a comma and quotes is quoted, so the columns stay right.
        assertTrue("merchant,\"Warung \"\"Bu Tin\"\", Cikini\",20000,,1" in rows)
        assertTrue("budget,All spending,70000,,,3000000,11" in rows)
        assertTrue(Insights.system(Insights.Language.ENGLISH).contains("3 to 5 cards"))
        assertFalse(Insights.system(Insights.Language.ENGLISH).contains("not JSON"))
    }

    @Test
    fun `insight answers are read and trimmed`() {
        val ok = Insights.parse(
            """{"headline":"Lowkey thriving","vibe":"on track","cards":[
                 {"emoji":"🍜","kind":"watch","title":"Food creep","body":"GoFood twice in a week."},
                 {"emoji":"x","kind":"rant","title":"dropped","body":"unknown kind"}],
               "challenge":{"title":"No-jajan weekend","body":"Skip delivery Sat and Sun."}}"""
        )!!
        assertEquals("Lowkey thriving", ok.headline)
        assertEquals(1, ok.cards.size)
        assertEquals(InsightCard.Kind.WATCH, ok.cards[0].kind)
        assertEquals("No-jajan weekend", ok.challengeTitle)
        assertNull(Insights.parse("""{"headline":"","vibe":"","cards":[],"challenge":{"title":"","body":""}}"""))
    }
}
