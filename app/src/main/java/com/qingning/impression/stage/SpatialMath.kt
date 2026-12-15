package com.qingning.impression.stage

import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.qingning.impression.data.Mark
import com.qingning.impression.data.Pose3
import com.qingning.impression.data.SurfaceKind
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal const val SURFACE_OFFSET = 0.010f
internal const val VOICE_NORMAL_OFFSET = 0.020f
internal const val MARK_COLLAPSE_DISTANCE = 3f
internal const val TABLETOP_TILT_DEGREES = 32f
internal const val TABLETOP_TILT_LIFT = 0.055f
internal const val WALL_COLLAPSED_PANEL_OFFSET = 0.003f
internal const val ANCHOR_BASE_OFFSET = 0.0042f

/**
 * Anchors the live voice-transcription capsule directly at the landing point (0 cm vertical
 * offset, slightly off the surface along its normal) so captions appear right where the mark card
 * will replace it upon release without sticking to the user's face.
 */
internal fun voicePanelPose(
    hitPoint: Vector3,
    hitNormal: Vector3,
    hitRotation: Quat,
): Pair<Vector3, Quat> = (hitPoint + hitNormal * VOICE_NORMAL_OFFSET) to hitRotation

internal fun shouldCollapseMark(distance: Float): Boolean =
    distance.isFinite() && distance > MARK_COLLAPSE_DISTANCE

internal fun shouldAutoCollapseMark(distance: Float, newlyCreated: Boolean): Boolean =
    !newlyCreated && shouldCollapseMark(distance)

internal fun Vector3.safeNormalized(): Vector3? {
    val length = sqrt(x * x + y * y + z * z)
    return if (!length.isFinite() || length < 1e-5f) null else Vector3(x / length, y / length, z / length)
}

internal fun Quat.safeNormalized(): Quat {
    val len = sqrt(x * x + y * y + z * z + w * w)
    return if (!len.isFinite() || len < 1e-6f) Quat(0f, 0f, 0f, 1f) else Quat(x / len, y / len, z / len, w / len)
}

/** Shortest-arc quaternion rotating unit vector [from] onto [to] without adding in-plane twist. */
internal fun rotationBetween(from: Vector3, to: Vector3): Quat {
    val a = from.safeNormalized() ?: return Quat(0f, 0f, 0f, 1f)
    val b = to.safeNormalized() ?: return Quat(0f, 0f, 0f, 1f)
    val dot = Vector3.dot(a, b).coerceIn(-1f, 1f)
    if (dot > 0.999999f) return Quat(0f, 0f, 0f, 1f)
    if (dot < -0.999999f) {
        val ortho = Vector3.cross(a, if (abs(a.y) < 0.9f) Vector3.UP else Vector3.RIGHT)
            .safeNormalized() ?: Vector3.RIGHT
        return Quat(ortho.x, ortho.y, ortho.z, 0f)
    }
    val cross = Vector3.cross(a, b)
    val w = 1f + dot
    val len = sqrt(cross.x * cross.x + cross.y * cross.y + cross.z * cross.z + w * w)
    return if (len < 1e-6f) {
        Quat(0f, 0f, 0f, 1f)
    } else {
        Quat(cross.x / len, cross.y / len, cross.z / len, w / len)
    }
}

/**
 * Fits a plane normal from an indexed triangle mesh (consistent with [PlaneAnchor.vertices] and
 * [PlaneAnchor.indices]), aligning triangle face normals so mixed winding cannot cancel out, and
 * falling back to unordered 3-point fitting when indices are unavailable.
 */
internal fun planeNormalFromMesh(vertices: List<Vector3>, indices: List<Int>): Vector3? {
    if (vertices.size < 3) return null
    if (indices.size >= 3) {
        var reference: Vector3? = null
        var nx = 0f
        var ny = 0f
        var nz = 0f
        var index = 0
        while (index + 2 < indices.size) {
            val i0 = indices[index]
            val i1 = indices[index + 1]
            val i2 = indices[index + 2]
            index += 3
            if (i0 !in vertices.indices || i1 !in vertices.indices || i2 !in vertices.indices) continue
            val face = Vector3.cross(vertices[i1] - vertices[i0], vertices[i2] - vertices[i0])
            if (face.length() < 1e-6f) continue
            val oriented = if (reference != null && Vector3.dot(face, reference) < 0f) -face else face
            if (reference == null) reference = oriented
            nx += oriented.x
            ny += oriented.y
            nz += oriented.z
        }
        Vector3(nx, ny, nz).safeNormalized()?.let { return it }
    }
    return planeNormalFromVertices(vertices)
}

