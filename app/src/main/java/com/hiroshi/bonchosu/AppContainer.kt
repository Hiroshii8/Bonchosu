package com.hiroshi.bonchosu

import android.content.Context
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.hiroshi.bonchosu.ai.AiCheck
import android.util.Log
import com.hiroshi.bonchosu.ai.AiKeyStore
import com.hiroshi.bonchosu.ai.AiLog
import com.hiroshi.bonchosu.ai.aiHttpClient
import com.hiroshi.bonchosu.ai.AiClient
import com.hiroshi.bonchosu.ai.AiRouter
import com.hiroshi.bonchosu.ai.ClaudeClient
import com.hiroshi.bonchosu.ai.GeminiClient
import com.hiroshi.bonchosu.ai.InsightsService
import com.hiroshi.bonchosu.ai.ReceiptReader
import com.hiroshi.bonchosu.backup.BackupManager
import com.hiroshi.bonchosu.budget.BudgetNotifier
import com.hiroshi.bonchosu.capture.CaptureController
import com.hiroshi.bonchosu.capture.CaptureLog
import com.hiroshi.bonchosu.capture.CaptureProcessor
import com.hiroshi.bonchosu.data.BillRepository
import com.hiroshi.bonchosu.data.BudgetRepository
import com.hiroshi.bonchosu.data.CategoryRepository
import com.hiroshi.bonchosu.data.KeywordRuleRepository
import com.hiroshi.bonchosu.data.RecurringRepository
import com.hiroshi.bonchosu.data.TransactionRepository
import com.hiroshi.bonchosu.data.WalletRepository
import com.hiroshi.bonchosu.data.db.AppDatabase
import com.hiroshi.bonchosu.data.db.openAppDatabase
import com.hiroshi.bonchosu.data.settings.settingsStore
import com.hiroshi.bonchosu.excel.ExcelService
import com.hiroshi.bonchosu.data.settings.SettingsRepository
import com.hiroshi.bonchosu.statement.OcrReader
import com.hiroshi.bonchosu.statement.StatementImporter
import com.hiroshi.bonchosu.statement.StatementReader

/**
 * Manual dependency injection: one place that builds and owns the singletons.
 * (Same idea as a Spring context, without the annotations. Swap for Hilt later if you like.)
 */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    init {
        // Why an AI call failed goes to logcat (tag "AI") in debug builds only.
        if (BuildConfig.DEBUG) AiLog.sink = { message, error -> Log.w("AI", message, error) }
    }

    val db: AppDatabase by lazy { openAppDatabase(appContext) }
    val settings by lazy { SettingsRepository(appContext.settingsStore) }

    val wallets by lazy { WalletRepository(db) }
    val categories by lazy { CategoryRepository(db) }
    val transactions by lazy {
        TransactionRepository(db, settings.settings.map { it.baseCurrency }.distinctUntilChanged())
    }
    val keywordRules by lazy { KeywordRuleRepository(db, transactions) }
    val budgets by lazy { BudgetRepository(db, transactions) }
    val recurring by lazy { RecurringRepository(db) }
    val bills by lazy { BillRepository(db) }
    val budgetNotifier by lazy { BudgetNotifier(appContext, settings, budgets, categories) }

    val captureController by lazy { CaptureController(appContext) }
    val captureProcessor by lazy { CaptureProcessor(db, settings, transactions) }
    val captureLog by lazy { CaptureLog(appContext) }

    val backup by lazy { BackupManager(appContext, db, settings) }
    val ocr by lazy { OcrReader(appContext) }
    val statementReader by lazy { StatementReader(appContext, ocr) }
    val statementImporter by lazy { StatementImporter(db, transactions, settings) }
    val excel by lazy { ExcelService(appContext, db, transactions) }

    // AI features (off until you turn them on and add an API key)
    val aiKeys by lazy { AiKeyStore(appContext) }
    /** Claude or Gemini, whichever model you picked in Settings → AI assistant. */
    val ai: AiClient by lazy {
        val http = aiHttpClient()
        AiRouter(ClaudeClient(aiKeys, http), GeminiClient(aiKeys, http))
    }
    val aiCheck by lazy { AiCheck(appContext, db, settings, transactions, ai) }
    val insights by lazy { InsightsService(appContext, db, settings, budgets, ai) }
    val receipts by lazy { ReceiptReader(appContext, settings, ocr, ai, aiKeys) }
}
