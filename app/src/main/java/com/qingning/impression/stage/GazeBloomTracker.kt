package com.qingning.impression.stage

import com.pico.spatial.core.math.Vector3

/**
 * Silent, hands-free gaze dwell tracker ("Gaze-Bloom").
 *
 * When a user's gaze rests calmly on a collapsed 3D dewdrop anchor for [dwellMillis], the mark
 * silently blooms open without pinching or sound. Looking away for [releaseMillis] folds it back
 * into its minimal 3D anchor so the room stays visually quiet.
 */
internal class GazeBloomTracker(
    private val dwellMillis: Long = GAZE_BLOOM_DWELL_MILLIS,
    private val releaseMillis: Long = GAZE_BLOOM_RELEASE_MILLIS,
    private val enterConeCos: Float = GAZE_BLOOM_ENTER_CONE_COS,
    private val holdConeCos: Float = GAZE_BLOOM_HOLD_CONE_COS,
    private val minDistance: Float = GAZE_BLOOM_MIN_DISTANCE,
    private val maxDistance: Float = GAZE_BLOOM_MAX_DISTANCE,
) {
    private var dwellingMarkId: String? = null
    private var dwellStartMillis: Long = 0L
    private val bloomedLastSeen = LinkedHashMap<String, Long>()
    private val suppressedUntil = LinkedHashMap<String, Long>()

    fun reset() {
        dwellingMarkId = null
        dwellStartMillis = 0L
        bloomedLastSeen.clear()
        suppressedUntil.clear()
    }

    /** Clears a mark when the user explicitly interacts with it or completes it. */
    fun clearMark(markId: String) {
        if (dwellingMarkId == markId) {
            dwellingMarkId = null
            dwellStartMillis = 0L
        }
        bloomedLastSeen.remove(markId)
        suppressedUntil.remove(markId)
    }

    /**
     * Suppresses gaze-bloom on [markId] for [durationMillis] (e.g. right after manual collapse)
     * so resting eyes on the newly collapsed anchor does not immediately re-expand it.
     */
    fun suppressMark(markId: String, durationMillis: Long, nowMillis: Long) {
        if (dwellingMarkId == markId) {
            dwellingMarkId = null
            dwellStartMillis = 0L
        }
        bloomedLastSeen.remove(markId)
        suppressedUntil[markId] = nowMillis + durationMillis
    }

    /**
     * Advances gaze-bloom state for the current frame and returns the set of mark IDs currently
     * held open by gaze.
     *
     * @param gazeOrigin World-space eye ray origin (or null if eye tracking is unavailable).
     * @param gazeDirection Unit world-space eye ray forward direction.
     * @param markPositions Map of active mark IDs to their world-space anchor positions.
     * @param candidateIds Active mark IDs eligible for gaze-bloom (collapsed or already gaze-bloomed).
     * @param nowMillis Monotonic uptime milliseconds.
     */
    fun update(
        gazeOrigin: Vector3?,
        gazeDirection: Vector3?,
        markPositions: Map<String, Vector3>,
        candidateIds: Set<String>,
        nowMillis: Long,
    ): Set<String> {
        bloomedLastSeen.keys.retainAll { it in candidateIds && it in markPositions }
        suppressedUntil.entries.removeAll { (id, until) -> id !in markPositions || nowMillis >= until }
        if (dwellingMarkId != null && (dwellingMarkId !in candidateIds || dwellingMarkId !in markPositions)) {
            dwellingMarkId = null
            dwellStartMillis = 0L
        }

        val unitDir = gazeDirection?.safeNormalized()
        var bestEnterId: String? = null
        var bestEnterDot = enterConeCos

        if (gazeOrigin != null && unitDir != null) {
            for (id in candidateIds) {
                if ((suppressedUntil[id] ?: 0L) > nowMillis) continue
                val pos = markPositions[id] ?: continue
                val toMark = pos - gazeOrigin
                val dist = toMark.length()
                if (!dist.isFinite() || dist < minDistance || dist > maxDistance) continue
                val dirToMark = toMark.safeNormalized() ?: continue
                val alignment = Vector3.dot(unitDir, dirToMark)

                if (id in bloomedLastSeen && alignment >= holdConeCos) {
                    bloomedLastSeen[id] = nowMillis
                }
                if (id !in bloomedLastSeen && alignment >= bestEnterDot) {
                    bestEnterDot = alignment
                    bestEnterId = id
                }
            }
        }

        if (bestEnterId != null) {
            if (dwellingMarkId == bestEnterId) {
                if (nowMillis - dwellStartMillis >= dwellMillis) {
                    bloomedLastSeen[bestEnterId] = nowMillis
                    dwellingMarkId = null
                    dwellStartMillis = 0L
                }
            } else {
                dwellingMarkId = bestEnterId
                dwellStartMillis = nowMillis
            }
        } else {
            dwellingMarkId = null
            dwellStartMillis = 0L
        }

        val iterator = bloomedLastSeen.entries.iterator()
        while (iterator.hasNext()) {
            val (_, lastSeen) = iterator.next()
            if (nowMillis - lastSeen >= releaseMillis) {
                iterator.remove()
            }
        }
        return bloomedLastSeen.keys.toSet()
    }

    companion object {
        const val GAZE_BLOOM_DWELL_MILLIS = 420L
        const val GAZE_BLOOM_RELEASE_MILLIS = 2200L
        const val GAZE_BLOOM_ENTER_CONE_COS = 0.990f // ~8.1 deg half-angle
        const val GAZE_BLOOM_HOLD_CONE_COS = 0.974f // ~13.1 deg reading cone
        const val GAZE_BLOOM_MIN_DISTANCE = 0.25f
        const val GAZE_BLOOM_MAX_DISTANCE = 4.5f
    }
}
