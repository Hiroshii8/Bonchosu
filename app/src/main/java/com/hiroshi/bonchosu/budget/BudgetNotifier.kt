package com.hiroshi.bonchosu.budget

import org.jetbrains.compose.resources.getString
import com.hiroshi.bonchosu.resources.Res
import com.hiroshi.bonchosu.R
import com.hiroshi.bonchosu.resources.*
import com.hiroshi.bonchosu.core.dates.*
import com.hiroshi.bonchosu.core.Currency
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.hiroshi.bonchosu.BudgetAlertSender
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.hiroshi.bonchosu.MainActivity
import com.hiroshi.bonchosu.core.BudgetAlerts
import com.hiroshi.bonchosu.core.Money
import com.hiroshi.bonchosu.data.BudgetRepository
import com.hiroshi.bonchosu.data.CategoryRepository
import com.hiroshi.bonchosu.data.settings.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate

/**
 * Posts "budget 75% used" style notifications. Runs after every change to spending (while the app process is
 * alive, which includes notification capture) and once a day from the background job.
 */
class BudgetNotifier(
    private val context: Context,
    private val settings: SettingsRepository,
    private val budgets: BudgetRepository,
    private val categories: CategoryRepository,
) : BudgetAlertSender {
    private val mutex = Mutex()

    override fun canNotify(): Boolean =
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    override suspend fun check(): Unit = mutex.withLock {
        if (!settings.current().budgetAlerts) return@withLock
        val progress = budgets.observeProgress(LocalDate.now()).first()
        val result = BudgetAlerts.check(
            progress.map { (b, p) -> BudgetAlerts.Input(b.id, BudgetAlerts.parseLevels(b.alertLevels), p) },
            settings.alertsSent(),
        )
        // Mark as sent even without permission, so allowing it later doesn't replay old alerts.
        settings.setAlertsSent(result.sent)
        if (result.alerts.isEmpty() || !canNotify()) return@withLock

        createChannel()
        val names = categories.observeAll().first().associate { it.id to it.name }
        val budgetsById = progress.associate { it.first.id to it.first }
        result.alerts.forEach { alert ->
            val budget = budgetsById[alert.budgetId]
            val category = budget?.categoryId
            val currency = Currency.fromCode(budget?.currency)
            val name = category?.let { names[it] } ?: getString(Res.string.all_expenses)
            val p = alert.progress
            val text = if (p.overBudget) getString(Res.string.alert_over, Money.format(-p.remaining, currency))
            else getString(Res.string.alert_left, Money.format(p.remaining, currency), p.daysLeft)
            post(alert.budgetId.toInt(), getString(Res.string.alert_title, name, alert.level), text)
        }
    }

    @Suppress("MissingPermission") // checked in canNotify()
    private fun post(id: Int, title: String, text: String) {
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        // One notification per budget: a newer level replaces the older one.
        NotificationManagerCompat.from(context).notify(TAG, id, notification)
    }

    private suspend fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL, getString(Res.string.alert_channel), NotificationManager.IMPORTANCE_DEFAULT)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private companion object {
        const val CHANNEL = "budget_alerts"
        const val TAG = "budget"
    }
}
