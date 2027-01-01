package com.hiroshi.bonchosu.core

import com.hiroshi.bonchosu.data.db.TransactionRow
import com.hiroshi.bonchosu.data.db.TxType

/** Money in and out in one currency. Transfers count as neither. */
data class MoneyFlow(val currency: Currency, val inflow: Long, val outflow: Long) {
    val net get() = inflow - outflow
}

/** One [MoneyFlow] per currency found in [rows], so amounts in different currencies are never added together. */
fun flowsByCurrency(rows: List<TransactionRow>): List<MoneyFlow> =
    rows.groupBy { Currency.fromCode(it.currency) }.entries.sortedBy { it.key }.map { (currency, list) ->
        MoneyFlow(
            currency,
            inflow = list.filter { it.type == TxType.INCOME }.sumOf { it.amount },
            outflow = list.filter { it.type == TxType.EXPENSE }.sumOf { it.amount },
        )
    }
