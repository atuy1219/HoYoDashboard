package com.atuy.hoyodashboard.widget

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.atuy.hoyodashboard.SecureCookieStore
import com.atuy.hoyodashboard.data.DashboardRepository
import java.util.concurrent.TimeUnit

class WidgetSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!SecureCookieStore.isLinked(applicationContext)) {
            WidgetUpdater.updateAll(applicationContext)
            return Result.success()
        }
        return try {
            DashboardRepository.refresh(applicationContext, force = true)
            WidgetUpdater.updateAll(applicationContext)
            Result.success()
        } catch (_: Exception) {
            WidgetUpdater.updateAll(applicationContext)
            Result.retry()
        }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "hoyo_widget_periodic_sync"
        private const val IMMEDIATE_WORK_NAME = "hoyo_widget_immediate_sync"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<WidgetSyncWorker>(30, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun enqueueImmediate(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val builder = OneTimeWorkRequestBuilder<WidgetSyncWorker>()
                .setConstraints(constraints)
            // Only request expedited jobs on Android 12+ (API 31+), where JobScheduler
            // runs expedited work without requiring a ForegroundService notification.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            }
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                builder.build()
            )
        }

        fun cancelIfNoWidgets(context: Context) {
            if (!WidgetUpdater.hasAnyWidgets(context)) {
                WorkManager.getInstance(context.applicationContext).cancelUniqueWork(PERIODIC_WORK_NAME)
            }
        }
    }
}
