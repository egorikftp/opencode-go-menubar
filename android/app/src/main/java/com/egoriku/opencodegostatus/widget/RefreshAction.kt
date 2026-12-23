package com.egoriku.opencodegostatus.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import com.egoriku.opencodegostatus.data.SettingsStore
import com.egoriku.opencodegostatus.data.StatusRepository

class RefreshAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val appContext = context.applicationContext
        val store = SettingsStore(appContext)
        store.setRefreshing(true)
        OpenCodeGoWidget().updateAll(appContext)
        try {
            StatusRepository(appContext).refresh()
        } finally {
            store.setRefreshing(false)
            OpenCodeGoWidget().updateAll(appContext)
        }
    }
}
