package com.hiroshi.bonchosu.capture

import com.hiroshi.bonchosu.data.db.TxType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RepeatMerchantTest {

    @Test
    fun `reference numbers and store codes do not make a new merchant`() {
        assertEquals("gofood kopi kenangan", MerchantKey.of("GOFOOD*KOPI KENANGAN 8812"))
        assertEquals("gofood kopi kenangan", MerchantKey.of("GOFOOD*KOPI KENANGAN 9930"))
        assertEquals("indomaret sudirman", MerchantKey.of("INDOMARET T123 SUDIRMAN"))
        assertEquals("kopi senja", MerchantKey.of("  KOPI-SENJA  "))
    }

    @Test
    fun `single digits and all-number names are kept`() {
        assertEquals("7 eleven", MerchantKey.of("7-Eleven"))
        assertEquals("123456", MerchantKey.of("123456"))
    }

    @Test
    fun `the old key form maps onto the new one`() {
        // Rules saved before this version were keyed "gofood kopi kenangan 8812"; re-keying gives the shared key.
        assertEquals("gofood kopi kenangan", MerchantKey.of("gofood kopi kenangan 8812"))
        // And the key is stable: normalising twice changes nothing.
        assertEquals("gofood kopi kenangan", MerchantKey.of(MerchantKey.of("GOFOOD*KOPI KENANGAN 8812")))
    }

    @Test
    fun `a known merchant gets its category but asks first`() {
        val hints = CategoryHints(mapOf("kopi senja" to 42L), emptyList(), emptyMap(), mapOf(42L to TxType.EXPENSE))
        val h = hints.hint(TxType.EXPENSE, "Kopi Senja", "Debit Rp 35.000 di KOPI SENJA")
        assertEquals(42L, h.categoryId)
        assertTrue(h.learned)
        assertFalse(h.autoConfirm) // you haven't said "auto-confirm next time"
    }

    @Test
    fun `only merchants you marked skip review`() {
        val hints = CategoryHints(
            mapOf("kopi senja" to 42L, "warung bu tin" to 42L), emptyList(), emptyMap(), mapOf(42L to TxType.EXPENSE),
            autoKeys = setOf("kopi senja"),
        )
        assertTrue(hints.hint(TxType.EXPENSE, "KOPI SENJA 0091", "").autoConfirm)
        assertFalse(hints.hint(TxType.EXPENSE, "Warung Bu Tin", "").autoConfirm)
        // A keyword match is never auto-confirmed this way.
        assertFalse(hints.hint(TxType.EXPENSE, "Kopi Baru", "kopi").autoConfirm)
    }

    @Test
    fun `an unknown merchant is never learned, even when a word matches`() {
        val hints = CategoryHints(emptyMap(), emptyList(), mapOf("food" to 3L))
        val h = hints.hint(TxType.EXPENSE, "Kopi Baru", "Pembayaran di Kopi Baru")
        assertEquals(3L, h.categoryId)
        assertTrue(h.sure)
        assertFalse(h.learned)
    }

    @Test
    fun `a remembered expense category is not used for a refund`() {
        val hints = CategoryHints(mapOf("tokopedia" to 9L), emptyList(), mapOf("shopping" to 9L), mapOf(9L to TxType.EXPENSE))
        val refund = hints.hint(TxType.INCOME, "Tokopedia", "Refund dari Tokopedia")
        assertFalse(refund.learned)
        assertEquals(null, refund.categoryId)
    }
}
