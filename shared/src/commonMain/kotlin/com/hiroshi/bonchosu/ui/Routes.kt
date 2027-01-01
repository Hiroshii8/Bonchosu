package com.hiroshi.bonchosu.ui

/** Route strings and builders, in one place. */
object Routes {
    const val HOME = "home"
    const val ACTIVITY = "activity"
    const val BUDGETS = "budgets"
    const val REPORTS = "reports"
    const val REVIEW = "review"
    const val SETTINGS = "settings"
    const val WALLETS = "wallets"
    const val CATEGORIES = "categories"
    const val RECURRING = "recurring"
    const val CAPTURE_SETUP = "capture-setup"
    const val STATEMENT_IMPORT = "statement-import"
    const val HOME_CUSTOMIZE = "home-customize"
    const val CAPTURE_APPS = "capture-apps"
    const val BACKUP = "backup"
    const val RECEIPT_SCAN = "receipt-scan"
    const val KEYWORD_RULES = "keyword-rules"
    const val APPEARANCE = "appearance"
    const val AUTO_CAPTURE = "auto-capture"
    const val TOOLS = "tools"
    const val CAPTURE_CHECK = "capture-check"
    const val EXCEL = "excel"
    const val AI_SETTINGS = "ai-settings"
    const val INSIGHTS = "insights"
    const val MERCHANT_RULES = "merchant-rules"
    const val BILLS = "bills"
    const val BILL_NEW = "bill-new"
    const val BILL_DETAIL = "bill?id={id}"

    fun bill(id: Long) = "bill?id=$id"

    const val TX_EDIT = "tx?id={id}&type={type}"
    const val WALLET_EDIT = "wallet?id={id}"
    const val CATEGORY_EDIT = "category?id={id}&type={type}"
    const val BUDGET_EDIT = "budget?id={id}"
    const val RECURRING_EDIT = "recurring-edit?id={id}"

    fun tx(id: Long = 0, type: String = "") = "tx?id=$id&type=$type"
    fun wallet(id: Long = 0) = "wallet?id=$id"
    fun category(id: Long = 0, type: String = "") = "category?id=$id&type=$type"
    fun budget(id: Long = 0) = "budget?id=$id"
    fun recurring(id: Long = 0) = "recurring-edit?id=$id"

    val tabs = setOf(HOME, ACTIVITY, REPORTS, SETTINGS)
}
