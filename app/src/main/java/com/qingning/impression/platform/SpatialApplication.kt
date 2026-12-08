package com.qingning.impression.platform

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.util.Log
import coil.Coil
import coil.ImageLoader
import coil.decode.SvgDecoder
import com.pico.pps.sdk.base.IMatrixSdkLogBridge
import com.pico.pps.sdk.base.PPSSdkCore
import com.pico.spatial.ui.foundation.dsl.launch
import com.qingning.impression.AppGraph
import com.qingning.impression.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Coil.setImageLoader(
            ImageLoader.Builder(this)
                .components { add(SvgDecoder.Factory()) }
                .build(),
        )
        PPSSdkCore.enableLog(object : IMatrixSdkLogBridge {
            override fun onLog(tag: String, msg: String, tr: Throwable?) {
                if (tr == null) Log.d(tag, msg) else Log.e(tag, msg, tr)
            }
        })
        runCatching { PPSSdkCore.init() }
            .onSuccess { Log.i(TAG, "PPS core initialized") }
            .onFailure { Log.e(TAG, "PPS core initialization failed", it) }
        AppGraph.init(this)
        // Warm up the speech engine only when microphone permission is already granted so
        // first-run users without RECORD_AUDIO never get locked into a failed init state.
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            runCatching { AppGraph.asr.ensureInitialized() }
                .onFailure { Log.e(TAG, "ASR warm-up failed", it) }
        }
        launch(::mainApp)
    }

    private companion object {
        const val TAG = "QingNing.PPS"
    }
}
