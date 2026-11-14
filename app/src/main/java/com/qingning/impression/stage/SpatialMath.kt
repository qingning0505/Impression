package com.qingning.impression.stage

import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.sqrt

internal fun Vector3.safeNormalized(): Vector3? {
    val length = length()
    return if (length < 1e-5f) null else this / length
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
 * Creation-time text direction. Walls stay upright. On a floor the top of the text points away
 * from the creator; a ceiling uses the opposite direction so it is readable from below. The result
 * is stored with the mark and is never recomputed from a later camera position.
 */
internal fun surfaceUpHint(normal: Vector3, point: Vector3, cameraPosition: Vector3): Vector3 {
    if (abs(Vector3.dot(normal, Vector3.UP)) < 0.7f) return Vector3.UP
    val awayFromCreator = point - cameraPosition
    val projected = awayFromCreator - normal * Vector3.dot(awayFromCreator, normal)
    val floorUp = projected.safeNormalized() ?: Vector3.BACK
    return if (normal.y < 0f) -floorUp else floorUp
}

internal fun distanceBetween(a: Vector3, b: Vector3): Float = (a - b).length()
