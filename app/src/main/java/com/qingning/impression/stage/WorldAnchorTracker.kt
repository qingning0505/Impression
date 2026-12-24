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
    private val inFlightAnchorIds = ConcurrentHashMap.newKeySet<String>()
    private var subscription: Cancellable? = null
    @Volatile
    private var started = false
    @Volatile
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
                        if (!started) return
                        val event = update.event
                        val anchor = update.anchor
                        // Dispatch onto the main-thread Stage scope so ECS Entity coordinate
                        // conversions never run off-thread or race with StageController.dispose().
                        scope.launch {
                            if (!started) return@launch
                            when (event) {
                                AnchorUpdate.Event.ADDED,
                                AnchorUpdate.Event.LOADED,
                                AnchorUpdate.Event.UPDATED,
                                -> upsert(anchor, isUpdate = event == AnchorUpdate.Event.UPDATED)

                                AnchorUpdate.Event.REMOVED -> {
                                    val id = anchor.anchorUUID.toString()
                                    poses.remove(id)
                                    AppGraph.diagnostics.record("WorldAnchor", "removed ${id.take(8)}")
                                }

                                else -> Unit
                            }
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
        inFlightAnchorIds.clear()
        worldRoot = null
    }

    fun pose(uuid: String): Pose3? = poses[uuid]

    fun markAnchorBound(uuidString: String) {
        inFlightAnchorIds.remove(uuidString)
    }

    suspend fun loadAll() {
        runCatching {
            when (val result = WorldTrackingManager.loadAnchor()) {
                is WorldTrackingResult.Success -> {
                    if (!started) return
                    val loaded = result.data.orEmpty()
                    val activeAnchorIds = AppGraph.marks.marks.value
                        .asSequence()
                        .filter { !it.done }
                        .mapNotNull { it.worldAnchorUuid }
                        .toSet()
                    val orphans = mutableListOf<WorldAnchor>()
                    var kept = 0
                    for (anchor in loaded) {
                        val id = anchor.anchorUUID.toString()
                        if (id in activeAnchorIds || id in inFlightAnchorIds) {
                            upsert(anchor, isUpdate = false)
                            kept++
                        } else {
                            orphans.add(anchor)
                        }
                    }
                    var pruned = 0
                    for (orphan in orphans) {
                        if (!started) break
                        val id = orphan.anchorUUID.toString()
                        // Re-check against live marks in case an anchor finished binding while a
                        // previous removeAnchor suspension was in flight.
                        if (id in inFlightAnchorIds ||
                            AppGraph.marks.marks.value.any { !it.done && it.worldAnchorUuid == id }
                        ) {
                            continue
                        }
                        pruned++
                        runCatching { WorldTrackingManager.removeAnchor(orphan.anchorUUID) }
                            .onFailure { Log.w(TAG, "prune orphan anchor failed for $id", it) }
                    }
                    AppGraph.diagnostics.record("WorldAnchor", "loaded $kept anchors pruned=$pruned")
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
        if (!started) return null
        val root = worldRoot ?: return null
        val stagePos = runCatching { root.convertPositionTo(worldRootPosition, null) }.getOrNull() ?: return null
        val stageRot = runCatching { root.convertRotationTo(worldRootRotation, null) }.getOrNull()
            ?.safeNormalized() ?: return null
        return runCatching {
            when (val result = WorldTrackingManager.createAnchor(stagePos, stageRot.toEulerAngles(), name)) {
                is WorldTrackingResult.Success -> {
                    val anchor = result.data ?: return null
                    if (!started) {
                        removePersistedWorldAnchor(anchor.anchorUUID)
                        return null
                    }
                    val id = anchor.anchorUUID.toString()
                    inFlightAnchorIds.add(id)
                    upsert(anchor, isUpdate = false)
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

    suspend fun removeSuspend(uuidString: String) {
        val uuid = runCatching { UUID.fromString(uuidString) }.getOrNull() ?: return
        inFlightAnchorIds.remove(uuidString)
        poses.remove(uuidString)
        removePersistedWorldAnchor(uuid)
    }

    fun remove(uuidString: String) {
        val uuid = runCatching { UUID.fromString(uuidString) }.getOrNull() ?: return
        inFlightAnchorIds.remove(uuidString)
        poses.remove(uuidString)
        scope.launch {
            removePersistedWorldAnchor(uuid)
        }
    }

    private fun upsert(anchor: WorldAnchor, isUpdate: Boolean) {
        if (!started) return
        val root = worldRoot
        val position = if (root != null) {
            runCatching { root.convertPositionFrom(anchor.transform.position, null) }.getOrNull() ?: return
        } else {
            anchor.transform.position
        }
        val rotation = (if (root != null) {
            runCatching { root.convertRotationFrom(anchor.transform.quaternion, null) }.getOrNull() ?: return
        } else {
            anchor.transform.quaternion
        }).safeNormalized()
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

    companion object {
        private const val TAG = "QingNing.WorldAnchor"

        /** Best-effort removal of a persisted OS WorldAnchor from any UI surface (Notebook or Stage). */
        internal suspend fun removePersistedAnchor(uuidString: String?) {
            val uuid = uuidString?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: return
            removePersistedWorldAnchor(uuid)
        }

        private suspend fun removePersistedWorldAnchor(uuid: UUID) {
            runCatching { WorldTrackingManager.removeAnchor(uuid) }
                .onFailure { Log.w(TAG, "removeAnchor failed for $uuid", it) }
        }
    }
}
