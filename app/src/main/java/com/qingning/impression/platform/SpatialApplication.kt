package com.qingning.impression.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.qingning.impression.AppGraph
import com.qingning.impression.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this)
        // Warm up the speech engine so the first long-press does not race its initialization.
        runCatching { AppGraph.asr.ensureInitialized() }
        launch(::mainApp)
    }
}
