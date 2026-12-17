package com.qingning.impression.stage

import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandPose
import com.pico.spatial.tracking.hand.HandTrackingData

internal enum class HandPosture { FIST, OPEN, OTHER }

/**
 * Classifies a 26-joint [HandPose] into [HandPosture.FIST], [HandPosture.OPEN], or
 * [HandPosture.OTHER] using scale-invariant fingertip-to-palm vs knuckle-to-palm ratios with a wide
 * hysteresis deadband so naturally relaxed curved hands stay strictly in [HandPosture.OTHER].
 *
 * - [HandPosture.FIST]: index, middle, and ring fingers must all be deeply curled
 *   (`ratio <= 1.22`, `tipDist <= 5.8 cm`) and the little finger must not be extended.
 * - [HandPosture.OPEN]: all four fingers must be fully extended
 *   (`ratio >= 1.85`, `tipDist >= 9.5 cm`).
 */
internal fun classifyHandPosture(hand: HandPose): HandPosture {
    var palm: Vector3? = null
    var indexProx: Vector3? = null
    var indexTip: Vector3? = null
    var middleProx: Vector3? = null
    var middleTip: Vector3? = null
    var ringProx: Vector3? = null
    var ringTip: Vector3? = null
    var littleProx: Vector3? = null
    var littleTip: Vector3? = null
    for (joint in hand.handJoints) {
        when (joint.index) {
            HandJoint.Index.PALM -> palm = joint.position
            HandJoint.Index.INDEX_PROXIMAL -> indexProx = joint.position
            HandJoint.Index.INDEX_TIP -> indexTip = joint.position
            HandJoint.Index.MIDDLE_PROXIMAL -> middleProx = joint.position
            HandJoint.Index.MIDDLE_TIP -> middleTip = joint.position
            HandJoint.Index.RING_PROXIMAL -> ringProx = joint.position
            HandJoint.Index.RING_TIP -> ringTip = joint.position
            HandJoint.Index.LITTLE_PROXIMAL -> littleProx = joint.position
            HandJoint.Index.LITTLE_TIP -> littleTip = joint.position
            else -> Unit
        }
    }
    val palmPos = palm ?: return HandPosture.OTHER
    val indexFlags = classifyFingerFlags(palmPos, indexProx, indexTip)
    val middleFlags = classifyFingerFlags(palmPos, middleProx, middleTip)
    val ringFlags = classifyFingerFlags(palmPos, ringProx, ringTip)
    val littleFlags = classifyFingerFlags(palmPos, littleProx, littleTip)
    val firstThreeCurled = (indexFlags and FINGER_CURLED) != 0 &&
        (middleFlags and FINGER_CURLED) != 0 &&
        (ringFlags and FINGER_CURLED) != 0
    val pinkyExtended = (littleFlags and FINGER_PINKY_EXTENDED) != 0
    val allFourExtended = (indexFlags and FINGER_EXTENDED) != 0 &&
        (middleFlags and FINGER_EXTENDED) != 0 &&
        (ringFlags and FINGER_EXTENDED) != 0 &&
        (littleFlags and FINGER_EXTENDED) != 0
    return when {
        firstThreeCurled && !pinkyExtended -> HandPosture.FIST
        allFourExtended -> HandPosture.OPEN
        else -> HandPosture.OTHER
    }
}

private const val FINGER_CURLED = 1
private const val FINGER_EXTENDED = 2
private const val FINGER_PINKY_EXTENDED = 4

private fun classifyFingerFlags(palm: Vector3, prox: Vector3?, tip: Vector3?): Int {
    if (prox == null || tip == null) return 0
    val proxDist = distanceBetween(prox, palm)
    if (proxDist < 0.015f) return 0
    val tipDist = distanceBetween(tip, palm)
    val ratio = tipDist / proxDist
    var flags = 0
    if (ratio <= FIST_MAX_RATIO && tipDist <= FIST_MAX_TIP_METERS) flags = flags or FINGER_CURLED
    if (ratio >= OPEN_MIN_RATIO && tipDist >= OPEN_MIN_TIP_METERS) flags = flags or FINGER_EXTENDED
    if ((flags and FINGER_EXTENDED) != 0 ||
        (ratio >= FIST_PINKY_EXTENDED_RATIO && tipDist >= FIST_PINKY_EXTENDED_TIP_METERS)
    ) {
        flags = flags or FINGER_PINKY_EXTENDED
    }
    return flags
}

