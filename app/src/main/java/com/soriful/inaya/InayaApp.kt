// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya

import android.app.Application
import com.soriful.inaya.automation.AutomationNotifications
import com.soriful.inaya.core.AppContainer
import com.soriful.inaya.debug.FailureTimeline
import com.soriful.inaya.power.ThermalGovernor

class InayaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        AutomationNotifications.ensureChannels(this)
        FailureTimeline.init(this)
        ThermalGovernor.init(this)
        container = AppContainer(this)
    }
}
