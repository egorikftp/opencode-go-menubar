package com.egoriku.opencodegostatus.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.egoriku.opencodegostatus.data.SettingsStore
import com.egoriku.opencodegostatus.data.StatusRepository

class RefreshWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val store = SettingsStore(context)
        store.setRefreshing(true)
        try {
            StatusRepository(context).refresh()
        } finally {
            store.setRefreshing(false)
            OpenCodeGoWidget().updateAll(context)
        }
        return Result.success()
    }

    companion object {
        const val TAG = "opencode_go_refresh"
    }
}
