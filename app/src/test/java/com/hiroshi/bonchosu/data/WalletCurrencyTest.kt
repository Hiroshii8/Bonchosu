package com.hiroshi.bonchosu.data

import com.hiroshi.bonchosu.capture.CaptureApp
import com.hiroshi.bonchosu.capture.recordingInto
import com.hiroshi.bonchosu.data.db.WalletEntity
import com.hiroshi.bonchosu.data.db.WalletType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WalletCurrencyTest {

    private fun wallet(id: Long, currency: String, archived: Boolean = false) =
        WalletEntity(id = id, name = "w$id", type = WalletType.BANK, currency = currency, archived = archived)

    private val cash = wallet(1, "IDR")
    private val bca = wallet(2, "IDR")
    private val wise = wallet(3, "USD")
    private val oldUsd = wallet(4, "USD", archived = true)
    private val all = listOf(cash, bca, wise, oldUsd)

    @Test
    fun `transfers need two wallets in one currency`() {
        assertTrue(canTransfer(cash, bca))
        assertFalse(canTransfer(cash, wise))
        assertFalse(canTransfer(wise, cash))
        assertFalse(canTransfer(cash, cash))
    }

    @Test
    fun `wallet choices are the active ones in any currency`() {
        assertEquals(listOf(cash, bca, wise), walletChoices(all, selectedId = 1))
    }

    @Test
    fun `the archived wallet of an old entry stays selectable`() {
        assertEquals(listOf(cash, bca, wise, oldUsd), walletChoices(all, selectedId = 4))
    }

    @Test
    fun `a new entry starts on the last used wallet`() {
        assertEquals(wise, startingWallet(all, lastId = 3))
    }

    @Test
    fun `an archived, deleted or unknown last wallet falls back to the first active one`() {
        assertEquals(cash, startingWallet(all, lastId = 4))
        assertEquals(cash, startingWallet(all, lastId = 99))
        assertEquals(cash, startingWallet(all, lastId = null))
        assertEquals(null, startingWallet(listOf(oldUsd), lastId = 4))
    }

    @Test
    fun `only rupiah wallets take captured and imported amounts`() {
        assertEquals(listOf(cash, bca), all.filter { it.takesRupiah })
        val apps = listOf(CaptureApp("com.wise", "Wise", walletId = 3), CaptureApp("com.bca", "BCA", walletId = 2))
        assertEquals(emptyList<CaptureApp>(), apps.recordingInto(wise))
        assertEquals(listOf("BCA"), apps.recordingInto(bca).map { it.label })
    }
}
