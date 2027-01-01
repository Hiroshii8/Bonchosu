package com.hiroshi.bonchosu.core

import com.hiroshi.bonchosu.core.dates.*
import com.hiroshi.bonchosu.data.db.BudgetPeriod
import com.hiroshi.bonchosu.data.db.TransactionRow
import com.hiroshi.bonchosu.data.db.TxSource
import com.hiroshi.bonchosu.data.db.TxStatus
import com.hiroshi.bonchosu.data.db.TxType
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlinx.datetime.LocalDate

class MoneyFlowTest {

    private fun row(type: TxType, amount: Long, currency: String) = TransactionRow(
        id = 0, type = type, amount = amount, occurredAt = 0, note = "", merchant = null, source = TxSource.MANUAL,
        status = TxStatus.CONFIRMED, excludeFromReport = false, walletId = 1, walletName = "w", currency = currency,
        toWalletId = null, toWalletName = null, categoryId = null, categoryName = null, categoryKey = null, categoryColor = null,
    )

    @Test
    fun `each currency gets its own totals`() {
        val flows = flowsByCurrency(
            listOf(
                row(TxType.EXPENSE, 1_250, "USD"), row(TxType.EXPENSE, 50_000, "IDR"),
                row(TxType.INCOME, 80_000, "IDR"), row(TxType.TRANSFER, 99_000, "IDR"),
            )
        )
        assertEquals(listOf(MoneyFlow(Currency.IDR, 80_000, 50_000), MoneyFlow(Currency.USD, 0, 1_250)), flows)
        assertEquals(listOf(30_000L, -1_250L), flows.map { it.net })
    }

    @Test
    fun `a budget counts only expenses in its own currency`() {
        val today = LocalDate.of(2026, 12, 29)
        val now = Periods.startOfDay(today)
        val expenses = listOf(ExpensePoint(50_000, 1, null, now), ExpensePoint(1_250, 2, null, now, Currency.USD))
        val budgets = listOf(
            BudgetSpec(1, null, null, 2_000_000, BudgetPeriod.MONTHLY),
            BudgetSpec(2, null, 2, 20_000, BudgetPeriod.MONTHLY, Currency.USD),
        )
        assertEquals(listOf(50_000L, 1_250L), BudgetMath.progress(budgets, expenses, today).map { it.spent })
    }
}
