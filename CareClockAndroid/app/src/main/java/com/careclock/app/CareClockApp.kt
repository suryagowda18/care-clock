package com.careclock.app

import android.app.Application

class CareClockApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannel(this)
        Reminders.scheduleAll(this)
    }
}
