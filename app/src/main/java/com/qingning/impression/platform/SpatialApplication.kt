package com.qingning.impression.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.qingning.impression.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
