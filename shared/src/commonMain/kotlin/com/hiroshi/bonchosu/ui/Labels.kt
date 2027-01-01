package com.hiroshi.bonchosu.ui

import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.StringResource
import com.hiroshi.bonchosu.resources.Res
import com.hiroshi.bonchosu.resources.*
import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource
import com.hiroshi.bonchosu.data.db.BudgetPeriod
import com.hiroshi.bonchosu.data.db.CategoryEntity
import com.hiroshi.bonchosu.data.db.Frequency
import com.hiroshi.bonchosu.data.db.TxType
import com.hiroshi.bonchosu.data.db.WalletType

/** Built-in categories show a translated name; user categories show what the user typed. */
@Composable
fun categoryLabel(name: String?, builtinKey: String?): String {
    val res = categoryLabelRes(builtinKey)
    return when {
        res != null -> stringResource(res)
        name != null -> name
        else -> stringResource(Res.string.uncategorized)
    }
}

/** Same as [categoryLabel], outside Compose (files, prompts). Null name and key = uncategorized. */
suspend fun categoryText(name: String?, builtinKey: String?): String =
    categoryLabelRes(builtinKey)?.let { getString(it) } ?: name ?: getString(Res.string.uncategorized)

/** The translated label of a built-in category, or null for one you made. */
fun categoryLabelRes(builtinKey: String?): StringResource? =
    when (builtinKey) {
        "food" -> Res.string.cat_food
        "groceries" -> Res.string.cat_groceries
        "transport" -> Res.string.cat_transport
        "shopping" -> Res.string.cat_shopping
        "bills" -> Res.string.cat_bills
        "entertainment" -> Res.string.cat_entertainment
        "health" -> Res.string.cat_health
        "education" -> Res.string.cat_education
        "family" -> Res.string.cat_family
        "gifts" -> Res.string.cat_gifts
        "fees" -> Res.string.cat_fees
        "other_expense" -> Res.string.cat_other_expense
        "salary" -> Res.string.cat_salary
        "bonus" -> Res.string.cat_bonus
        "business" -> Res.string.cat_business
        "interest" -> Res.string.cat_interest
        "gift_received" -> Res.string.cat_gift_received
        "other_income" -> Res.string.cat_other_income
        else -> null
    }

@Composable
fun categoryLabel(c: CategoryEntity) = categoryLabel(c.name, c.builtinKey)

@Composable
fun walletTypeLabel(t: WalletType) = stringResource(
    when (t) {
        WalletType.CASH -> Res.string.wallet_type_cash
        WalletType.BANK -> Res.string.wallet_type_bank
        WalletType.EWALLET -> Res.string.wallet_type_ewallet
        WalletType.CREDIT_CARD -> Res.string.wallet_type_credit
        WalletType.OTHER -> Res.string.wallet_type_other
    }
)

@Composable
fun txTypeLabel(t: TxType) = stringResource(
    when (t) {
        TxType.EXPENSE -> Res.string.type_expense
        TxType.INCOME -> Res.string.type_income
        TxType.TRANSFER -> Res.string.type_transfer
    }
)

@Composable
fun frequencyLabel(f: Frequency) = stringResource(
    when (f) {
        Frequency.DAILY -> Res.string.freq_daily
        Frequency.WEEKLY -> Res.string.freq_weekly
        Frequency.MONTHLY -> Res.string.freq_monthly
        Frequency.YEARLY -> Res.string.freq_yearly
    }
)

@Composable
fun budgetPeriodLabel(p: BudgetPeriod) = stringResource(
    when (p) {
        BudgetPeriod.WEEKLY -> Res.string.period_weekly
        BudgetPeriod.MONTHLY -> Res.string.period_monthly
    }
)
