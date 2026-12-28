package com.atuy.hoyodashboard

import android.app.Application
import com.atuy.hoyodashboard.data.DashboardRepository
import com.atuy.hoyodashboard.widget.WidgetUpdater

class HoYoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DashboardRepository.registerWidgetNotifier { context ->
            WidgetUpdater.updateAll(context)
        }
    }
}
