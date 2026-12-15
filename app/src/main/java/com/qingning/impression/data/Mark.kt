package com.qingning.impression.data

import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class MarkKind { TEXT, VOICE }

/** Measured physical surface category for calm list cues and tabletop tilt display. */
enum class SurfaceKind { WALL, TABLE, FLOOR, CEILING, AIR, UNKNOWN }

/** Visual-only phase of an optional silent countdown patina (never triggers sound or popups). */
enum class SilentTimerPhase { NONE, COUNTING, READY }

/** Pure snapshot of a mark's silent time patina at a given timestamp. */
data class SilentTimerStatus(
    val phase: SilentTimerPhase,
    val progress: Float,
    val remainingMillis: Long,
)

/** Preset quiet duration choices offered on the note editor (0L clears the timer). */
internal val SILENT_TIMER_PRESETS_MILLIS = listOf(
    0L,
    3L * 60_000L,
    15L * 60_000L,
    60L * 60_000L,
)

/** A pose expressed in the coordinate space of a spatial container. */
data class Pose3(val position: Vector3, val rotation: Quat) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("px", position.x)
        put("py", position.y)
        put("pz", position.z)
        put("qx", rotation.x)
        put("qy", rotation.y)
        put("qz", rotation.z)
        put("qw", rotation.w)
    }

    companion object {
        fun fromJson(json: JSONObject): Pose3 = Pose3(
            position = Vector3(
                json.getDouble("px").toFloat(),
                json.getDouble("py").toFloat(),
                json.getDouble("pz").toFloat(),
            ),
            rotation = Quat(
                json.getDouble("qx").toFloat(),
                json.getDouble("qy").toFloat(),
                json.getDouble("qz").toFloat(),
                json.getDouble("qw").toFloat(),
            ),
        )
    }
}

/** Position on a detected plane, expressed in the plane's own fitted basis. */
data class PlanePose(
    val u: Float,
    val v: Float,
    val offset: Float,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("u", u.toDouble())
        put("v", v.toDouble())
        put("offset", offset.toDouble())
    }

    companion object {
        fun fromJson(json: JSONObject): PlanePose = PlanePose(
            u = json.getDouble("u").toFloat(),
            v = json.getDouble("v").toFloat(),
            offset = json.optDouble("offset", 0.006).toFloat(),
        )
    }
}

/**
 * One trace left in the room.
 *
 * [localPose] is the surface contact pose relative to the detected plane [surfaceUuid]. Its
 * rotation is captured once at creation; rendering only adds the app's fixed panel-local Z offset.
 * [worldPose] is the fallback when that plane is unavailable. [planePose] stores the contact point
 * in the fitted basis for legacy recovery, never a camera-relative orientation.
 */
