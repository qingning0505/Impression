package com.qingning.impression.data

import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal const val MAX_MARK_LENGTH = 80

/** Allows typing up to [MAX_MARK_LENGTH], and always allows cursor moves or shortening existing longer notes. */
internal fun shouldAcceptMarkEdit(currentText: String, nextText: String): Boolean =
    nextText.length <= MAX_MARK_LENGTH || nextText.length <= currentText.length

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

/**
 * One trace left in the room or pinned as a floating Shared-Space note.
 *
 * [localPose] is the surface contact pose relative to the detected plane [surfaceUuid]. Its
 * rotation is captured once at creation; rendering only adds the app's fixed panel-local Z offset.
 * [worldPose] is the fallback when that plane is unavailable, or null for unplaced floating notes.
 */
data class Mark(
    val id: String,
    val text: String,
    val createdAt: Long,
    val done: Boolean,
    val surfaceUuid: String?,
    val localPose: Pose3?,
    val worldPose: Pose3?,
    val worldAnchorUuid: String? = null,
    val completedAt: Long? = null,
) {
    /** True when this note has real-world room coordinates for Full Space display. */
    val hasSpatialPose: Boolean
        get() = worldPose != null

    fun withDone(done: Boolean, now: Long = System.currentTimeMillis()): Mark = copy(
        done = done,
        completedAt = if (done) now else null,
        worldAnchorUuid = if (done) null else worldAnchorUuid,
    )

    /** Updates note text in place while preserving spatial anchors and surface metadata. */
    fun withEdited(text: String): Mark = copy(text = text)

    /** Binds a real-world surface pose onto an existing Shared-Space floating note. */
    fun withSpatialPlacement(
        surfaceUuid: String?,
        localPose: Pose3?,
        worldPose: Pose3,
    ): Mark = copy(
        surfaceUuid = surfaceUuid,
        localPose = localPose,
        worldPose = worldPose,
        worldAnchorUuid = null,
    )

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("text", text)
        put("createdAt", createdAt)
        put("done", done)
        put("surfaceUuid", surfaceUuid ?: JSONObject.NULL)
        put("localPose", localPose?.toJson() ?: JSONObject.NULL)
        put("worldPose", worldPose?.toJson() ?: JSONObject.NULL)
        put("worldAnchorUuid", worldAnchorUuid ?: JSONObject.NULL)
        put("completedAt", completedAt ?: JSONObject.NULL)
    }

    companion object {
        fun create(
            text: String,
            surfaceUuid: String?,
            localPose: Pose3?,
            worldPose: Pose3?,
            worldAnchorUuid: String? = null,
            now: Long = System.currentTimeMillis(),
        ): Mark = Mark(
            id = UUID.randomUUID().toString(),
            text = text,
            createdAt = now,
            done = false,
            surfaceUuid = surfaceUuid,
            localPose = localPose,
            worldPose = worldPose,
            worldAnchorUuid = worldAnchorUuid,
        )

        /** Creates a Shared-Space floating note with no room coordinates until placed in Full Space. */
        fun createFloating(
            text: String,
            now: Long = System.currentTimeMillis(),
        ): Mark = create(
            text = text,
            surfaceUuid = null,
            localPose = null,
            worldPose = null,
            now = now,
        )

        fun fromJson(json: JSONObject): Mark? = runCatching {
            val parsedWorldPose = if (json.isNull("worldPose") || !json.has("worldPose")) {
                null
            } else {
                Pose3.fromJson(json.getJSONObject("worldPose"))
            }
            Mark(
                id = json.getString("id"),
                text = json.getString("text"),
                createdAt = json.optLong("createdAt", 0L),
                done = json.optBoolean("done", false),
                surfaceUuid = if (json.isNull("surfaceUuid")) null else json.optString("surfaceUuid"),
                localPose = if (json.isNull("localPose")) null else Pose3.fromJson(json.getJSONObject("localPose")),
                worldPose = parsedWorldPose,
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
