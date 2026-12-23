package com.egoriku.opencodegostatus.data

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.egoriku.opencodegostatus.widget.RefreshWorker
import java.util.concurrent.TimeUnit

object WidgetScheduler {
    private const val PERIODIC_WORK_NAME = "opencode_go_periodic_refresh"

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
}
