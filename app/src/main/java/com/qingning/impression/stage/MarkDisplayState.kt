package com.qingning.impression.stage

import androidx.compose.runtime.mutableStateMapOf
import com.pico.spatial.core.math.Vector3

/**
 * Pure-Kotlin state machine coordinating each mark's effective expansion in Full Space:
 * distance auto-collapse (> 3 m), explicit manual expand/collapse, newly-created grace, locate
 * highlight, and hands-free Gaze-Bloom.
 */
internal class MarkDisplayState(
    private val gazeBloomTracker: GazeBloomTracker = GazeBloomTracker(),
    private val manualCollapseCooldownMillis: Long = MANUAL_COLLAPSE_GAZE_COOLDOWN_MILLIS,
) {
    private val distantMarks = mutableStateMapOf<String, Boolean>()
    private val manualExpandedMarks = mutableStateMapOf<String, Boolean>()
    private val autoCollapsedByDistance = mutableSetOf<String>()
    private val gazeBloomedMarks = mutableStateMapOf<String, Boolean>()
    private val newlyCreatedMarks = mutableSetOf<String>()
    private val pendingCreateMarkIds = mutableSetOf<String>()

    fun isExpanded(id: String, highlightedMarkId: String? = MarkFocus.highlightedMarkId): Boolean {
        if (highlightedMarkId == id) return true
        if (gazeBloomedMarks[id] == true) return true
        val manual = manualExpandedMarks[id]
        if (manual != null) return manual
        return distantMarks[id] != true
    }

    fun setManualExpanded(id: String, expanded: Boolean, nowUptime: Long) {
        autoCollapsedByDistance.remove(id)
        manualExpandedMarks[id] = expanded
        if (expanded) {
            gazeBloomTracker.clearMark(id)
            gazeBloomedMarks.remove(id)
        } else {
            gazeBloomTracker.suppressMark(id, manualCollapseCooldownMillis, nowUptime)
            gazeBloomedMarks.remove(id)
        }
    }

    fun forceExpandForLocate(id: String) {
        manualExpandedMarks[id] = true
        autoCollapsedByDistance.remove(id)
    }

    fun beginCreate(id: String) {
        pendingCreateMarkIds.add(id)
        newlyCreatedMarks.add(id)
    }

    fun finishCreate(id: String, saved: Boolean) {
        pendingCreateMarkIds.remove(id)
        if (!saved) newlyCreatedMarks.remove(id)
    }

    fun clearNewlyCreated(id: String) {
        newlyCreatedMarks.remove(id)
    }

    fun onMarkCompleted(id: String) {
        gazeBloomTracker.clearMark(id)
        gazeBloomedMarks.remove(id)
        manualExpandedMarks.remove(id)
        autoCollapsedByDistance.remove(id)
        distantMarks.remove(id)
        newlyCreatedMarks.remove(id)
    }

    /** Updates distance-based auto-collapse and returns whether [id] is eligible for Gaze-Bloom. */
    fun updateDistanceAndCheckBloomCandidate(
        id: String,
        distanceMeters: Float,
        highlightedMarkId: String? = MarkFocus.highlightedMarkId,
    ): Boolean {
        if (!shouldCollapseMark(distanceMeters)) newlyCreatedMarks.remove(id)
        val distant = shouldAutoCollapseMark(distanceMeters, id in newlyCreatedMarks)
        val wasDistant = distantMarks[id] == true
        if (wasDistant != distant) {
            distantMarks[id] = distant
            if (distant) {
                if (manualExpandedMarks[id] != false) {
                    autoCollapsedByDistance.add(id)
                    manualExpandedMarks[id] = false
                }
            } else if (id in autoCollapsedByDistance) {
                autoCollapsedByDistance.remove(id)
                manualExpandedMarks[id] = true
            }
        }
        val isManuallyExpanded = (manualExpandedMarks[id] ?: !distant) || highlightedMarkId == id
        return !isManuallyExpanded || gazeBloomedMarks[id] == true
    }

    fun updateGazeBloom(
        enabled: Boolean,
        gazeOrigin: Vector3?,
        gazeDirection: Vector3?,
        markPositions: Map<String, Vector3>,
        candidateIds: Set<String>,
        nowUptime: Long,
    ) {
        if (enabled && candidateIds.isNotEmpty()) {
            val bloomedNow = gazeBloomTracker.update(
                gazeOrigin = gazeOrigin,
                gazeDirection = gazeDirection,
                markPositions = markPositions,
                candidateIds = candidateIds,
                nowMillis = nowUptime,
            )
            gazeBloomedMarks.keys.retainAll(bloomedNow)
            for (id in bloomedNow) {
                if (gazeBloomedMarks[id] != true) gazeBloomedMarks[id] = true
            }
        } else {
            resetGazeBloom()
        }
    }

    fun resetGazeBloom() {
        gazeBloomTracker.reset()
        if (gazeBloomedMarks.isNotEmpty()) gazeBloomedMarks.clear()
    }

    fun prune(activeIds: Set<String>) {
        distantMarks.keys.retainAll(activeIds)
        manualExpandedMarks.keys.retainAll(activeIds)
        autoCollapsedByDistance.retainAll(activeIds)
        gazeBloomedMarks.keys.retainAll(activeIds)
        newlyCreatedMarks.retainAll { it in activeIds || it in pendingCreateMarkIds }
    }

    fun clear() {
        distantMarks.clear()
        manualExpandedMarks.clear()
        autoCollapsedByDistance.clear()
        gazeBloomedMarks.clear()
        newlyCreatedMarks.clear()
        pendingCreateMarkIds.clear()
        gazeBloomTracker.reset()
    }

    companion object {
        const val MANUAL_COLLAPSE_GAZE_COOLDOWN_MILLIS = 2500L
    }
}
