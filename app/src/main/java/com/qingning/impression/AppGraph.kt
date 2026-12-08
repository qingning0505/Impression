package com.qingning.impression

import android.app.Application
import android.content.Context
import com.qingning.impression.data.MarkStore
import com.qingning.impression.data.SettingsStore
import com.qingning.impression.data.StageDiagnostics
import com.qingning.impression.speech.AsrEngine
import java.io.File

/** Process-wide singletons, created once from [Application.onCreate]. */
object AppGraph {

    lateinit var marks: MarkStore
        private set

    lateinit var settings: SettingsStore
        private set

    lateinit var asr: AsrEngine
        private set

    val diagnostics: StageDiagnostics = StageDiagnostics()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val app = context.applicationContext as Application
            marks = MarkStore(File(app.filesDir, "impression-marks.json"))
            settings = SettingsStore(app)
            asr = AsrEngine(app)
            diagnostics.record("App", "initialized")
            initialized = true
        }
    }
}
