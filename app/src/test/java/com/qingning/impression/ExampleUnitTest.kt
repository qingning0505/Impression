package com.qingning.impression

import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.math.Quat
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.qingning.impression.stage.SURFACE_OFFSET
import com.qingning.impression.stage.PlaneSurface
import com.qingning.impression.stage.SurfaceTracker
import com.qingning.impression.stage.facingQuat
import com.qingning.impression.stage.floorUpFromHead
import com.qingning.impression.stage.planeNormalFromVertices
import com.qingning.impression.stage.projectOntoPlane
import com.qingning.impression.stage.shouldStartRoomPress
import com.qingning.impression.stage.shouldCollapseMark
import com.qingning.impression.stage.shouldAutoCollapseMark
import com.qingning.impression.stage.surfaceUpHint
import com.qingning.impression.content.sortRecentMarks
import com.qingning.impression.content.recentSummary
import com.qingning.impression.content.markMeta
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MarkKind
import com.qingning.impression.data.Pose3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlin.coroutines.EmptyCoroutineContext

class SpatialInteractionTest {

    @Test
    fun planeNormal_acceptsUnorderedMeshVertices() {
        val vertices = listOf(
            Vector3(-1f, -1f, 2f),
            Vector3(1f, 1f, 2f),
            Vector3(1f, -1f, 2f),
            Vector3(-1f, 1f, 2f),
        )
        val normal = planeNormalFromVertices(vertices)!!
        assertEquals(1f, abs(Vector3.dot(normal, Vector3.FORWARD)), 0.0001f)
        assertNull(planeNormalFromVertices(listOf(Vector3.ZERO, Vector3.RIGHT, Vector3.RIGHT * 2f)))
    }

    @Test
    fun systemPointerHit_projectsOntoMeasuredPlane() {
        val tracker = SurfaceTracker(CoroutineScope(EmptyCoroutineContext))
        val surface = PlaneSurface(
            uuid = "wall",
            anchorPosition = Vector3.ZERO,
            anchorRotation = Quat(0f, 0f, 0f, 1f),
            center = Vector3.ZERO,
            normal = Vector3.FORWARD,
            axisU = Vector3.RIGHT,
            axisV = Vector3.UP,
            halfWidth = 1f,
            halfHeight = 1f,
            orientation = PlaneOrientation.VERTICAL,
        )
        val camera = Vector3(0f, 0f, 2f)
        val hit = tracker.hitAt(surface, Vector3(0.3f, 0.4f, 0.02f), camera)!!
        assertVector(Vector3(0.3f, 0.4f, 0f), hit.point)
        assertNull(tracker.hitAt(surface, Vector3(0f, 0f, 0.2f), camera))
        assertNull(tracker.hitAt(surface, Vector3(2f, 0f, 0f), camera))
    }

    @Test
    fun updatedPlaneReprojectsContactWithoutDependingOnNormalSign() {
        val original = Vector3(0.3f, 1f, 2f)
        val updatedCenter = Vector3(0f, 0f, 2.04f)
        for (normal in listOf(Vector3.FORWARD, Vector3.BACK)) {
            assertVector(
                Vector3(0.3f, 1f, 2.04f),
                projectOntoPlane(original, updatedCenter, normal),
            )
        }
    }

    @Test
    fun horizontalOrientation_keepsFrontOnItsSurface() {
        val creator = Vector3(0f, 1.6f, 2f)
        val floorPoint = Vector3.ZERO
        val ceilingPoint = Vector3(0f, 2.4f, 0f)
        val floor = facingQuat(
            Vector3.UP,
            surfaceUpHint(Vector3.UP, floorPoint, creator),
        )
        val ceiling = facingQuat(
            Vector3.DOWN,
            surfaceUpHint(Vector3.DOWN, ceilingPoint, creator),
        )
        val fromRight = facingQuat(
            Vector3.UP,
            surfaceUpHint(Vector3.UP, floorPoint, Vector3(2f, 1.6f, 0f)),
        )

        assertVector(Vector3.BACK, floor.rotateVector(Vector3.UP))
        assertVector(Vector3(-1f, 0f, 0f), fromRight.rotateVector(Vector3.UP))
        assertVector(floor.rotateVector(Vector3.UP), ceiling.rotateVector(Vector3.UP))
        assertVector(Vector3.UP, floor.rotateVector(Vector3.FORWARD))
        assertVector(Vector3.DOWN, ceiling.rotateVector(Vector3.FORWARD))
    }

