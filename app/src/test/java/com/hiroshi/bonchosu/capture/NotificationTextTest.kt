package com.hiroshi.bonchosu.capture

import com.hiroshi.bonchosu.data.db.TxType
import com.hiroshi.bonchosu.data.db.WalletType
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationTextTest {

    @Test
    fun `the short text inside the big text is not repeated`() {
        val text = NotificationText.combine(
            listOf("Pembayaran QRIS Rp25.000 berhasil", "Pembayaran QRIS Rp25.000 berhasil di KOPI SENJA pada 10 NOV 2026"),
            title = "SeaBank",
        )
        assertEquals("Pembayaran QRIS Rp25.000 berhasil di KOPI SENJA pada 10 NOV 2026", text)
    }

    @Test
    fun `inbox lines and messages are joined and the title is not repeated`() {
        val text = NotificationText.combine(listOf(null, "Transfer ke Budi", "Rp50.000 berhasil", "  ", "Superbank"), title = "Superbank")
        assertEquals("Transfer ke Budi. Rp50.000 berhasil", text)
    }

    @Test
    fun `text read from a list-style notification still parses`() {
        val text = NotificationText.combine(listOf(null, "Kamu baru melakukan transfer real-time", "senilai Rp35.000 pada 05 NOV 2026"), "SeaBank")
        val p = KeywordParser("SeaBank", WalletType.BANK).parse("SeaBank", text, 1L)!!
        assertEquals(TxType.EXPENSE, p.type)
        assertEquals(35_000L, p.amount)
    }
}
