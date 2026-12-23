package com.egoriku.opencodegostatus.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import com.egoriku.opencodegostatus.data.StatusRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class RefreshAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val appContext = context.applicationContext
        try {
            StatusRepository(appContext).refresh()
        } finally {
            withContext(NonCancellable) {
                try {
                    OpenCodeGoWidget().updateAll(appContext)
                } catch (_: Exception) {
                    // The launcher may have removed the widget meanwhile.
                }
            }
        }
    }
}
