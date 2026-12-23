package com.egoriku.opencodegostatus.data

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.egoriku.opencodegostatus.widget.RefreshWorker
import com.egoriku.opencodegostatus.widget.RefreshingTimeoutWorker
import java.util.concurrent.TimeUnit

object WidgetScheduler {
    private const val PERIODIC_WORK_NAME = "opencode_go_periodic_refresh"
    private const val REFRESH_TIMEOUT_WORK_NAME = "opencode_go_refresh_timeout"
    private const val REFRESH_TIMEOUT_SECONDS = 90L

    fun schedule(context: Context, intervalMinutes: Int) {
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(intervalMinutes.toLong(), TimeUnit.MINUTES)
            .addTag(RefreshWorker.TAG)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun refreshNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<RefreshWorker>()
            .addTag(RefreshWorker.TAG)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueue(request)
    }

    /** Repaints the widget without the spinner if a manual refresh gets stuck or the process dies. */
    fun scheduleRefreshingTimeout(context: Context) {
        val request = OneTimeWorkRequestBuilder<RefreshingTimeoutWorker>()
            .setInitialDelay(REFRESH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            REFRESH_TIMEOUT_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun cancelRefreshingTimeout(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(REFRESH_TIMEOUT_WORK_NAME)
    }
}
