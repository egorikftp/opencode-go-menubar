package com.egoriku.opencodegostatus

import android.app.Application
import androidx.glance.appwidget.updateAll
import com.egoriku.opencodegostatus.data.RefreshFeedback
import com.egoriku.opencodegostatus.data.SettingsStore
import com.egoriku.opencodegostatus.data.WidgetScheduler
import com.egoriku.opencodegostatus.widget.OpenCodeGoWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class OpenCodeGoApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        val store = SettingsStore(this)
        // A killed process must not leave stale refresh feedback on the widget.
        store.setRefreshFeedback(RefreshFeedback.NONE)
        WidgetScheduler.schedule(this, store.refreshIntervalMinutes)
        appScope.launch {
            try {
                OpenCodeGoWidget().updateAll(this@OpenCodeGoApp)
            } catch (_: Exception) {
                // No widgets or Glance not ready yet; receiver update will handle it.
            }
        }
    }
}
