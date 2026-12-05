package com.laragon.android

import android.app.Application
import com.laragon.android.server.ServiceController

class LaragonApp : Application() {

    lateinit var controller: ServiceController
        private set

    override fun onCreate() {
        super.onCreate()
        controller = ServiceController(this)
        if (controller.settings.value.autoStartAll) {
            controller.startAll()
        }
    }
}
