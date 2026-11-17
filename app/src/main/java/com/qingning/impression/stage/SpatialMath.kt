package com.qingning.impression.stage

import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.sqrt

internal const val SURFACE_OFFSET = 0.010f
internal const val MARK_COLLAPSE_DISTANCE = 3f

internal fun shouldCollapseMark(distance: Float): Boolean =
    distance.isFinite() && distance > MARK_COLLAPSE_DISTANCE

internal fun shouldAutoCollapseMark(distance: Float, newlyCreated: Boolean): Boolean =
    !newlyCreated && shouldCollapseMark(distance)

internal fun Vector3.safeNormalized(): Vector3? {
    val length = length()
    return if (length < 1e-5f) null else this / length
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
 * measured now. The panel keeps the side it faced at creation and its in-plane "up" direction;
 * only the tilt between the stored rotation and the refitted plane is removed. Without this a
 * few degrees of drift push one panel edge behind the invisible wall collider, and gaze then hits
 * the wall instead of the mark.
 */
internal fun alignToSurface(saved: Quat, planeNormal: Vector3): Quat {
    var normal = planeNormal.safeNormalized() ?: return saved
    if (Vector3.dot(normal, saved.rotateVector(Vector3.FORWARD)) < 0f) normal = -normal
    return facingQuat(normal, saved.rotateVector(Vector3.UP))
}
