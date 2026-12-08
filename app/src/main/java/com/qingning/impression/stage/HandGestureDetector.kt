package com.qingning.impression.stage

import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandPose
import com.pico.spatial.tracking.hand.HandTrackingData

internal enum class HandPosture { FIST, OPEN, OTHER }

/**
 * Classifies a 26-joint [HandPose] into [HandPosture.FIST], [HandPosture.OPEN], or
 * [HandPosture.OTHER] using scale-invariant fingertip-to-palm vs knuckle-to-palm ratios.
 *
 * Allowing 3 of 4 fingers (with at least 2 of middle/ring/little curled for a fist) keeps the
 * gesture natural and resilient even when the back of the hand partially occludes the pinky,
 * while still separating a deliberate fist from an index-thumb gaze-pinch.
 */
internal fun classifyHandPosture(hand: HandPose): HandPosture {
    val palm = hand.jointOrNull(HandJoint.Index.PALM)?.position ?: return HandPosture.OTHER
    val fingerPairs = listOf(
        HandJoint.Index.INDEX_PROXIMAL to HandJoint.Index.INDEX_TIP,
        HandJoint.Index.MIDDLE_PROXIMAL to HandJoint.Index.MIDDLE_TIP,
        HandJoint.Index.RING_PROXIMAL to HandJoint.Index.RING_TIP,
        HandJoint.Index.LITTLE_PROXIMAL to HandJoint.Index.LITTLE_TIP,
    )
    var curledCount = 0
    var nonIndexCurledCount = 0
    var extendedCount = 0
    var validCount = 0
    for ((fingerIdx, pair) in fingerPairs.withIndex()) {
        val (proxIdx, tipIdx) = pair
        val prox = hand.jointOrNull(proxIdx)?.position ?: continue
        val tip = hand.jointOrNull(tipIdx)?.position ?: continue
        val proxDist = distanceBetween(prox, palm)
        if (proxDist < 0.015f) continue
        validCount++
        val tipDist = distanceBetween(tip, palm)
        val ratio = tipDist / proxDist
        if (ratio <= FIST_MAX_RATIO && tipDist <= FIST_MAX_TIP_METERS) {
            curledCount++
            if (fingerIdx > 0) nonIndexCurledCount++
        } else if (ratio >= OPEN_MIN_RATIO && tipDist >= OPEN_MIN_TIP_METERS) {
            extendedCount++
        }
    }
    if (validCount < 3) return HandPosture.OTHER
    return when {
        curledCount >= 3 && nonIndexCurledCount >= 2 -> HandPosture.FIST
        extendedCount >= 3 && curledCount == 0 -> HandPosture.OPEN
        else -> HandPosture.OTHER
    }
}

private fun HandPose.jointOrNull(index: HandJoint.Index): HandJoint? =
    handJoints.firstOrNull { it.index == index }

/**
 * Recognizes a quick, natural "clench fist, then open hand" gesture on either hand to toggle the
 * Notebook window in Full Space. Includes brief tracking-occlusion grace so back-of-hand views
 * do not drop an active clench.
 */
internal class FistOpenGestureDetector(
    private val minFistHoldMillis: Long = 60L,
    private val occlusionGraceMillis: Long = 220L,
    private val maxReleaseWindowMillis: Long = 1200L,
    private val cooldownMillis: Long = 650L,
) {
    private class HandState {
        var fistStartedAt: Long? = null
        var armedAt: Long? = null
        var lastFistAt: Long? = null
    }

    private val leftState = HandState()
    private val rightState = HandState()
    private var cooldownUntil = 0L

    fun update(data: HandTrackingData, nowMillis: Long): Boolean {
        val leftPosture = data.left?.let(::classifyHandPosture) ?: HandPosture.OTHER
        val rightPosture = data.right?.let(::classifyHandPosture) ?: HandPosture.OTHER
        return updatePostures(leftPosture, rightPosture, nowMillis)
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
            state.fistStartedAt = null
            state.armedAt = null
            state.lastFistAt = null
            return false
        }
        when (posture) {
            HandPosture.FIST -> {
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
                val armed = state.armedAt != null
                state.armedAt = null
                state.lastFistAt = null
                return armed && lastFist != null && (nowMillis - lastFist) <= maxReleaseWindowMillis
            }
            HandPosture.OTHER -> {
                val lastFist = state.lastFistAt
                // Allow brief occlusion without breaking a fist hold.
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
        leftState.fistStartedAt = null
        leftState.armedAt = null
        leftState.lastFistAt = null
        rightState.fistStartedAt = null
        rightState.armedAt = null
        rightState.lastFistAt = null
    }
}

private const val FIST_MAX_RATIO = 1.52f
private const val FIST_MAX_TIP_METERS = 0.078f
private const val OPEN_MIN_RATIO = 1.58f
private const val OPEN_MIN_TIP_METERS = 0.082f
