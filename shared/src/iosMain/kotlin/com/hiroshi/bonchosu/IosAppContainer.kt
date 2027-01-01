package com.hiroshi.bonchosu

import com.hiroshi.bonchosu.ai.AiCheck
import com.hiroshi.bonchosu.ai.AiClient
import com.hiroshi.bonchosu.ai.AiImage
import com.hiroshi.bonchosu.ai.AiRouter
import com.hiroshi.bonchosu.ai.ClaudeClient
import com.hiroshi.bonchosu.ai.GeminiClient
import com.hiroshi.bonchosu.ai.InsightsService
import com.hiroshi.bonchosu.ai.ReceiptReader
import com.hiroshi.bonchosu.ai.aiHttpClient
import com.hiroshi.bonchosu.data.BillRepository
import com.hiroshi.bonchosu.data.BudgetRepository
import com.hiroshi.bonchosu.data.CategoryRepository
import com.hiroshi.bonchosu.data.KeywordRuleRepository
import com.hiroshi.bonchosu.data.RecurringRepository
import com.hiroshi.bonchosu.data.TransactionRepository
import com.hiroshi.bonchosu.data.WalletRepository
import com.hiroshi.bonchosu.data.db.AppDatabase
import com.hiroshi.bonchosu.data.db.openAppDatabase
import com.hiroshi.bonchosu.data.settings.SettingsRepository
import com.hiroshi.bonchosu.excel.ExcelService
import com.hiroshi.bonchosu.platform.FileRef
import com.hiroshi.bonchosu.resources.Res
import com.hiroshi.bonchosu.resources.default_wallet_cash
import com.hiroshi.bonchosu.statement.StatementImporter
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import okio.Path.Companion.toPath
import org.jetbrains.compose.resources.getString
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSLocale
import platform.Foundation.preferredLanguages

/** Features iOS doesn't have yet. The screens show their usual "couldn't do that" message. */
private fun notYet(): Nothing = throw UnsupportedOperationException("not on iOS yet")

private object NoStatements : StatementSource {
    override suspend fun readLines(file: FileRef, password: String?): List<String> = notYet()
}

private object NoPhotos : PhotoReader {
    override suspend fun readText(file: FileRef): List<String> = notYet()
    override suspend fun image(file: FileRef): AiImage = notYet()
    override suspend fun dateTaken(file: FileRef): LocalDate? = null
}

private object NoBackups : Backups {
    override suspend fun backup(target: FileRef) = notYet()
    override suspend fun stageRestore(source: FileRef) = notYet()
    override fun restartApp() = Unit
}

private object NoCapture : CaptureAccess {
    override fun applyFlag(enabled: Boolean) = Unit
    override fun isAccessGranted() = false
}

private object NoBudgetAlerts : BudgetAlertSender {
    override fun canNotify() = false
    override suspend fun check() = Unit
}

private fun appLanguage() = (NSLocale.preferredLanguages.firstOrNull() as? String)?.substringBefore('-') ?: "en"

class IosAppContainer : AppContainer {
    override val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val db: AppDatabase by lazy { openAppDatabase { runBlocking { getString(Res.string.default_wallet_cash) } } }
    override val settings by lazy {
        SettingsRepository(
            PreferenceDataStoreFactory.createWithPath { (NSHomeDirectory() + "/Documents/settings.preferences_pb").toPath() }
        )
    }

    override val wallets by lazy { WalletRepository(db) }
    override val categories by lazy { CategoryRepository(db) }
    override val transactions by lazy {
        TransactionRepository(db, settings.settings.map { it.baseCurrency }.distinctUntilChanged())
    }
    override val keywordRules by lazy { KeywordRuleRepository(db, transactions) }
    override val budgets by lazy { BudgetRepository(db, transactions) }
    override val recurring by lazy { RecurringRepository(db) }
    override val bills by lazy { BillRepository(db) }

    override val aiKeys by lazy { IosAiKeys() }
    override val ai: AiClient by lazy {
        val http = aiHttpClient()
        AiRouter(ClaudeClient(aiKeys, http), GeminiClient(aiKeys, http))
    }
    override val aiCheck by lazy { AiCheck(db, settings, transactions, ai, ::appLanguage) }
    override val insights by lazy { InsightsService(db, settings, budgets, ai, ::appLanguage) }
    override val photos: PhotoReader = NoPhotos
    override val receipts by lazy { ReceiptReader(settings, photos, ai, aiKeys) }
    override val statementReader: StatementSource = NoStatements
    override val statementImporter by lazy { StatementImporter(db, transactions, settings) }
    override val excel by lazy { ExcelService(IosFiles(), db, transactions) }
    override val backup: Backups = NoBackups
    override val captureController: CaptureAccess = NoCapture
    override val budgetNotifier: BudgetAlertSender = NoBudgetAlerts
}
