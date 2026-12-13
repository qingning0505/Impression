package com.qingning.impression.data

import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class MarkKind { TEXT, VOICE }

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
) {
    fun withDone(done: Boolean, now: Long = System.currentTimeMillis()): Mark = copy(
        done = done,
        completedAt = if (done) now else null,
        worldAnchorUuid = if (done) null else worldAnchorUuid,
    )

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
        ): Mark = Mark(
            id = UUID.randomUUID().toString(),
            text = text,
            kind = kind,
            createdAt = System.currentTimeMillis(),
            done = false,
            surfaceUuid = surfaceUuid,
            localPose = localPose,
            worldPose = worldPose,
            planePose = planePose,
            worldAnchorUuid = worldAnchorUuid,
        )

        fun fromJson(json: JSONObject): Mark? = runCatching {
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
            )
        }.getOrNull()
    }
}

internal fun marksToJson(marks: List<Mark>): String {
    val array = JSONArray()
    marks.forEach { array.put(it.toJson()) }
    return array.toString()
}

internal fun marksFromJson(raw: String): List<Mark> = marksFromJsonOrNull(raw).orEmpty()

/** Parses saved marks JSON, skipping invalid entries and returning null when the top-level JSON is corrupt. */
internal fun marksFromJsonOrNull(raw: String): List<Mark>? {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val array = JSONArray(raw)
        buildList {
            for (index in 0 until array.length()) {
                val obj = array.optJSONObject(index) ?: continue
                Mark.fromJson(obj)?.let(::add)
            }
        }
    }.getOrNull()
}
