package com.hiroshi.bonchosu

import android.app.Application
import com.hiroshi.bonchosu.backup.BackupManager
import com.hiroshi.bonchosu.capture.InstalledApps
import com.hiroshi.bonchosu.recurring.RecurringWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import com.hiroshi.bonchosu.ai.AiCheckWorker
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class BonchosuApplication : Application() {

    lateinit var container: AndroidAppContainer
        private set

    /** App-lifetime scope for fire-and-forget work. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        container = AndroidAppContainer(this, appScope)
        // Before anything opens the database: swap in a backup chosen on the Backup & restore screen.
        BackupManager.applyPendingRestore(this, container.settings)
        RecurringWorker.schedule(this)
        appScope.launch {
            // Catch up recurring transactions right away instead of waiting for the daily job.
            container.recurring.runDue()
            // Once: re-key the merchant memory and fill it from merchants you already confirmed.
            if (!container.settings.merchantRulesRebuilt()) {
                runCatching { container.transactions.rebuildMerchantRules() }
                    .onSuccess { container.settings.setMerchantRulesRebuilt() }
            }
            // Installs from before the app picker: keep capturing from the banks they were already capturing from.
            InstalledApps.pickKnownAppsOnce(this@BonchosuApplication, container.settings, container.db)
            // Keep the listener component in sync with the feature flag (e.g. after restoring data).
            container.captureController.applyFlag(container.settings.current().autoCaptureEnabled)
        }
        appScope.launch {
            // New review items (captured, imported, scanned) get an AI check in the background, when it's on.
            combine(container.settings.settings.map { it.aiEnabled }.distinctUntilChanged(), container.db.aiDao().observeUncheckedCount()) { on, n -> on && n > 0 }
                .debounce(2_000)
                .collect { due -> if (due && container.aiKeys.hasKey(container.settings.current().aiModel.provider)) AiCheckWorker.enqueue(this@BonchosuApplication) }
        }
        appScope.launch {
            // Any change to budgets or spending (typed, captured, imported, split) re-checks the alert levels.
            container.budgets.observeProgress().debounce(1_000).collect {
                runCatching { container.budgetNotifier.check() }
            }
        }
    }
}
