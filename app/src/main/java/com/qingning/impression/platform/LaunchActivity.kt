package com.qingning.impression.platform

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import androidx.core.app.ActivityCompat
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity
import com.qingning.impression.stage.MainPanelState

/** Runtime permission guarding every environment-sensing API (plane detection, mesh, anchors). */
internal const val SPATIAL_DATA_PERMISSION = "com.picovr.permission.SPATIAL_DATA"

internal fun Context.hasSpatialDataPermission(): Boolean =
    checkSelfPermission(SPATIAL_DATA_PERMISSION) == PackageManager.PERMISSION_GRANTED

/** Asks for spatial data access. Returns false when no Activity can host the system dialog. */
internal fun Context.requestSpatialDataPermission(requestCode: Int): Boolean {
    val activity = findActivity() ?: return false
    ActivityCompat.requestPermissions(activity, arrayOf(SPATIAL_DATA_PERMISSION), requestCode)
    return true
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

class LaunchActivity : SpatialLaunchActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Voice traces are captured on demand; ask once at launch so long-press never stalls.
        // Spatial data gates plane detection: without it the stage can never place a trace.
        val missing = buildList {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (!hasSpatialDataPermission()) {
                add(SPATIAL_DATA_PERMISSION)
            }
        }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), REQUEST_LAUNCH_PERMISSIONS)
    }

    /** B / menu toggles the one main panel, in both the shared window and the Stage. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_MENU) {
            MainPanelState.toggle()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private companion object {
        const val REQUEST_LAUNCH_PERMISSIONS = 1001
    }
}
