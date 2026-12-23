package com.egoriku.opencodegostatus.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.egoriku.opencodegostatus.data.SettingsStore

/**
 * Failsafe for the manual refresh spinner: if the refresh coroutine is killed
 * with the process or never finishes, this clears the persisted flag and
 * repaints the widget so the refresh arrow returns.
 */
class RefreshingTimeoutWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        SettingsStore(context).setRefreshing(false)
        try {
            OpenCodeGoWidget().updateAll(context)
        } catch (_: Exception) {
            // The launcher may have no widgets left; nothing to repaint.
        }
        return Result.success()
    }
}
