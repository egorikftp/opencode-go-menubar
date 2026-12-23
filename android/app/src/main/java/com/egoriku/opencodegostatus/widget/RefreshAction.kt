package com.egoriku.opencodegostatus.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import com.egoriku.opencodegostatus.data.SettingsStore
import com.egoriku.opencodegostatus.data.StatusRepository
import com.egoriku.opencodegostatus.data.WidgetScheduler
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class RefreshAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val appContext = context.applicationContext
        val store = SettingsStore(appContext)
        store.setRefreshing(true)
        WidgetScheduler.scheduleRefreshingTimeout(appContext)
        try {
            OpenCodeGoWidget().updateAll(appContext)
            StatusRepository(appContext).refresh()
        } finally {
            withContext(NonCancellable) {
                store.setRefreshing(false)
                WidgetScheduler.cancelRefreshingTimeout(appContext)
                try {
                    OpenCodeGoWidget().updateAll(appContext)
                } catch (_: Exception) {
                    // The launcher may have removed the widget meanwhile.
                }
            }
        }
    }
}
