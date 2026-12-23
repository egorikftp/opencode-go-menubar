package com.egoriku.opencodegostatus

import android.app.Application
import com.egoriku.opencodegostatus.data.SettingsStore
import com.egoriku.opencodegostatus.data.WidgetScheduler

class OpenCodeGoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val store = SettingsStore(this)
        // A killed process must not leave the widget spinner stuck.
        store.setRefreshing(false)
        WidgetScheduler.schedule(this, store.refreshIntervalMinutes)
    }
}
