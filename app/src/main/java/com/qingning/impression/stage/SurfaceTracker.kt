package com.qingning.impression.stage

import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.AnchorUpdateSubscriber
import com.pico.spatial.sense.plane.PlaneAnchor
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.sense.plane.PlaneTrackingManager
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A detected real-world surface, expressed in the Stage coordinate space. */
internal data class PlaneSurface(
    val uuid: String,
    val position: Vector3,
    val rotation: Quat,
    val halfWidth: Float,
    val halfHeight: Float,
    val orientation: PlaneOrientation,
)

/** Where the gaze currently lands on a real surface. */
internal data class SurfaceHit(
    val surface: PlaneSurface,
    val point: Vector3,
    val normal: Vector3,
    val distance: Float,
    val rotation: Quat,
)

/**
 * Watches plane anchors and answers "where is the user looking" with a stable point on the surface.
 * Everything stays relative to the plane anchor, so a trace keeps sticking when the runtime refines
 * the plane.
 */
internal class SurfaceTracker(private val scope: CoroutineScope) {

    private val surfaces = LinkedHashMap<String, PlaneSurface>()
    private var subscription: Cancellable? = null
    private var started = false

    @Volatile
    var surfaceCount: Int = 0
        private set

    /** Bumped whenever the set of surfaces changes, so collider proxies can follow along. */
    @Volatile
    var version: Int = 0
        private set

    fun start() {
        if (started) return
        started = true
        subscription = PlaneTrackingManager.subscribeAnchorUpdate(
            object : AnchorUpdateSubscriber<PlaneAnchor> {
                override fun onUpdate(update: AnchorUpdate<PlaneAnchor>) {
                    when (update.event) {
                        AnchorUpdate.Event.ADDED,
                        AnchorUpdate.Event.UPDATED,
                        AnchorUpdate.Event.LOADED,
                        -> upsert(update.anchor)

                        AnchorUpdate.Event.REMOVED -> {
                            surfaces.remove(update.anchor.anchorUUID.toString())
                            surfaceCount = surfaces.size
                            version++
                        }

                        else -> Unit
                    }
                }
            }
        )
        PlaneTrackingManager.start()
        scope.launch {
            runCatching {
                PlaneTrackingManager.loadAllAnchors().forEach { upsert(it) }
            }
        }
    }

    fun stop() {
        if (!started) return
        started = false
        subscription?.cancel()
        subscription = null
        runCatching { PlaneTrackingManager.stop() }
        surfaces.clear()
        surfaceCount = 0
        version++
    }

    private fun upsert(anchor: PlaneAnchor) {
        // PlaneAnchor.transform is already expressed in the current Stage coordinate space.
        val transform = anchor.transform
        val position = transform.position
        val rotation = transform.quaternion
        val size = anchor.boundingBoxSize
        surfaces[anchor.anchorUUID.toString()] = PlaneSurface(
            uuid = anchor.anchorUUID.toString(),
            position = position,
            rotation = rotation,
            halfWidth = size.x / 2f * 1.02f,
            halfHeight = size.y / 2f * 1.02f,
            orientation = anchor.planeOrientation,
        )
        surfaceCount = surfaces.size
        version++
    }

    fun surface(uuid: String): PlaneSurface? = surfaces[uuid]

    fun all(): List<PlaneSurface> = surfaces.values.toList()

    /** The plane normal, always flipped so it points towards the viewer. */
    fun normalFor(surface: PlaneSurface, cameraPosition: Vector3): Vector3? {
        var normal = when (surface.orientation) {
            PlaneOrientation.HORIZONTAL_UPWARD -> Vector3.UP
            PlaneOrientation.HORIZONTAL_DOWNWARD -> Vector3.DOWN
            else -> surface.rotation.rotateVector(Vector3.FORWARD)
        }
        if (Vector3.dot(normal, cameraPosition - surface.position) < 0f) {
            normal = -normal
        }
        return normal.safeNormalized()
    }

    /**
     * Intersects the gaze ray with every known plane and returns the nearest surface point. The
     * hit normal is always flipped to face the viewer.
     */
    fun findHit(origin: Vector3, direction: Vector3, cameraPosition: Vector3, maxDistance: Float): SurfaceHit? {
        var best: SurfaceHit? = null
        for (surface in surfaces.values) {
            val normal = normalFor(surface, cameraPosition) ?: continue
            val denominator = Vector3.dot(direction, normal)
            if (abs(denominator) < 1e-4f) continue
            val t = Vector3.dot(surface.position - origin, normal) / denominator
            if (t < 0.15f || t > maxDistance) continue
            val point = origin + direction * t
            val local = surface.rotation.conjugate().rotateVector(point - surface.position)
            if (abs(local.x) > surface.halfWidth || abs(local.y) > surface.halfHeight) continue
            if (best == null || t < best.distance) {
                best = SurfaceHit(
                    surface = surface,
                    point = point,
                    normal = normal,
                    distance = t,
                    rotation = facingQuat(normal, upHintFor(normal, point, cameraPosition)),
                )
            }
        }
        return best
    }

    /**
     * Intersects the gaze ray with one known surface, clamping the point to the measured rectangle
     * instead of rejecting rays that land just outside it. Used when the system already reported
     * which surface the user is pointing at, so a slightly off head ray still finds a spot.
     */
    fun hitOn(
        surface: PlaneSurface,
        origin: Vector3,
        direction: Vector3,
        cameraPosition: Vector3,
        maxDistance: Float,
    ): SurfaceHit? {
        val normal = normalFor(surface, cameraPosition) ?: return null
        val denominator = Vector3.dot(direction, normal)
        if (abs(denominator) < 1e-4f) return null
        val t = Vector3.dot(surface.position - origin, normal) / denominator
        if (t < 0.15f || t > maxDistance) return null
        val local = surface.rotation.conjugate().rotateVector(origin + direction * t - surface.position)
        val clamped = Vector3(
            local.x.coerceIn(-surface.halfWidth, surface.halfWidth),
            local.y.coerceIn(-surface.halfHeight, surface.halfHeight),
            local.z,
        )
        val point = surface.position + surface.rotation.rotateVector(clamped)
        return SurfaceHit(
            surface = surface,
            point = point,
            normal = normal,
            distance = t,
            rotation = facingQuat(normal, upHintFor(normal, point, cameraPosition)),
        )
    }

    /**
     * Walls read like paper, so "up" stays world up. A table top instead reads away from the
     * viewer, otherwise the first line faces sideways.
     */
    private fun upHintFor(normal: Vector3, point: Vector3, cameraPosition: Vector3): Vector3 {
        if (abs(Vector3.dot(normal, Vector3.UP)) < 0.7f) return Vector3.UP
        val away = point - cameraPosition
        val flattened = away - normal * Vector3.dot(away, normal)
        return flattened.safeNormalized() ?: Vector3.UP
    }
}
