package com.hiroshi.bonchosu.capture

import com.hiroshi.bonchosu.data.db.WalletEntity
import com.hiroshi.bonchosu.data.db.WalletType
import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureWalletsTest {

    @Test
    fun `apps recording into a wallet`() {
        val bca = WalletEntity(id = 1, name = "BCA", type = WalletType.BANK, captureSource = "BCA")
        val cash = WalletEntity(id = 2, name = "Cash", type = WalletType.CASH)
        val superbank = WalletEntity(id = 3, name = "Superbank", type = WalletType.BANK, captureSource = "Superbank")
        val chosen = listOf(
            CaptureApp("com.bca", "BCA", null),                 // records into the wallet created for it
            CaptureApp("id.dana", "DANA", 2),                    // linked directly
            CaptureApp("id.co.bankfama.android", "Super", null), // its own parser names the wallet "Superbank"
        )
        assertEquals(listOf("BCA"), chosen.recordingInto(bca).map { it.label })
        assertEquals(listOf("DANA"), chosen.recordingInto(cash).map { it.label })
        assertEquals(listOf("Super"), chosen.recordingInto(superbank).map { it.label })
    }
}
