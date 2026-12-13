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
import com.qingning.impression.AppGraph
import com.qingning.impression.stage.MainPanelState
import java.lang.ref.WeakReference

/** Runtime permissions guarding environment sensing, official gaze ray, and optional hand gestures. */
internal const val SPATIAL_DATA_PERMISSION = "com.picovr.permission.SPATIAL_DATA"
internal const val EYE_TRACKING_PERMISSION = "com.picovr.permission.EYE_TRACKING"
internal const val HAND_TRACKING_PERMISSION = "com.picovr.permission.HAND_TRACKING"

internal fun Context.hasSpatialDataPermission(): Boolean =
    checkSelfPermission(SPATIAL_DATA_PERMISSION) == PackageManager.PERMISSION_GRANTED

internal fun Context.hasEyeTrackingPermission(): Boolean =
    checkSelfPermission(EYE_TRACKING_PERMISSION) == PackageManager.PERMISSION_GRANTED

internal fun Context.hasHandTrackingPermission(): Boolean =
    checkSelfPermission(HAND_TRACKING_PERMISSION) == PackageManager.PERMISSION_GRANTED

internal fun Context.hasAudioPermission(): Boolean =
    checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** Entering Full Space requires spatial data and eye tracking; hand tracking and mic are optional. */
internal fun Context.hasStagePermissions(): Boolean =
    hasSpatialDataPermission() && hasEyeTrackingPermission()

private const val STAGE_PERMISSION_REQUEST_CODE = 1002
private const val AUDIO_PERMISSION_REQUEST_CODE = 1003

/** Requests missing Stage permissions (plus optional hand tracking for fist-open Notebook summon). */
internal fun Context.requestStagePermissions(onResult: (Boolean) -> Unit): Boolean {
    val activity = findActivity() ?: return false
    val missing = buildList {
        if (!hasSpatialDataPermission()) add(SPATIAL_DATA_PERMISSION)
        if (!hasEyeTrackingPermission()) add(EYE_TRACKING_PERMISSION)
        if (!hasHandTrackingPermission()) add(HAND_TRACKING_PERMISSION)
    }
    if (missing.isEmpty()) {
        onResult(true)
        return true
    }
    val launchActivity = activity as? LaunchActivity ?: return false
    launchActivity.onStagePermissionResult = onResult
    ActivityCompat.requestPermissions(activity, missing.toTypedArray(), STAGE_PERMISSION_REQUEST_CODE)
    return true
}

/** Requests microphone permission lazily when the user enables or uses voice-to-text. */
internal fun Context.requestAudioPermission(onResult: (Boolean) -> Unit): Boolean {
    val activity = findActivity() ?: return false
    if (hasAudioPermission()) {
        onResult(true)
        return true
    }
    val launchActivity = activity as? LaunchActivity ?: return false
    launchActivity.onAudioPermissionResult = onResult
    ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.RECORD_AUDIO), AUDIO_PERMISSION_REQUEST_CODE)
    return true
}

internal fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

class LaunchActivity : SpatialLaunchActivity() {

    internal var onStagePermissionResult: ((Boolean) -> Unit)? = null
    internal var onAudioPermissionResult: ((Boolean) -> Unit)? = null

    private val windowToken: Int = System.identityHashCode(this)

    private val backCallback = OnBackInvokedCallback {
        // Consume the system back event; Full Space handles controller B through its tracker.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        synchronized(liveActivities) {
            val iterator = liveActivities.iterator()
            while (iterator.hasNext()) {
                val existing = iterator.next().get()
                if (existing == null || existing.isFinishing || existing.isDestroyed) {
                    iterator.remove()
                } else if (existing !== this) {
                    // Enforce single Notebook window invariant even across launcher/tag mismatches.
                    AppGraph.diagnostics.record("Window", "closing duplicate LaunchActivity")
                    existing.finishAndRemoveTask()
                    iterator.remove()
                }
            }
            liveActivities.add(WeakReference(this))
        }
        MainPanelState.reportWindowCreated(windowToken)
        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            backCallback,
        )
    }

    override fun onStart() {
        super.onStart()
        MainPanelState.reportWindowVisible(windowToken, true)
    }

    override fun onResume() {
        super.onResume()
        MainPanelState.reportWindowVisible(windowToken, true)
    }

    override fun onStop() {
        MainPanelState.reportWindowVisible(windowToken, false)
        super.onStop()
    }

    override fun onDestroy() {
        synchronized(liveActivities) {
            liveActivities.removeAll { it.get() == null || it.get() === this }
        }
        MainPanelState.reportWindowDestroyed(windowToken)
        onStagePermissionResult = null
        onAudioPermissionResult = null
        onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback)
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == STAGE_PERMISSION_REQUEST_CODE) {
            // Optional HAND_TRACKING denial must never block entering Full Space.
            val granted = hasStagePermissions()
            val callback = onStagePermissionResult
            onStagePermissionResult = null
            callback?.invoke(granted)
        } else if (requestCode == AUDIO_PERMISSION_REQUEST_CODE) {
            val granted = hasAudioPermission()
            if (granted) {
                runCatching { AppGraph.asr.reinitialize() }
            }
            val callback = onAudioPermissionResult
            onAudioPermissionResult = null
            callback?.invoke(granted)
        }
    }

    companion object {
        private val liveActivities = mutableListOf<WeakReference<LaunchActivity>>()

        /** Fallback used during Notebook recall if closeWindowContainer leaves a minimized window alive. */
        internal fun finishAllForRecall() {
            synchronized(liveActivities) {
                val iterator = liveActivities.iterator()
                while (iterator.hasNext()) {
                    val activity = iterator.next().get()
                    if (activity == null || activity.isFinishing || activity.isDestroyed) {
                        iterator.remove()
                    } else {
                        activity.finishAndRemoveTask()
                        iterator.remove()
                    }
                }
            }
        }
    }
}
