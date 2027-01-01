package com.hiroshi.bonchosu.ai

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.hiroshi.bonchosu.BonchosuApplication
import java.util.concurrent.TimeUnit

/** Runs the check in the background once there's a connection, so capturing never waits on the network. */
class AiCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as BonchosuApplication
        return when (runCatching { app.container.aiCheck.run() }.getOrElse { AiOutcome.FAILED }) {
            AiOutcome.TRY_LATER, AiOutcome.OFFLINE -> if (runAttemptCount < 5) Result.retry() else Result.success()
            else -> Result.success()
        }
    }

    companion object {
        private const val NAME = "ai-check"

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<AiCheckWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                // A few seconds' wait gathers notifications that arrive together into one request.
                .setInitialDelay(20, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            // KEEP: a check already waiting will pick up this capture too (it reads every unchecked item when it runs).
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