/**
 * Recognizes a deliberate "clench fist, then open palm" gesture on either hand to toggle the
 * Notebook window in Full Space.
 *
 * Requires a sustained fist ([minFistHoldMillis]) followed within [maxReleaseWindowMillis] by a
 * sustained full-open palm ([minOpenHoldMillis]), preventing single-frame tracking glitches or
 * relaxed hand posture drift from firing false toggles.
 */
internal class FistOpenGestureDetector(
    private val minFistHoldMillis: Long = 160L,
    private val minOpenHoldMillis: Long = 80L,
    private val occlusionGraceMillis: Long = 120L,
    private val maxReleaseWindowMillis: Long = 700L,
    private val cooldownMillis: Long = 800L,
) {
    private class HandState {
        var fistStartedAt: Long? = null
        var armedAt: Long? = null
        var lastFistAt: Long? = null
        var openStartedAt: Long? = null

        fun clear() {
            fistStartedAt = null
            armedAt = null
            lastFistAt = null
            openStartedAt = null
        }
    }

    private val leftState = HandState()
    private val rightState = HandState()
    private var cooldownUntil = 0L

    fun update(data: HandTrackingData, nowMillis: Long): Boolean {
        val leftPosture = data.left?.let(::classifyHandPosture) ?: HandPosture.OTHER
        val rightPosture = data.right?.let(::classifyHandPosture) ?: HandPosture.OTHER
        return updatePostures(leftPosture, rightPosture, nowMillis)
    }

    /** Suppresses gesture recognition for [durationMillis] (e.g. after a surface press or pinch). */
    fun suppressFor(durationMillis: Long, nowMillis: Long) {
        cooldownUntil = maxOf(cooldownUntil, nowMillis + durationMillis)
        reset()
    }

    internal fun updatePostures(
        left: HandPosture,
        right: HandPosture,
        nowMillis: Long,
    ): Boolean {
        val leftFired = advance(leftState, left, nowMillis)
        val rightFired = advance(rightState, right, nowMillis)
        if ((leftFired || rightFired) && nowMillis >= cooldownUntil) {
            cooldownUntil = nowMillis + cooldownMillis
            reset()
            return true
        }
        return false
    }

    private fun advance(state: HandState, posture: HandPosture, nowMillis: Long): Boolean {
        if (nowMillis < cooldownUntil) {
            state.clear()
            return false
        }
        when (posture) {
            HandPosture.FIST -> {
                state.openStartedAt = null
                val start = state.fistStartedAt ?: nowMillis.also { state.fistStartedAt = it }
                state.lastFistAt = nowMillis
                if (state.armedAt == null && nowMillis - start >= minFistHoldMillis) {
                    state.armedAt = nowMillis
                }
                return false
            }
            HandPosture.OPEN -> {
                state.fistStartedAt = null
                val lastFist = state.lastFistAt
                if (state.armedAt == null || lastFist == null) {
                    state.openStartedAt = null
                    return false
                }
                val openStart = state.openStartedAt ?: nowMillis.also { state.openStartedAt = it }
                if (openStart - lastFist > maxReleaseWindowMillis) {
                    state.clear()
                    return false
                }
                if (nowMillis - openStart >= minOpenHoldMillis) {
                    state.clear()
                    return true
                }
                return false
            }
            HandPosture.OTHER -> {
                state.openStartedAt = null
                val lastFist = state.lastFistAt
                // Allow brief tracking occlusion without breaking a fist hold.
                if (lastFist == null || nowMillis - lastFist > occlusionGraceMillis) {
                    state.fistStartedAt = null
                }
                if (lastFist != null && nowMillis - lastFist > maxReleaseWindowMillis) {
                    state.armedAt = null
                    state.lastFistAt = null
                }
                return false
            }
        }
    }

    fun reset() {
        leftState.clear()
        rightState.clear()
    }
}

internal const val FIST_MAX_RATIO = 1.22f
internal const val FIST_MAX_TIP_METERS = 0.058f
internal const val FIST_PINKY_EXTENDED_RATIO = 1.65f
internal const val FIST_PINKY_EXTENDED_TIP_METERS = 0.082f
internal const val OPEN_MIN_RATIO = 1.85f
internal const val OPEN_MIN_TIP_METERS = 0.095f
