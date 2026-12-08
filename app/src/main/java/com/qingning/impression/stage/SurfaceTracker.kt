package com.qingning.impression.stage

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.AnchorUpdateSubscriber
import com.pico.spatial.sense.plane.PlaneAnchor
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.sense.plane.PlaneTrackingManager
import com.qingning.impression.AppGraph
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * A detected real-world surface.
 *
 * The plane's real footprint comes from the anchor mesh, not from the anchor transform: the local
 * frame of a plane anchor does not promise which axis carries the normal, so the normal and the
 * in-plane extent are fitted from the vertices and then rotated into the Stage space.
 */
internal data class PlaneSurface(
    val uuid: String,
    val anchorPosition: Vector3,
    val anchorRotation: Quat,
    val center: Vector3,
    val normal: Vector3,
    val axisU: Vector3,
    val axisV: Vector3,
    val halfWidth: Float,
    val halfHeight: Float,
    val orientation: PlaneOrientation,
)

/** A gaze hit; the current creation path accepts measured surfaces only. */
internal data class SurfaceHit(
    val surface: PlaneSurface?,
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

    private val surfaces = ConcurrentHashMap<String, PlaneSurface>()
    private val recenterPendingUuids = ConcurrentHashMap.newKeySet<String>()
    private var subscription: Cancellable? = null
    private var started = false
    private var worldRoot: Entity? = null

    fun attachTo(root: Entity) {
        worldRoot = root
    }

    /** Marks all tracked surfaces so the next plane update accepts post-recenter coordinates. */
    fun onRecenterDetected() {
        recenterPendingUuids.addAll(surfaces.keys)
        AppGraph.diagnostics.record("Plane", "recenter detected; unlocked ${surfaces.size} plane frames")
    }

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
        val transform = anchor.transform
        val root = worldRoot
        // Plane anchors, HMD, eyes and controllers must all use the same Stage-root space.
        val position = root?.convertPositionFrom(transform.position, null) ?: transform.position
        val rotation = (root?.convertRotationFrom(transform.quaternion, null) ?: transform.quaternion)
            .safeNormalized()
        val uuid = anchor.anchorUUID.toString()
        val previous = surfaces[uuid]
        val fit = fitPlane(anchor.vertices, anchor.indices)
        val incoming =
            if (fit != null) {
                PlaneSurface(
                    uuid = uuid,
                    anchorPosition = position,
                    anchorRotation = rotation,
                    center = position + rotation.rotateVector(fit.center),
                    normal = rotation.rotateVector(fit.normal).safeNormalized() ?: Vector3.UP,
                    axisU = rotation.rotateVector(fit.axisU).safeNormalized() ?: Vector3.RIGHT,
                    axisV = rotation.rotateVector(fit.axisV).safeNormalized() ?: Vector3.FORWARD,
                    halfWidth = fit.halfWidth * 1.02f,
                    halfHeight = fit.halfHeight * 1.02f,
                    orientation = anchor.planeOrientation,
                )
            } else {
                fallbackSurface(anchor, position, rotation, previous?.normal)
            }
        val acceptRecenter = recenterPendingUuids.remove(uuid)
        val stabilized = if (previous != null) {
            stabilizePlaneUpdate(previous, incoming, acceptRecenter = acceptRecenter)
        } else {
            incoming
        }
        if (previous != null) {
            val rawDepthShift = abs(Vector3.dot(previous.anchorPosition - incoming.center, previous.normal))
            if (rawDepthShift >= 0.004f) {
                val appliedShift = abs(Vector3.dot(previous.anchorPosition - stabilized.center, previous.normal))
                AppGraph.diagnostics.record(
                    "Plane",
                    "upd ${uuid.take(8)} rawDz=${"%.4f".format(rawDepthShift)} appliedDz=${"%.4f".format(appliedShift)} recenter=$acceptRecenter",
                )
            }
        }
        surfaces[uuid] = stabilized
        surfaceCount = surfaces.size
        version++
    }

    /** Used only when an anchor arrives without usable mesh data. */
    private fun fallbackSurface(
        anchor: PlaneAnchor,
        position: Vector3,
        rotation: Quat,
        previousNormal: Vector3? = null,
    ): PlaneSurface {
        val size = anchor.boundingBoxSize
        val normal =
            previousNormal?.safeNormalized() ?: when (anchor.planeOrientation) {
                PlaneOrientation.HORIZONTAL_UPWARD -> Vector3.UP
                PlaneOrientation.HORIZONTAL_DOWNWARD -> Vector3.DOWN
                else -> rotation.rotateVector(Vector3.FORWARD).safeNormalized() ?: Vector3.FORWARD
            }
        val u = pickPerpendicular(normal)
        return PlaneSurface(
            uuid = anchor.anchorUUID.toString(),
            anchorPosition = position,
            anchorRotation = rotation,
            center = position,
            normal = normal,
            axisU = u,
            axisV = Vector3.cross(normal, u).safeNormalized() ?: Vector3.RIGHT,
            halfWidth = max(size.x, 0.05f) / 2f,
            halfHeight = max(size.y, 0.05f) / 2f,
            orientation = anchor.planeOrientation,
        )
    }

    private fun pickPerpendicular(normal: Vector3): Vector3 {
        val hint = if (abs(normal.y) < 0.9f) Vector3.UP else Vector3.FORWARD
        val projected = hint - normal * Vector3.dot(hint, normal)
        return projected.safeNormalized() ?: Vector3.RIGHT
    }

    fun surface(uuid: String): PlaneSurface? = surfaces[uuid]

    fun all(): List<PlaneSurface> = surfaces.values.toList()

    /** The plane normal, oriented outward according to the reported orientation. */
    fun normalFor(surface: PlaneSurface, cameraPosition: Vector3): Vector3? {
        var normal = surface.normal
        when (surface.orientation) {
            PlaneOrientation.HORIZONTAL_UPWARD -> if (Vector3.dot(normal, Vector3.UP) < 0f) normal = -normal
            PlaneOrientation.HORIZONTAL_DOWNWARD -> if (Vector3.dot(normal, Vector3.DOWN) < 0f) normal = -normal
            else -> if (Vector3.dot(normal, cameraPosition - surface.center) < 0f) normal = -normal
        }
        return normal.safeNormalized()
    }

    /**
     * Intersects the gaze ray with every known plane and returns the nearest surface point. The
     * hit normal is always oriented towards the viewer.
     */
    fun findHit(origin: Vector3, direction: Vector3, cameraPosition: Vector3, maxDistance: Float): SurfaceHit? {
        var best: SurfaceHit? = null
        for (surface in surfaces.values) {
            val normal = normalFor(surface, cameraPosition) ?: continue
            val denominator = Vector3.dot(direction, normal)
            if (abs(denominator) < 1e-4f) continue
            val t = Vector3.dot(surface.center - origin, normal) / denominator
            if (t < 0.1f || t > maxDistance) continue
            val point = origin + direction * t
            val delta = point - surface.center
            if (abs(Vector3.dot(delta, surface.axisU)) > surface.halfWidth) continue
            if (abs(Vector3.dot(delta, surface.axisV)) > surface.halfHeight) continue
            if (best == null || t < best.distance) {
                best = SurfaceHit(
                    surface = surface,
                    point = point,
                    normal = normal,
                    distance = t,
                    rotation = facingQuat(normal, surfaceUpHint(normal, point, cameraPosition)),
                )
            }
        }
        return best
    }

    /**
     * Intersects the gaze ray with one known surface, clamping the point to the measured rectangle
     * instead of rejecting rays that land just outside it. Used when the system already reported
     * which surface the user is pointing at, so a slightly off eye ray still finds a spot.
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
        val t = Vector3.dot(surface.center - origin, normal) / denominator
        if (t < 0.1f || t > maxDistance) return null
        val raw = origin + direction * t - surface.center
        val u = Vector3.dot(raw, surface.axisU).coerceIn(-surface.halfWidth, surface.halfWidth)
        val v = Vector3.dot(raw, surface.axisV).coerceIn(-surface.halfHeight, surface.halfHeight)
        val point = surface.center + surface.axisU * u + surface.axisV * v
        return SurfaceHit(
            surface = surface,
            point = point,
            normal = normal,
            distance = t,
            rotation = facingQuat(normal, surfaceUpHint(normal, point, cameraPosition)),
        )
    }

    /** Projects a runtime pointer hit onto its measured surface when it is within tolerance. */
    fun hitAt(surface: PlaneSurface, point: Vector3, cameraPosition: Vector3): SurfaceHit? {
        val normal = normalFor(surface, cameraPosition) ?: return null
        val delta = point - surface.center
        val signedDistance = Vector3.dot(delta, normal)
        val u = Vector3.dot(delta, surface.axisU)
        val v = Vector3.dot(delta, surface.axisV)
        if (!signedDistance.isFinite() || !u.isFinite() || !v.isFinite()) return null
        if (abs(signedDistance) > 0.1f ||
            abs(u) > surface.halfWidth + 0.03f ||
            abs(v) > surface.halfHeight + 0.03f
        ) return null
        val contact = point - normal * signedDistance
        return SurfaceHit(
            surface = surface,
            point = contact,
            normal = normal,
            distance = distanceBetween(cameraPosition, contact),
            rotation = facingQuat(normal, surfaceUpHint(normal, contact, cameraPosition)),
        )
    }

    /** Rebuilds only the contact point; legacy marks keep their stored creation rotation. */
    fun positionOn(surface: PlaneSurface, u: Float, v: Float): Vector3 =
        surface.center + surface.axisU * u + surface.axisV * v

    // --------------------------------------------------------------- plane fit

    private class PlaneFit(
        val center: Vector3,
        val normal: Vector3,
        val axisU: Vector3,
        val axisV: Vector3,
        val halfWidth: Float,
        val halfHeight: Float,
    )

    /**
     * Fits a plane to the anchor-local triangle mesh using [planeNormalFromMesh] (never assuming
     * vertices are ordered around a polygon boundary) and measures the footprint along two
     * orthonormal in-plane axes.
     */
    private fun fitPlane(vertices: List<Vector3>, indices: List<Int>): PlaneFit? {
        if (vertices.size < 3) return null
        var cx = 0f
        var cy = 0f
        var cz = 0f
        for (vertex in vertices) {
            cx += vertex.x
            cy += vertex.y
            cz += vertex.z
        }
        val count = vertices.size.toFloat()
        val center = Vector3(cx / count, cy / count, cz / count)
        val normal = planeNormalFromMesh(vertices, indices) ?: return null

        var bestLength = 0f
        var axisU = Vector3.ZERO
        fun considerSpan(delta: Vector3) {
            val flattened = delta - normal * Vector3.dot(delta, normal)
            val length = flattened.length()
            if (length > bestLength) {
                bestLength = length
                axisU = flattened / length
            }
        }
        if (indices.size >= 3) {
            var index = 0
            while (index + 2 < indices.size) {
                val i0 = indices[index]
                val i1 = indices[index + 1]
                val i2 = indices[index + 2]
                index += 3
                if (i0 in vertices.indices && i1 in vertices.indices && i2 in vertices.indices) {
                    considerSpan(vertices[i1] - vertices[i0])
                    considerSpan(vertices[i2] - vertices[i1])
                    considerSpan(vertices[i0] - vertices[i2])
                }
            }
        }
        if (bestLength < 1e-4f) {
            val first = vertices.first()
            for (vertex in vertices) considerSpan(vertex - first)
        }
        if (bestLength < 1e-4f) return null
        val axisV = Vector3.cross(normal, axisU).safeNormalized() ?: return null

        var halfWidth = 0f
        var halfHeight = 0f
        for (point in vertices) {
            val delta = point - center
            halfWidth = max(halfWidth, abs(Vector3.dot(delta, axisU)))
            halfHeight = max(halfHeight, abs(Vector3.dot(delta, axisV)))
        }
        return PlaneFit(
            center = center,
            normal = normal,
            axisU = axisU,
            axisV = axisV,
            halfWidth = max(halfWidth, 0.01f),
            halfHeight = max(halfHeight, 0.01f),
        )
    }
}
