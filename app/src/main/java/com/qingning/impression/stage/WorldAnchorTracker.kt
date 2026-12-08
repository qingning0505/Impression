package com.qingning.impression.stage

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.AnchorUpdateSubscriber
import com.pico.spatial.sense.world.WorldAnchor
import com.pico.spatial.sense.world.WorldTrackingManager
import com.pico.spatial.sense.world.WorldTrackingResult
import com.qingning.impression.AppGraph
import com.qingning.impression.data.Pose3
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Manages real-world 6-DoF [WorldAnchor] instances for marks so they remain fixed to the same
 * physical spot even when the user recenters their headset view or re-opens Full Space.
 */
internal class WorldAnchorTracker(
    private val scope: CoroutineScope,
    private val onRecenterDetected: () -> Unit,
) {
    private val poses = ConcurrentHashMap<String, Pose3>()
    private var subscription: Cancellable? = null
    private var started = false
    private var worldRoot: Entity? = null

    fun attachTo(root: Entity) {
        worldRoot = root
    }

    fun start() {
        if (started) return
        started = true
        runCatching {
            subscription = WorldTrackingManager.subscribeAnchorUpdate(
                object : AnchorUpdateSubscriber<WorldAnchor> {
                    override fun onUpdate(update: AnchorUpdate<WorldAnchor>) {
                        when (update.event) {
                            AnchorUpdate.Event.ADDED,
                            AnchorUpdate.Event.LOADED,
                            AnchorUpdate.Event.UPDATED,
                            -> upsert(update.anchor, isUpdate = update.event == AnchorUpdate.Event.UPDATED)

                            AnchorUpdate.Event.REMOVED -> {
                                val id = update.anchor.anchorUUID.toString()
                                poses.remove(id)
                                AppGraph.diagnostics.record("WorldAnchor", "removed ${id.take(8)}")
                            }

                            else -> Unit
                        }
                    }
                },
            )
        }.onFailure {
            Log.w(TAG, "subscribeAnchorUpdate unavailable", it)
            AppGraph.diagnostics.record("WorldAnchor", "subscribe failed: ${it.message}")
        }
        scope.launch {
            loadAll()
        }
    }

    fun stop() {
        if (!started) return
        started = false
        subscription?.cancel()
        subscription = null
        poses.clear()
    }

    fun pose(uuid: String): Pose3? = poses[uuid]

    suspend fun loadAll() {
        runCatching {
            when (val result = WorldTrackingManager.loadAnchor()) {
                is WorldTrackingResult.Success -> {
                    val loaded = result.data.orEmpty()
                    loaded.forEach { upsert(it, isUpdate = false) }
                    AppGraph.diagnostics.record("WorldAnchor", "loaded ${loaded.size} anchors")
                }
                is WorldTrackingResult.Error -> {
                    AppGraph.diagnostics.record(
                        "WorldAnchor",
                        "loadAnchor err=${result.errorCode} ${result.errorMessage}",
                    )
                }
            }
        }.onFailure {
            Log.w(TAG, "loadAnchor failed", it)
            AppGraph.diagnostics.record("WorldAnchor", "loadAnchor ex=${it.message}")
        }
    }

    /** Creates a persisted WorldAnchor at the mark's Stage-space contact pose. */
    suspend fun createForMark(
        worldRootPosition: Vector3,
        worldRootRotation: Quat,
        name: String,
    ): String? {
        val root = worldRoot
        val stagePos = root?.convertPositionTo(worldRootPosition, null) ?: worldRootPosition
        val stageRot = (root?.convertRotationTo(worldRootRotation, null) ?: worldRootRotation)
            .safeNormalized()
        return runCatching {
            when (val result = WorldTrackingManager.createAnchor(stagePos, stageRot.toEulerAngles(), name)) {
                is WorldTrackingResult.Success -> {
                    val anchor = result.data ?: return null
                    upsert(anchor, isUpdate = false)
                    val id = anchor.anchorUUID.toString()
                    AppGraph.diagnostics.record("WorldAnchor", "created ${id.take(8)} name=$name")
                    id
                }
                is WorldTrackingResult.Error -> {
                    AppGraph.diagnostics.record(
                        "WorldAnchor",
                        "createAnchor err=${result.errorCode} ${result.errorMessage}",
                    )
                    null
                }
            }
        }.onFailure {
            Log.w(TAG, "createAnchor failed", it)
            AppGraph.diagnostics.record("WorldAnchor", "createAnchor ex=${it.message}")
        }.getOrNull()
    }

    fun remove(uuidString: String) {
        val uuid = runCatching { UUID.fromString(uuidString) }.getOrNull() ?: return
        poses.remove(uuidString)
        scope.launch {
            runCatching { WorldTrackingManager.removeAnchor(uuid) }
                .onFailure { Log.w(TAG, "removeAnchor failed for $uuidString", it) }
        }
    }

    private fun upsert(anchor: WorldAnchor, isUpdate: Boolean) {
        val root = worldRoot
        val position = root?.convertPositionFrom(anchor.transform.position, null) ?: anchor.transform.position
        val rotation = (root?.convertRotationFrom(anchor.transform.quaternion, null) ?: anchor.transform.quaternion)
            .safeNormalized()
        val id = anchor.anchorUUID.toString()
        val previous = poses.put(id, Pose3(position, rotation))
        if (isUpdate && previous != null) {
            val shift = distanceBetween(previous.position, position)
            val rotDot = kotlin.math.abs(
                previous.rotation.x * rotation.x +
                    previous.rotation.y * rotation.y +
                    previous.rotation.z * rotation.z +
                    previous.rotation.w * rotation.w,
            )
            // A large coherent jump in a WorldAnchor's Stage transform indicates a headset recenter.
            if (shift > 0.12f || rotDot < 0.985f) {
                AppGraph.diagnostics.record(
                    "WorldAnchor",
                    "jump ${id.take(8)} d=${"%.3f".format(shift)} rotDot=${"%.3f".format(rotDot)}",
                )
                onRecenterDetected()
            }
        }
    }

    private companion object {
        const val TAG = "QingNing.WorldAnchor"
    }
}
