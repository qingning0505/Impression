package com.qingning.impression.platform

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Bundle
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.core.app.ActivityCompat
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity
import com.qingning.impression.stage.MainPanelState
import com.qingning.impression.stage.StagePresence

/** Runtime permissions guarding environment sensing and the official gaze ray. */
internal const val SPATIAL_DATA_PERMISSION = "com.picovr.permission.SPATIAL_DATA"
internal const val EYE_TRACKING_PERMISSION = "com.picovr.permission.EYE_TRACKING"

internal fun Context.hasSpatialDataPermission(): Boolean =
    checkSelfPermission(SPATIAL_DATA_PERMISSION) == PackageManager.PERMISSION_GRANTED

internal fun Context.hasEyeTrackingPermission(): Boolean =
    checkSelfPermission(EYE_TRACKING_PERMISSION) == PackageManager.PERMISSION_GRANTED

/** Requests only missing Stage permissions in one system dialog. */
internal fun Context.requestStagePermissions(requestCode: Int): Boolean {
    val activity = findActivity() ?: return false
    val missing = buildList {
        if (!hasSpatialDataPermission()) add(SPATIAL_DATA_PERMISSION)
        if (!hasEyeTrackingPermission()) add(EYE_TRACKING_PERMISSION)
    }
    if (missing.isEmpty()) return true
    ActivityCompat.requestPermissions(activity, missing.toTypedArray(), requestCode)
    return true
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

class LaunchActivity : SpatialLaunchActivity() {

    private val backCallback = OnBackInvokedCallback {
        // Controller B/Y maps to Android back. Shared space consumes it so the system does not
        // close the window; Full Space uses the same key only to toggle the notebook window.
        if (StagePresence.active) {
            MainPanelState.applyVisible(!MainPanelState.isVisible)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            backCallback,
        )
        // Voice traces are captured on demand; ask once at launch so long-press never stalls.
        // Spatial data gates plane detection: without it the stage can never place a trace.
        val missing = buildList {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (!hasSpatialDataPermission()) {
                add(SPATIAL_DATA_PERMISSION)
            }
            if (!hasEyeTrackingPermission()) {
                add(EYE_TRACKING_PERMISSION)
            }
        }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), REQUEST_LAUNCH_PERMISSIONS)
    }

    override fun onDestroy() {
        onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback)
        super.onDestroy()
    }

    private companion object {
        const val REQUEST_LAUNCH_PERMISSIONS = 1001
    }
}
