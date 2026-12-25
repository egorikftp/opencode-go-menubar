package com.egoriku.opencodegostatus.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.egoriku.opencodegostatus.data.RefreshFeedback
import com.egoriku.opencodegostatus.data.SettingsStore

/**
 * Failsafe for the widget refresh label: if the refresh coroutine is killed
 * with the process or never finishes, clear the persisted feedback and repaint.
 */
class RefreshingTimeoutWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        SettingsStore(context).setRefreshFeedback(RefreshFeedback.NONE)
        try {
            OpenCodeGoWidget().updateAll(context)
        } catch (_: Exception) {
            // The launcher may have no widgets left; nothing to repaint.
        }
        return Result.success()
    }
}