/** Plane vertices are mesh points, not necessarily an ordered polygon boundary. */
internal fun planeNormalFromVertices(vertices: List<Vector3>): Vector3? {
    val first = vertices.firstOrNull() ?: return null
    val second = vertices.maxByOrNull { (it - first).length() } ?: return null
    val baseline = second - first
    if (baseline.length() < 1e-5f) return null
    val third = vertices.maxByOrNull { Vector3.cross(baseline, it - first).length() }
        ?: return null
    return Vector3.cross(baseline, third - first).safeNormalized()
}

internal fun projectOntoPlane(point: Vector3, center: Vector3, normal: Vector3): Vector3 {
    val unitNormal = normal.safeNormalized() ?: return point
    return point - unitNormal * Vector3.dot(point - center, unitNormal)
}

/** Builds a unit quaternion from three orthonormal basis vectors (columns X, Y, Z). */
internal fun quatFromBasis(xAxis: Vector3, yAxis: Vector3, zAxis: Vector3): Quat {
    val m00 = xAxis.x
    val m01 = yAxis.x
    val m02 = zAxis.x
    val m10 = xAxis.y
    val m11 = yAxis.y
    val m12 = zAxis.y
    val m20 = xAxis.z
    val m21 = yAxis.z
    val m22 = zAxis.z
    val trace = m00 + m11 + m22
    return when {
        trace > 0f -> {
            val s = sqrt(trace + 1f) * 2f
            Quat((m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s, 0.25f * s)
        }
        m00 > m11 && m00 > m22 -> {
            val s = sqrt(1f + m00 - m11 - m22) * 2f
            Quat(0.25f * s, (m01 + m10) / s, (m02 + m20) / s, (m21 - m12) / s)
        }
        m11 > m22 -> {
            val s = sqrt(1f + m11 - m00 - m22) * 2f
            Quat((m01 + m10) / s, 0.25f * s, (m12 + m21) / s, (m02 - m20) / s)
        }
        else -> {
            val s = sqrt(1f + m22 - m00 - m11) * 2f
            Quat((m02 + m20) / s, (m12 + m21) / s, 0.25f * s, (m10 - m01) / s)
        }
    }
}

/**
 * Rotation whose local +Z points along [normal] (the panel front faces the viewer) and whose local
 * +Y is as close as possible to [upHint].
 */
internal fun facingQuat(normal: Vector3, upHint: Vector3): Quat {
    val z = normal.safeNormalized() ?: Vector3.FORWARD
    var y = upHint - z * Vector3.dot(upHint, z)
    if (y.length() < 1e-4f) {
        val fallback = if (abs(z.y) < 0.9f) Vector3.UP else Vector3.RIGHT
        y = fallback - z * Vector3.dot(fallback, z)
    }
    val yAxis = y.safeNormalized() ?: Vector3.UP
    val xAxis = Vector3.cross(yAxis, z).safeNormalized() ?: Vector3.RIGHT
    val realY = Vector3.cross(z, xAxis)
    return quatFromBasis(xAxis, realY, z)
}

/**
 * Creation-time fallback text direction. Walls stay upright; horizontal surfaces use the
 * direction from the creator to the contact point. The result is stored with the mark.
 */
internal fun surfaceUpHint(normal: Vector3, point: Vector3, cameraPosition: Vector3): Vector3 {
    if (abs(Vector3.dot(normal, Vector3.UP)) < 0.7f) return Vector3.UP
    val awayFromCreator = point - cameraPosition
    val projected = awayFromCreator - normal * Vector3.dot(awayFromCreator, normal)
    return projected.safeNormalized() ?: Vector3.BACK
}

/** Project the creation-time head heading onto the floor, even when looking straight down. */
internal fun floorUpFromHead(normal: Vector3, headForward: Vector3, headUp: Vector3, fallback: Vector3): Vector3 {
    val n = normal.safeNormalized() ?: return fallback
    fun project(direction: Vector3): Vector3? =
        (direction - n * Vector3.dot(direction, n)).safeNormalized()
    return project(headForward) ?: project(headUp) ?: fallback
}

internal fun distanceBetween(a: Vector3, b: Vector3): Float = (a - b).length()

/**
 * Re-aligns a creation-time panel rotation so the panel is exactly parallel to the plane as it is
 * measured now. The panel keeps the side it faced at creation; vertical surfaces always stay
 * upright against gravity so an OBB 90-degree refit on a wall can never turn a mark sideways,
 * while horizontal surfaces preserve their stored in-plane heading.
 */
internal fun alignToSurface(saved: Quat, planeNormal: Vector3): Quat {
    var normal = planeNormal.safeNormalized() ?: return saved
    if (Vector3.dot(normal, saved.rotateVector(Vector3.FORWARD)) < 0f) normal = -normal
    val upHint = if (abs(Vector3.dot(normal, Vector3.UP)) < 0.7f) {
        Vector3.UP
    } else {
        saved.rotateVector(Vector3.UP)
    }
    return facingQuat(normal, upHint)
}

internal const val PLANE_DEPTH_DEADBAND = 0.015f
internal const val PLANE_NORMAL_DEADBAND_COS = 0.9994f // ~2 degrees

/**
 * Stabilizes an updated [PlaneSurface] against non-physical OBB axis swaps, centroid shifts, and
 * high-frequency normal-depth jitter ("back-and-forth" wall oscillation).
 *
 * When the runtime expands or refits the same physical plane:
 * - In-plane OBB twist (+/-90 or 180 deg) and sideways centroid drift are stripped.
 * - Normal-depth jitter smaller than [PLANE_DEPTH_DEADBAND] (15 mm) with tilt < ~2 deg holds the
 *   previous plane depth and normal steady so wall marks stop oscillating forward and backward.
 * - If [acceptRecenter] is true (e.g. after a detected coordinate recenter), the updated anchor
 *   frame is accepted directly instead of holding pre-recenter coordinates.
 */
internal fun stabilizePlaneUpdate(
    previous: PlaneSurface,
    incoming: PlaneSurface,
    acceptRecenter: Boolean = false,
): PlaneSurface {
    val alignedNormal = if (Vector3.dot(previous.normal, incoming.normal) < 0f) {
        -incoming.normal
    } else {
        incoming.normal
    }
    if (acceptRecenter) {
        return incoming.copy(normal = alignedNormal)
    }
    val normalDot = Vector3.dot(previous.normal, alignedNormal).coerceIn(-1f, 1f)
    val deltaPrev = previous.anchorPosition - incoming.center
    val normalShift = abs(Vector3.dot(deltaPrev, alignedNormal))
    val inPlaneU = abs(Vector3.dot(deltaPrev, incoming.axisU))
    val inPlaneV = abs(Vector3.dot(deltaPrev, incoming.axisV))
    val samePhysicalPlane = normalDot > 0.94f &&
        normalShift < 0.25f &&
        inPlaneU <= incoming.halfWidth + 0.35f &&
        inPlaneV <= incoming.halfHeight + 0.35f
    if (!samePhysicalPlane) {
        return incoming.copy(normal = alignedNormal)
    }
    // Suppress millimeter-scale normal/depth oscillation when the plane has not materially moved.
    if (normalShift < PLANE_DEPTH_DEADBAND && normalDot >= PLANE_NORMAL_DEADBAND_COS) {
        val stabilizedCenter = projectOntoPlane(incoming.center, previous.anchorPosition, previous.normal)
        return incoming.copy(
            anchorPosition = previous.anchorPosition,
            anchorRotation = previous.anchorRotation,
            center = stabilizedCenter,
            normal = previous.normal,
        )
    }
    val swing = rotationBetween(previous.normal, alignedNormal)
    val stabilizedRotation = (swing * previous.anchorRotation).safeNormalized()
    val stabilizedPosition = projectOntoPlane(previous.anchorPosition, incoming.center, alignedNormal)
    return incoming.copy(
        anchorPosition = stabilizedPosition,
        anchorRotation = stabilizedRotation,
        normal = alignedNormal,
    )
}

/**
 * Resolves a mark's display position and rotation across the 5-tier spatial fallback chain:
 * 1. Live 6-DoF WorldAnchor (keeps marks locked across headset recentering).
 * 2. Plane-local pose relative to the stabilized plane anchor.
 * 3. Legacy in-plane (u, v) recovery on the tracked plane.
 * 4. Saved world pose for a surface-anchored mark when its plane is not currently tracked.
 * 5. Saved free-air world pose.
 */
internal fun resolveMarkPose(
    mark: Mark,
    surface: PlaneSurface?,
    anchorPose: Pose3?,
): Pair<Vector3, Quat> {
    if (anchorPose != null) {
        val nearSurface = surface != null &&
            abs(Vector3.dot(anchorPose.position - surface.anchorPosition, surface.normal)) < 0.12f
        val rotation = if (nearSurface) {
            alignToSurface(anchorPose.rotation, surface.normal)
        } else {
            alignToSurface(anchorPose.rotation, anchorPose.rotation.rotateVector(Vector3.FORWARD))
        }
        val contact = if (nearSurface &&
            abs(Vector3.dot(anchorPose.position - surface.anchorPosition, surface.normal)) < 0.04f
        ) {
            projectOntoPlane(anchorPose.position, surface.anchorPosition, surface.normal)
        } else {
            anchorPose.position
        }
        return (contact + rotation.rotateVector(Vector3(0f, 0f, SURFACE_OFFSET))) to rotation
    }
    val local = mark.localPose
    if (surface != null && local != null) {
        val savedRotation = surface.anchorRotation * local.rotation
        val legacyOffset = mark.planePose?.offset ?: 0f
        val savedPosition =
            surface.anchorPosition + surface.anchorRotation.rotateVector(local.position)
        val savedContact = savedPosition - savedRotation.rotateVector(Vector3(0f, 0f, legacyOffset))
        val contact = projectOntoPlane(savedContact, surface.anchorPosition, surface.normal)
        val rotation = alignToSurface(savedRotation, surface.normal)
        val position = contact + rotation.rotateVector(Vector3(0f, 0f, SURFACE_OFFSET))
        return position to rotation
    }
    val plane = mark.planePose
    if (surface != null && plane != null) {
        val rotation = alignToSurface(mark.worldPose.rotation, surface.normal)
        val contact = surface.center + surface.axisU * plane.u + surface.axisV * plane.v
        return (contact + rotation.rotateVector(Vector3(0f, 0f, SURFACE_OFFSET))) to rotation
    }
    if (mark.surfaceUuid != null) {
        val legacyOffset = mark.planePose?.offset ?: 0f
        val rotation = alignToSurface(mark.worldPose.rotation, mark.worldPose.rotation.rotateVector(Vector3.FORWARD))
        val position = mark.worldPose.position -
            mark.worldPose.rotation.rotateVector(Vector3(0f, 0f, legacyOffset)) +
            rotation.rotateVector(Vector3(0f, 0f, SURFACE_OFFSET))
        return position to rotation
    }
    return mark.worldPose.position to mark.worldPose.rotation
}

/** True when a mark's front normal points predominantly upward (tabletops and floors). */
internal fun isHorizontalUpwardRotation(rotation: Quat): Boolean =
    rotation.rotateVector(Vector3.FORWARD).y > 0.7f

/** Classifies a measured hit surface into a calm human-readable category. */
internal fun classifySurfaceKind(surface: PlaneSurface?, normal: Vector3): SurfaceKind {
    if (surface == null) return SurfaceKind.AIR
    return when {
        normal.y > 0.7f -> if (surface.center.y > 0.25f) SurfaceKind.TABLE else SurfaceKind.FLOOR
        normal.y < -0.7f -> SurfaceKind.CEILING
        else -> SurfaceKind.WALL
    }
}

/**
 * Computes the flush surface pose for a mark's 3D Dewdrop Anchor (origin sits directly on the
 * physical surface contact plane with local +Z rising outward along the surface normal).
 */
internal fun resolveAnchorBasePose(
    surfacePosition: Vector3,
    surfaceRotation: Quat,
): Pair<Vector3, Quat> {
    val normal = surfaceRotation.rotateVector(Vector3.FORWARD)
    val contact = surfacePosition - normal * SURFACE_OFFSET
    return (contact + normal * ANCHOR_BASE_OFFSET) to surfaceRotation
}

/**
 * Computes the final AttachmentPanel pose from its surface-anchored pose:
 * - Collapsed marks sit flush behind their rising 3D dewdrop anchor as a quiet interactive halo.
 * - Expanded marks on horizontal tabletops tilt ergonomically toward the viewer by
 *   [TABLETOP_TILT_DEGREES] and lift by [TABLETOP_TILT_LIFT] over their 3D crystal pedestal so
 *   sitting users read them effortlessly without foreshortening or tabletop clipping.
 * - Expanded wall/ceiling marks stay flush parallel to their surface.
 */
internal fun resolvePanelDisplayPose(
    surfacePosition: Vector3,
    surfaceRotation: Quat,
    expanded: Boolean,
): Pair<Vector3, Quat> {
    val normal = surfaceRotation.rotateVector(Vector3.FORWARD)
    val contact = surfacePosition - normal * SURFACE_OFFSET
    if (!expanded) {
        return (contact + normal * WALL_COLLAPSED_PANEL_OFFSET) to surfaceRotation
    }
    if (isHorizontalUpwardRotation(surfaceRotation)) {
        val halfRad = Math.toRadians(TABLETOP_TILT_DEGREES.toDouble()) * 0.5
        val tilt = Quat(sin(halfRad).toFloat(), 0f, 0f, cos(halfRad).toFloat())
        val tiltedRotation = (surfaceRotation * tilt).safeNormalized()
        return (contact + normal * TABLETOP_TILT_LIFT) to tiltedRotation
    }
    return surfacePosition to surfaceRotation
}
