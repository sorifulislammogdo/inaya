// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya

import android.app.Application
import com.soriful.inaya.automation.AutomationNotifications
import com.soriful.inaya.core.AppContainer

class InayaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        AutomationNotifications.ensureChannels(this)
        container = AppContainer(this)
    }
}
