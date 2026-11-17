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

/** Runtime permissions guarding environment sensing and the official gaze ray. */
internal const val SPATIAL_DATA_PERMISSION = "com.picovr.permission.SPATIAL_DATA"
internal const val EYE_TRACKING_PERMISSION = "com.picovr.permission.EYE_TRACKING"

internal fun Context.hasSpatialDataPermission(): Boolean =
    checkSelfPermission(SPATIAL_DATA_PERMISSION) == PackageManager.PERMISSION_GRANTED

internal fun Context.hasEyeTrackingPermission(): Boolean =
    checkSelfPermission(EYE_TRACKING_PERMISSION) == PackageManager.PERMISSION_GRANTED

/** Requests only missing Stage permissions in one system dialog. */
internal fun Context.requestStagePermissions(requestCode: Int, onResult: () -> Unit): Boolean {
    val activity = findActivity() ?: return false
    val missing = buildList {
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            add(Manifest.permission.RECORD_AUDIO)
        }
        if (!hasSpatialDataPermission()) add(SPATIAL_DATA_PERMISSION)
        if (!hasEyeTrackingPermission()) add(EYE_TRACKING_PERMISSION)
    }
    if (missing.isEmpty()) {
        onResult()
        return true
    }
    val launchActivity = activity as? LaunchActivity ?: return false
    launchActivity.onStagePermissionResult = onResult
    ActivityCompat.requestPermissions(activity, missing.toTypedArray(), requestCode)
    return true
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

class LaunchActivity : SpatialLaunchActivity() {

    internal var onStagePermissionResult: (() -> Unit)? = null

    private val backCallback = OnBackInvokedCallback {
        // Consume the system back event; Full Space handles controller B through its tracker.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            backCallback,
        )
    }

    override fun onDestroy() {
        onStagePermissionResult = null
        onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback)
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1002) {
            val callback = onStagePermissionResult
            onStagePermissionResult = null
            callback?.invoke()
        }
    }
}