    @Test
    fun wallOffset_isTenMillimetersForOppositeWalls() {
        val surfacePoint = Vector3(1f, 1f, -2f)
        for (normal in listOf(Vector3.BACK, Vector3.FORWARD)) {
            val rotation = facingQuat(normal, Vector3.UP)
            val markPosition = surfacePoint + rotation.rotateVector(Vector3(0f, 0f, SURFACE_OFFSET))
            assertEquals(0.010f, Vector3.dot(markPosition - surfacePoint, normal), 0.0001f)
            assertVector(normal, rotation.rotateVector(Vector3.FORWARD))
        }
    }

    @Test
    fun recentMarks_placeCompletedLastRegardlessOfCreationTime() {
        val pose = Pose3(Vector3.ZERO, Quat(0f, 0f, 0f, 1f))
        val original = Mark.create("note", MarkKind.TEXT, null, null, pose)
        val completed = original.copy(id = "completed", createdAt = 300L, done = true)
        val older = original.copy(id = "older", createdAt = 100L, done = false)
        val newer = original.copy(id = "newer", createdAt = 200L, done = false)
        assertEquals(listOf("newer", "older", "completed"), sortRecentMarks(listOf(completed, older, newer)).map { it.id })
    }

    @Test
    fun floorOrientation_usesHeadHeadingInsteadOfContactDirection() {
        val up = floorUpFromHead(Vector3.UP, Vector3.RIGHT, Vector3.UP, Vector3.BACK)
        val rotation = facingQuat(Vector3.UP, up)
        assertVector(Vector3.RIGHT, rotation.rotateVector(Vector3.UP))
        assertVector(Vector3.UP, rotation.rotateVector(Vector3.FORWARD))
        val straightDown = floorUpFromHead(Vector3.UP, Vector3.DOWN, Vector3.BACK, Vector3.RIGHT)
        assertVector(Vector3.BACK, straightDown)
    }

    @Test
    fun distantMarks_collapseOnlyBeyondThreeMeters() {
        assertFalse(shouldCollapseMark(3f))
        assertTrue(shouldCollapseMark(3.01f))
        assertFalse(shouldCollapseMark(Float.NaN))
        assertFalse(shouldAutoCollapseMark(6f, newlyCreated = true))
        assertTrue(shouldAutoCollapseMark(6f, newlyCreated = false))
    }

    @Test
    fun roomPress_acceptsGazeAndControllerRayOnSurface() {
        assertTrue(shouldStartRoomPress(InteractionKind.GazePinch, true, false))
        assertFalse(shouldStartRoomPress(InteractionKind.GazePinch, false, false))
        assertTrue(shouldStartRoomPress(InteractionKind.RayBasedPinch, true, false))
        assertFalse(shouldStartRoomPress(InteractionKind.RayBasedPinch, false, false))
        assertTrue(shouldStartRoomPress(InteractionKind.Pointer, true, true))
        assertFalse(shouldStartRoomPress(InteractionKind.Pointer, true, false))
        assertFalse(shouldStartRoomPress(InteractionKind.Pointer, false, true))
        assertFalse(shouldStartRoomPress(InteractionKind.DirectPinch, true, true))
    }

    @Test
    fun recentSummary_countsOpenDoneAndVoice() {
        val pose = Pose3(Vector3.ZERO, Quat(0f, 0f, 0f, 1f))
        val open = Mark.create("a", MarkKind.TEXT, null, null, pose)
        val done = Mark.create("b", MarkKind.VOICE, null, null, pose).copy(done = true)
        val summary = recentSummary(listOf(open, done))
        assertEquals(1, summary.open)
        assertEquals(1, summary.done)
        assertEquals(1, summary.voice)
        assertEquals("1 条进行中 · 1 条已完成", summary.headline())
        assertEquals("所有记号仅保存在本机", recentSummary(emptyList()).headline())
    }

    @Test
    fun markMeta_describesKindAndPlacement() {
        val pose = Pose3(Vector3.ZERO, Quat(0f, 0f, 0f, 1f))
        val text = Mark.create("a", MarkKind.TEXT, null, null, pose)
        val voice = Mark.create("b", MarkKind.VOICE, "wall", null, pose)
        assertEquals("11月16日 10:00 · 文字 · 空中", markMeta(text, "11月16日 10:00"))
        assertEquals("11月16日 10:00 · 语音 · 贴在表面", markMeta(voice, "11月16日 10:00"))
    }

    private fun assertVector(expected: Vector3, actual: Vector3) {
        assertEquals(expected.x, actual.x, 0.0001f)
        assertEquals(expected.y, actual.y, 0.0001f)
        assertEquals(expected.z, actual.z, 0.0001f)
    }
}
