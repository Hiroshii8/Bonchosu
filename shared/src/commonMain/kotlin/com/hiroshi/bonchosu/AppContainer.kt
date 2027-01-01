package com.hiroshi.bonchosu

import com.hiroshi.bonchosu.statement.StatementImporter
import com.hiroshi.bonchosu.excel.ExcelService
import com.hiroshi.bonchosu.ai.ReceiptReader
import com.hiroshi.bonchosu.ai.InsightsService
import com.hiroshi.bonchosu.ai.AiClient
import com.hiroshi.bonchosu.ai.AiCheck
import com.hiroshi.bonchosu.data.BillRepository
import com.hiroshi.bonchosu.data.BudgetRepository
import com.hiroshi.bonchosu.data.CategoryRepository
import com.hiroshi.bonchosu.data.KeywordRuleRepository
import com.hiroshi.bonchosu.data.RecurringRepository
import com.hiroshi.bonchosu.data.TransactionRepository
import com.hiroshi.bonchosu.data.WalletRepository
import com.hiroshi.bonchosu.data.db.AppDatabase
import com.hiroshi.bonchosu.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope

/** What the shared screens need from the app. Each platform builds one. */
interface AppContainer {
    val db: AppDatabase
    val settings: SettingsRepository
    val wallets: WalletRepository
    val categories: CategoryRepository
    val transactions: TransactionRepository
    val keywordRules: KeywordRuleRepository
    val budgets: BudgetRepository
    val recurring: RecurringRepository
    val bills: BillRepository
    val aiCheck: AiCheck
    val aiKeys: AiKeys
    val ai: AiClient
    val insights: InsightsService
    val receipts: ReceiptReader
    val photos: PhotoReader
    val statementReader: StatementSource
    val statementImporter: StatementImporter
    val excel: ExcelService
    val backup: Backups
    val captureController: CaptureAccess
    val budgetNotifier: BudgetAlertSender

    /** Lives as long as the app, for work that must finish after a screen closes. */
    val appScope: CoroutineScope
}
