package com.egoriku.opencodegostatus.widget

import android.content.Context
import android.widget.Toast
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import com.egoriku.opencodegostatus.data.AppStrings
import com.egoriku.opencodegostatus.data.Localization
import com.egoriku.opencodegostatus.data.SettingsStore
import com.egoriku.opencodegostatus.data.StatusRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class RefreshAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val appContext = context.applicationContext
        val success = try {
            StatusRepository(appContext).refresh()
        } catch (_: Exception) {
            false
        } finally {
            withContext(NonCancellable) {
                try {
                    OpenCodeGoWidget().updateAll(appContext)
                } catch (_: Exception) {
                    // The launcher may have removed the widget meanwhile.
                }
            }
        }
        val store = SettingsStore(appContext)
        val strings = AppStrings(Localization.localizedContext(appContext, store.language))
        val message = if (success) strings.toastUpdated else strings.toastUpdateFailed
        withContext(Dispatchers.Main) {
            Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
        }
    }
}
