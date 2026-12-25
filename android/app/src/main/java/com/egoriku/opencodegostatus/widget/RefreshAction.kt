package com.egoriku.opencodegostatus.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import com.egoriku.opencodegostatus.data.RefreshFeedback
import com.egoriku.opencodegostatus.data.SettingsStore
import com.egoriku.opencodegostatus.data.StatusRepository
import com.egoriku.opencodegostatus.data.WidgetScheduler
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class RefreshAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val appContext = context.applicationContext
        val store = SettingsStore(appContext)
        val success = try {
            StatusRepository(appContext).refresh()
        } catch (_: Exception) {
            false
        }
        // Never persist a "Refreshing…" state: if the process is killed mid-refresh,
        // the widget would keep showing it until a failsafe repaint. Instead show a
        // short result label only after the refresh has actually finished.
        store.setRefreshFeedback(if (success) RefreshFeedback.UPDATED else RefreshFeedback.FAILED)
        WidgetScheduler.scheduleRefreshingTimeout(appContext)
        try {
            withContext(NonCancellable) {
                OpenCodeGoWidget().updateAll(appContext)
            }
            delay(FEEDBACK_DURATION_MS)
        } finally {
            withContext(NonCancellable) {
                store.setRefreshFeedback(RefreshFeedback.NONE)
                WidgetScheduler.cancelRefreshingTimeout(appContext)
                try {
                    OpenCodeGoWidget().updateAll(appContext)
                } catch (_: Exception) {
                    // The launcher may have removed the widget meanwhile.
                }
            }
        }
    }

    private companion object {
        const val FEEDBACK_DURATION_MS = 2_000L
    }
}
