package com.egoriku.opencodegostatus.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.egoriku.opencodegostatus.data.StatusRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class RefreshWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        try {
            StatusRepository(context).refresh()
        } finally {
            withContext(NonCancellable) {
                try {
                    OpenCodeGoWidget().updateAll(context)
                } catch (_: Exception) {
                    // The launcher may have no widgets left; nothing to repaint.
                }
            }
        }
        return Result.success()
    }

    companion object {
        const val TAG = "opencode_go_refresh"
    }
}