data class Mark(
    val id: String,
    val text: String,
    val kind: MarkKind,
    val createdAt: Long,
    val done: Boolean,
    val surfaceUuid: String?,
    val localPose: Pose3?,
    val worldPose: Pose3,
    val planePose: PlanePose? = null,
    val worldAnchorUuid: String? = null,
    val completedAt: Long? = null,
    val surfaceKind: SurfaceKind = SurfaceKind.UNKNOWN,
    val dueAtMillis: Long? = null,
    val timerDurationMillis: Long? = null,
) {
    fun withDone(done: Boolean, now: Long = System.currentTimeMillis()): Mark = copy(
        done = done,
        completedAt = if (done) now else null,
        worldAnchorUuid = if (done) null else worldAnchorUuid,
    )

    /** Updates note text and optional silent time patina in place while preserving spatial anchors. */
    fun withEdited(
        text: String,
        dueAtMillis: Long? = this.dueAtMillis,
        timerDurationMillis: Long? = this.timerDurationMillis,
    ): Mark = copy(
        text = text,
        dueAtMillis = dueAtMillis,
        timerDurationMillis = if (dueAtMillis != null) timerDurationMillis else null,
    )

    /**
     * Evaluates the visual-only silent timer patina at [nowMillis].
     * Never triggers audio or popups; cards softly glow warm amber once [SilentTimerPhase.READY].
     */
    fun silentTimerStatus(nowMillis: Long = System.currentTimeMillis()): SilentTimerStatus {
        val due = dueAtMillis ?: return SilentTimerStatus(SilentTimerPhase.NONE, 0f, 0L)
        val remaining = (due - nowMillis).coerceAtLeast(0L)
        if (remaining <= 0L) {
            return SilentTimerStatus(SilentTimerPhase.READY, 1f, 0L)
        }
        val duration = (timerDurationMillis ?: (due - createdAt)).coerceAtLeast(1L)
        val progress = (1f - remaining.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        return SilentTimerStatus(SilentTimerPhase.COUNTING, progress, remaining)
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("text", text)
        put("kind", kind.name)
        put("createdAt", createdAt)
        put("done", done)
        put("surfaceUuid", surfaceUuid ?: JSONObject.NULL)
        put("localPose", localPose?.toJson() ?: JSONObject.NULL)
        put("worldPose", worldPose.toJson())
        put("planePose", planePose?.toJson() ?: JSONObject.NULL)
        put("worldAnchorUuid", worldAnchorUuid ?: JSONObject.NULL)
        put("completedAt", completedAt ?: JSONObject.NULL)
        if (surfaceKind != SurfaceKind.UNKNOWN) {
            put("surfaceKind", surfaceKind.name)
        }
        if (dueAtMillis != null) {
            put("dueAtMillis", dueAtMillis)
        }
        if (timerDurationMillis != null) {
            put("timerDurationMillis", timerDurationMillis)
        }
    }

    companion object {
        fun create(
            text: String,
            kind: MarkKind,
            surfaceUuid: String?,
            localPose: Pose3?,
            worldPose: Pose3,
            planePose: PlanePose? = null,
            worldAnchorUuid: String? = null,
            surfaceKind: SurfaceKind = SurfaceKind.UNKNOWN,
            dueAtMillis: Long? = null,
            timerDurationMillis: Long? = null,
            now: Long = System.currentTimeMillis(),
        ): Mark = Mark(
            id = UUID.randomUUID().toString(),
            text = text,
            kind = kind,
            createdAt = now,
            done = false,
            surfaceUuid = surfaceUuid,
            localPose = localPose,
            worldPose = worldPose,
            planePose = planePose,
            worldAnchorUuid = worldAnchorUuid,
            surfaceKind = surfaceKind,
            dueAtMillis = dueAtMillis,
            timerDurationMillis = if (dueAtMillis != null) timerDurationMillis else null,
        )

        fun fromJson(json: JSONObject): Mark? = runCatching {
            val dueAt = if (json.isNull("dueAtMillis") || !json.has("dueAtMillis")) null
            else json.optLong("dueAtMillis").takeIf { it > 0L }
            val timerDuration = if (json.isNull("timerDurationMillis") || !json.has("timerDurationMillis")) null
            else json.optLong("timerDurationMillis").takeIf { it > 0L }
            val parsedSurfaceKind = if (json.isNull("surfaceKind") || !json.has("surfaceKind")) {
                SurfaceKind.UNKNOWN
            } else {
                runCatching { SurfaceKind.valueOf(json.optString("surfaceKind")) }
                    .getOrDefault(SurfaceKind.UNKNOWN)
            }
            Mark(
                id = json.getString("id"),
                text = json.getString("text"),
                kind = MarkKind.valueOf(json.optString("kind", MarkKind.TEXT.name)),
                createdAt = json.optLong("createdAt", 0L),
                done = json.optBoolean("done", false),
                surfaceUuid = if (json.isNull("surfaceUuid")) null else json.optString("surfaceUuid"),
                localPose = if (json.isNull("localPose")) null else Pose3.fromJson(json.getJSONObject("localPose")),
                worldPose = Pose3.fromJson(json.getJSONObject("worldPose")),
                planePose = if (json.isNull("planePose")) null
                else json.optJSONObject("planePose")?.let { PlanePose.fromJson(it) },
                worldAnchorUuid = if (json.isNull("worldAnchorUuid")) null
                else json.optString("worldAnchorUuid").ifEmpty { null },
                completedAt = if (json.isNull("completedAt") || !json.has("completedAt")) null
                else json.optLong("completedAt").takeIf { it > 0L },
                surfaceKind = parsedSurfaceKind,
                dueAtMillis = dueAt,
                timerDurationMillis = if (dueAt != null) timerDuration else null,
            )
        }.getOrNull()
    }
}

internal fun marksToJson(marks: List<Mark>): String {
    val array = JSONArray()
    marks.forEach { array.put(it.toJson()) }
    return array.toString()
}

/** Parses saved marks JSON, skipping invalid entries and returning null when the top-level JSON is corrupt or empty. */
internal fun marksFromJsonOrNull(raw: String): List<Mark>? = runCatching {
    val array = JSONArray(raw)
    buildList {
        for (index in 0 until array.length()) {
            val obj = array.optJSONObject(index) ?: continue
            Mark.fromJson(obj)?.let(::add)
        }
    }
}.getOrNull()
