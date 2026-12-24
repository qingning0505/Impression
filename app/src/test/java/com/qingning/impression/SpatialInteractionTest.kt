package com.qingning.impression

import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.math.Quat
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandPose
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.qingning.impression.stage.FistOpenGestureDetector
import com.qingning.impression.stage.HandPosture
import com.qingning.impression.stage.SURFACE_OFFSET
import com.qingning.impression.stage.PlaneSurface
import com.qingning.impression.stage.SurfaceTracker
import com.qingning.impression.stage.classifyHandPosture
import com.qingning.impression.stage.facingQuat
import com.qingning.impression.stage.floorUpFromHead
import com.qingning.impression.stage.planeNormalFromVertices
import com.qingning.impression.stage.projectOntoPlane
import com.qingning.impression.stage.shouldStartRoomPress
import com.qingning.impression.stage.shouldCollapseMark
import com.qingning.impression.stage.shouldAutoCollapseMark
import com.qingning.impression.stage.surfaceUpHint
import com.qingning.impression.content.ABOUT_EASTER_EGG_TAP_WINDOW_MILLIS
import com.qingning.impression.content.InlineTextSegment
import com.qingning.impression.content.MarksSubPage
import com.qingning.impression.content.MultiTapDetector
import com.qingning.impression.content.NotebookSessionState
import com.qingning.impression.content.PinnedWindowsState
import com.qingning.impression.content.RecentSummaryKind
import com.qingning.impression.content.SettingsSection
import com.qingning.impression.content.formatMarkTime
import com.qingning.impression.content.materialSliderStep
import com.qingning.impression.content.parseInlineLinks
import com.qingning.impression.content.sortRecentMarks
import com.qingning.impression.content.recentSummary
import com.qingning.impression.content.parseNotices
import com.qingning.impression.stage.COLD_LOCATE_SETTLE_MILLIS
import com.qingning.impression.stage.GazeBloomTracker
import com.qingning.impression.stage.MARK_MIN_WIDTH_DP
import com.qingning.impression.stage.MIN_LOCATE_POSITIONED_FRAMES
import com.qingning.impression.stage.MainPanelState
import com.qingning.impression.stage.MainWindowShowAction
import com.qingning.impression.stage.MarkDisplayState
import com.qingning.impression.stage.MarkFocus
import com.qingning.impression.stage.StagePresence
import com.qingning.impression.stage.TABLETOP_TILT_LIFT
import com.qingning.impression.stage.alignToSurface
import com.qingning.impression.stage.isHorizontalUpwardRotation
import com.qingning.impression.stage.isLocateCueReady
import com.qingning.impression.stage.markPanelMaxWidthDp
import com.qingning.impression.stage.planeNormalFromMesh
import com.qingning.impression.stage.resolveMainWindowShowAction
import com.qingning.impression.stage.resolveMarkPose
import com.qingning.impression.stage.resolvePanelDisplayPose
import com.qingning.impression.stage.VOICE_NORMAL_OFFSET
import com.qingning.impression.stage.safeNormalized
import com.qingning.impression.stage.shouldRecallNotebookWindow
import com.qingning.impression.stage.stabilizePlaneUpdate
import com.qingning.impression.stage.voicePanelPose
import com.qingning.impression.data.DEFAULT_LOCATE_SOUND
import com.qingning.impression.data.LocateSound
import com.qingning.impression.data.Mark
import com.qingning.impression.data.PanelMaterialStyle
import com.qingning.impression.data.Pose3
import com.qingning.impression.data.StageDiagnostics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import java.util.TimeZone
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

        // hitOn intersects the plane, clamps slightly-off rays to the rectangle, and rejects parallel/far rays.
        val directHit = tracker.hitOn(surface, camera, Vector3(0f, 0f, -1f), camera, maxDistance = 6f)!!
        assertVector(Vector3.ZERO, directHit.point)
        assertEquals(2f, directHit.distance, 0.0001f)
        val clampedHit = tracker.hitOn(surface, camera, Vector3(1f, 0f, -1f).safeNormalized()!!, camera, maxDistance = 6f)!!
        assertVector(Vector3(1f, 0f, 0f), clampedHit.point)
        assertNull(tracker.hitOn(surface, camera, Vector3(1f, 0f, 0f), camera, maxDistance = 6f))
        assertNull(tracker.hitOn(surface, camera, Vector3(0f, 0f, -1f), camera, maxDistance = 1f))
    }

    @Test
    fun fitPlane_usesMinMaxMidpointOnAsymmetricMeshWithoutOverhang() {
        val tracker = SurfaceTracker(CoroutineScope(EmptyCoroutineContext))
        // Cluster extra vertices along the left edge (x = 0) of a 2m x 1m wall (x in [0, 2], y in [0, 1]).
        val vertices = listOf(
            Vector3(0f, 0f, 0f),
            Vector3(0f, 0.25f, 0f),
            Vector3(0f, 0.5f, 0f),
            Vector3(0f, 0.75f, 0f),
            Vector3(0f, 1f, 0f),
            Vector3(2f, 0f, 0f),
            Vector3(2f, 1f, 0f),
        )
        val indices = listOf(0, 5, 6, 0, 6, 4)
        val fit = tracker.fitPlane(vertices, indices)!!
        // True geometric midpoint stays at (1, 0.5, 0) instead of drifting left toward the dense edge.
        assertVector(Vector3(1f, 0.5f, 0f), fit.center)
        val uCoords = vertices.map { Vector3.dot(it - fit.center, fit.axisU) }
        val vCoords = vertices.map { Vector3.dot(it - fit.center, fit.axisV) }
        assertEquals(-fit.halfWidth, uCoords.min(), 0.001f)
        assertEquals(fit.halfWidth, uCoords.max(), 0.001f)
        assertEquals(-fit.halfHeight, vCoords.min(), 0.001f)
        assertEquals(fit.halfHeight, vCoords.max(), 0.001f)
    }

    @Test
    fun resolveMarkPoseAndStabilize_stayConsistentWhenAnchorOriginIsOffsetFromMeshCenter() {
        val wallRot = facingQuat(Vector3.FORWARD, Vector3.UP)
        // Mesh center sits 2 cm in front of anchorPosition along the wall normal.
        val wall = PlaneSurface(
            uuid = "wall-offset",
            anchorPosition = Vector3(0f, 1.5f, -2.00f),
            anchorRotation = Quat(0f, 0f, 0f, 1f),
            center = Vector3(0f, 1.5f, -1.98f),
            normal = Vector3.FORWARD,
            axisU = Vector3.RIGHT,
            axisV = Vector3.UP,
            halfWidth = 1f,
            halfHeight = 1f,
            orientation = PlaneOrientation.VERTICAL,
        )
        // An identical plane update must not shift anchorPosition when anchorPosition != center.
        val stabilized = stabilizePlaneUpdate(wall, wall)
        assertVector(wall.anchorPosition, stabilized.anchorPosition)
        assertVector(wall.center, stabilized.center)

        // A mark created on the mesh plane (z = -1.98) must resolve to z = -1.98 + SURFACE_OFFSET.
        val hitPoint = Vector3(0.2f, 1.6f, -1.98f)
        val localPos = wall.anchorRotation.conjugate().rotateVector(hitPoint - wall.anchorPosition)
        val mark = Mark.create(
            text = "offset-wall",
            surfaceUuid = wall.uuid,
            localPose = Pose3(localPos, wallRot),
            worldPose = Pose3(hitPoint, wallRot),
        )
        val (resolvedPos, _) = resolveMarkPose(mark, stabilized, anchorPose = null)!!
        assertVector(Vector3(0.2f, 1.6f, -1.98f + SURFACE_OFFSET), resolvedPos)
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
    fun recentMarks_placeCompletedLastAndNewestCompletionFirst() {
        val pose = Pose3(Vector3.ZERO, Quat(0f, 0f, 0f, 1f))
        val original = Mark.create("note", null, null, pose)
        val completedEarlier = original.copy(id = "done-earlier", createdAt = 400L).withDone(true, now = 500L)
        val completedJustNow = original.copy(id = "done-latest", createdAt = 50L).withDone(true, now = 900L)
        val older = original.copy(id = "older", createdAt = 100L, done = false)
        val newer = original.copy(id = "newer", createdAt = 200L, done = false)
        assertEquals(
            listOf("newer", "older", "done-latest", "done-earlier"),
            sortRecentMarks(listOf(completedEarlier, older, completedJustNow, newer)).map { it.id },
        )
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
    fun roomPress_acceptsGazeControllerRayAndMouseLeftButRejectsControllerAAndMouseRight() {
        assertTrue(shouldStartRoomPress(InteractionKind.GazePinch, true, false))
        assertFalse(shouldStartRoomPress(InteractionKind.GazePinch, false, false))
        assertTrue(shouldStartRoomPress(InteractionKind.RayBasedPinch, true, false))
        assertFalse(shouldStartRoomPress(InteractionKind.RayBasedPinch, false, false))
        // Controller pointer trigger accepted; controller A/X/grip (non-trigger) rejected.
        assertTrue(shouldStartRoomPress(InteractionKind.Pointer, true, triggerPressed = true, controllerNonTriggerPressed = false))
        assertFalse(shouldStartRoomPress(InteractionKind.Pointer, true, triggerPressed = false, controllerNonTriggerPressed = true))
        // Mouse left click (no controller non-trigger button, no secondary button) accepted on surface.
        assertTrue(shouldStartRoomPress(InteractionKind.Pointer, true, triggerPressed = false, controllerNonTriggerPressed = false, secondaryButtonPressed = false))
        // Mouse right click never creates a mark (reserved for Notebook toggle).
        assertFalse(shouldStartRoomPress(InteractionKind.Pointer, true, triggerPressed = false, controllerNonTriggerPressed = false, secondaryButtonPressed = true))
        assertFalse(shouldStartRoomPress(InteractionKind.Pointer, false, triggerPressed = true))
        assertFalse(shouldStartRoomPress(InteractionKind.DirectPinch, true, true))
    }

    @Test
    fun handFistOpenDetector_classifiesPosturesAndTriggersOnDeliberateFistRelease() {
        val idRot = Quat(0f, 0f, 0f, 1f)
        // Palm centered at origin; each finger knuckle sits 4.8 cm from palm so tipDist/proxDist
        // matches realistic hand geometry cleanly.
        fun makeHand(tipDistances: List<Float>): HandPose {
            val fingerX = listOf(-0.022f, -0.007f, 0.008f, 0.023f)
            val proxY = 0.045f
            fun atDistance(x: Float, targetDist: Float): Vector3 {
                val y = kotlin.math.sqrt((targetDist * targetDist - x * x).coerceAtLeast(0f))
                return Vector3(x, y, 0f)
            }
            val joints = listOf(
                HandJoint(Vector3.ZERO, idRot, HandJoint.Index.PALM),
                HandJoint(Vector3(fingerX[0], proxY, 0f), idRot, HandJoint.Index.INDEX_PROXIMAL),
                HandJoint(atDistance(fingerX[0], tipDistances[0]), idRot, HandJoint.Index.INDEX_TIP),
                HandJoint(Vector3(fingerX[1], proxY, 0f), idRot, HandJoint.Index.MIDDLE_PROXIMAL),
                HandJoint(atDistance(fingerX[1], tipDistances[1]), idRot, HandJoint.Index.MIDDLE_TIP),
                HandJoint(Vector3(fingerX[2], proxY, 0f), idRot, HandJoint.Index.RING_PROXIMAL),
                HandJoint(atDistance(fingerX[2], tipDistances[2]), idRot, HandJoint.Index.RING_TIP),
                HandJoint(Vector3(fingerX[3], proxY, 0f), idRot, HandJoint.Index.LITTLE_PROXIMAL),
                HandJoint(atDistance(fingerX[3], tipDistances[3]), idRot, HandJoint.Index.LITTLE_TIP),
            )
            return HandPose(joints)
        }
        val tightFist = makeHand(listOf(0.045f, 0.045f, 0.045f, 0.045f))
        // Front 3 fingers deeply curled + pinky loosely curled/occluded (not extended) counts as fist.
        val occludedPinkyFist = makeHand(listOf(0.050f, 0.050f, 0.050f, 0.068f))
        // Front 3 curled but pinky extended straight out must NOT be classified as fist.
        val pinkyExtendedHand = makeHand(listOf(0.045f, 0.045f, 0.045f, 0.098f))
        // Natural relaxed slightly-bent fingers (7.2–8.2 cm, ratio ~1.5–1.65) sit in the deadband.
        val relaxedCurvedHand = makeHand(listOf(0.072f, 0.075f, 0.074f, 0.072f))
        val slightOpenHand = makeHand(listOf(0.084f, 0.086f, 0.085f, 0.082f))
        // Full 4-finger open palm (>= 9.5 cm and ratio >= 1.85).
        val fullOpen = makeHand(listOf(0.105f, 0.112f, 0.108f, 0.100f))
        // Only 3 fingers open (pinky still bent) must NOT count as OPEN.
        val threeFingerOpen = makeHand(listOf(0.105f, 0.112f, 0.108f, 0.070f))
        // Index curled for gaze-pinch while other fingers stay open must NOT be classified as fist.
        val pinch = makeHand(listOf(0.045f, 0.11f, 0.105f, 0.10f))

        assertEquals(HandPosture.FIST, classifyHandPosture(tightFist))
        assertEquals(HandPosture.FIST, classifyHandPosture(occludedPinkyFist))
        assertEquals(HandPosture.OTHER, classifyHandPosture(pinkyExtendedHand))
        assertEquals(HandPosture.OTHER, classifyHandPosture(relaxedCurvedHand))
        assertEquals(HandPosture.OTHER, classifyHandPosture(slightOpenHand))
        assertEquals(HandPosture.OPEN, classifyHandPosture(fullOpen))
        assertEquals(HandPosture.OTHER, classifyHandPosture(threeFingerOpen))
        assertEquals(HandPosture.OTHER, classifyHandPosture(pinch))

        val detector = FistOpenGestureDetector()
        // Brief fist (< 160ms) must NOT arm.
        assertFalse(detector.updatePostures(HandPosture.FIST, HandPosture.OTHER, 1000L))
        assertFalse(detector.updatePostures(HandPosture.FIST, HandPosture.OTHER, 1100L))
        assertFalse(detector.updatePostures(HandPosture.OPEN, HandPosture.OTHER, 1150L))
        assertFalse(detector.updatePostures(HandPosture.OPEN, HandPosture.OTHER, 1250L))

        // Deliberate fist (>= 160ms, tolerating a brief <= 120ms tracking drop) followed by
        // a single-frame OPEN glitch must NOT trigger, whereas a sustained >= 80ms OPEN triggers once.
        assertFalse(detector.updatePostures(HandPosture.FIST, HandPosture.OTHER, 2000L))
        assertFalse(detector.updatePostures(HandPosture.OTHER, HandPosture.OTHER, 2060L))
        assertFalse(detector.updatePostures(HandPosture.FIST, HandPosture.OTHER, 2170L))
        // Single-frame OPEN blip dropped back to OTHER does not trigger.
        assertFalse(detector.updatePostures(HandPosture.OPEN, HandPosture.OTHER, 2230L))
        assertFalse(detector.updatePostures(HandPosture.OTHER, HandPosture.OTHER, 2250L))
        // Sustained OPEN (>= 80ms) within 700ms of last fist fires once.
        assertFalse(detector.updatePostures(HandPosture.OPEN, HandPosture.OTHER, 2300L))
        assertTrue(detector.updatePostures(HandPosture.OPEN, HandPosture.OTHER, 2380L))

        // Cooldown (800ms) prevents immediate re-trigger.
        assertFalse(detector.updatePostures(HandPosture.FIST, HandPosture.OTHER, 2500L))
        assertFalse(detector.updatePostures(HandPosture.FIST, HandPosture.OTHER, 2700L))
        assertFalse(detector.updatePostures(HandPosture.OPEN, HandPosture.OTHER, 2750L))
        assertFalse(detector.updatePostures(HandPosture.OPEN, HandPosture.OTHER, 2850L))

        // Opening after the 700ms release window expires must NOT trigger.
        assertFalse(detector.updatePostures(HandPosture.FIST, HandPosture.OTHER, 4000L))
        assertFalse(detector.updatePostures(HandPosture.FIST, HandPosture.OTHER, 4200L))
        assertFalse(detector.updatePostures(HandPosture.OTHER, HandPosture.OTHER, 4600L))
        assertFalse(detector.updatePostures(HandPosture.OPEN, HandPosture.OTHER, 4950L))
        assertFalse(detector.updatePostures(HandPosture.OPEN, HandPosture.OTHER, 5050L))

        // Post-press suppression (450ms) blocks fist arming right after a surface press / GazePinch release.
        detector.suppressFor(450L, 6000L)
        assertFalse(detector.updatePostures(HandPosture.FIST, HandPosture.OTHER, 6100L))
        assertFalse(detector.updatePostures(HandPosture.FIST, HandPosture.OTHER, 6350L))
        assertFalse(detector.updatePostures(HandPosture.OPEN, HandPosture.OTHER, 6440L))
        // Once the 450ms suppression has elapsed, a fresh deliberate fist -> open works again.
        assertFalse(detector.updatePostures(HandPosture.FIST, HandPosture.OTHER, 6500L))
        assertFalse(detector.updatePostures(HandPosture.FIST, HandPosture.OTHER, 6670L))
        assertFalse(detector.updatePostures(HandPosture.OPEN, HandPosture.OTHER, 6750L))
        assertTrue(detector.updatePostures(HandPosture.OPEN, HandPosture.OTHER, 6840L))
    }

    @Test
    fun recentSummary_countsOpenAndDone() {
        val pose = Pose3(Vector3.ZERO, Quat(0f, 0f, 0f, 1f))
        val open = Mark.create("a", null, null, pose)
        val done = Mark.create("b", null, null, pose).copy(done = true)
        val summary = recentSummary(listOf(open, done))
        assertEquals(1, summary.open)
        assertEquals(1, summary.done)
        assertEquals(RecentSummaryKind.OPEN_AND_DONE, summary.kind())
        assertEquals(RecentSummaryKind.OPEN_ONLY, recentSummary(listOf(open)).kind())
        assertEquals(RecentSummaryKind.EMPTY, recentSummary(emptyList()).kind())
    }

    @Test
    fun formatMarkTime_respectsLocalePattern() {
        val previousTz = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        try {
            // 2026-12-02T08:30:00Z
            val timestamp = 1796200200000L
            assertEquals("Dec 2, 08:30", formatMarkTime(timestamp, "MMM d, HH:mm", Locale.US))
            assertEquals("12月2日 08:30", formatMarkTime(timestamp, "M月d日 HH:mm", Locale.CHINA))
        } finally {
            TimeZone.setDefault(previousTz)
        }
    }

    @Test
    fun planeNormalFromMesh_handlesBowtieOrderAndMixedTriangleWinding() {
        // Bowtie vertex order would cancel out Newell's polygon normal; triangle indices remain exact.
        val vertices = listOf(
            Vector3(-1f, -1f, 0f),
            Vector3(1f, 1f, 0f),
            Vector3(1f, -1f, 0f),
            Vector3(-1f, 1f, 0f),
        )
        val mixedIndices = listOf(0, 2, 1, 0, 1, 3)
        val normal = planeNormalFromMesh(vertices, mixedIndices)!!
        assertEquals(1f, abs(Vector3.dot(normal, Vector3.FORWARD)), 0.0001f)
    }

    @Test
    fun stabilizePlaneUpdate_ignoresWallObb90DegreeSwapAndCentroidDrift() {
        val initialAnchorRot = Quat(0f, 0f, 0f, 1f)
        val previous = PlaneSurface(
            uuid = "wall-1",
            anchorPosition = Vector3(0f, 1.5f, -2f),
            anchorRotation = initialAnchorRot,
            center = Vector3(0f, 1.5f, -2f),
            normal = Vector3.FORWARD,
            axisU = Vector3.RIGHT,
            axisV = Vector3.UP,
            halfWidth = 1.2f,
            halfHeight = 1.0f,
            orientation = PlaneOrientation.VERTICAL,
        )
        // Mark created at (0.3, 1.6, -2.0) facing +Z with UP = +Y.
        val markPoint = Vector3(0.3f, 1.6f, -2f)
        val markRot = facingQuat(Vector3.FORWARD, Vector3.UP)
        val localPos = previous.anchorRotation.conjugate().rotateVector(markPoint - previous.anchorPosition)
        val localRot = previous.anchorRotation.conjugate() * markRot

        // Runtime refits the OBB: rotates anchor quaternion by 90 degrees around +Z and shifts center sideways.
        // Depth shifts by 20mm (beyond the 15mm jitter deadband) so a genuine plane refinement is tracked.
        val rot90Z = Quat(0f, 0f, kotlin.math.sin(Math.PI / 4.0).toFloat(), kotlin.math.cos(Math.PI / 4.0).toFloat())
        val incoming = previous.copy(
            anchorPosition = Vector3(0.4f, 1.5f, -2.02f),
            anchorRotation = rot90Z,
            center = Vector3(0.4f, 1.5f, -2.02f),
            halfWidth = 1.6f,
            halfHeight = 1.2f,
        )
        val stabilized = stabilizePlaneUpdate(previous, incoming)
        val restoredRot = alignToSurface(stabilized.anchorRotation * localRot, stabilized.normal)
        val restoredPos = projectOntoPlane(
            stabilized.anchorPosition + stabilized.anchorRotation.rotateVector(localPos),
            stabilized.anchorPosition,
            stabilized.normal,
        )

        assertVector(Vector3.FORWARD, restoredRot.rotateVector(Vector3.FORWARD))
        assertVector(Vector3.UP, restoredRot.rotateVector(Vector3.UP))
        assertVector(Vector3(0.3f, 1.6f, -2.02f), restoredPos)
    }

    @Test
    fun stabilizePlaneUpdate_suppressesSmallWallDepthJitterButAcceptsRecenter() {
        val previous = PlaneSurface(
            uuid = "wall-jitter",
            anchorPosition = Vector3(0f, 1.5f, -2.000f),
            anchorRotation = Quat(0f, 0f, 0f, 1f),
            center = Vector3(0f, 1.5f, -2.000f),
            normal = Vector3.FORWARD,
            axisU = Vector3.RIGHT,
            axisV = Vector3.UP,
            halfWidth = 1.2f,
            halfHeight = 1.0f,
            orientation = PlaneOrientation.VERTICAL,
        )
        // Small 8mm forward/backward tracking noise must be ignored by the 15mm depth deadband.
        val jitterForward = previous.copy(
            anchorPosition = Vector3(0.1f, 1.5f, -1.992f),
            center = Vector3(0.1f, 1.5f, -1.992f),
        )
        val stabilizedJitter = stabilizePlaneUpdate(previous, jitterForward)
        assertVector(Vector3(0f, 1.5f, -2.000f), stabilizedJitter.anchorPosition)

        // When a recenter occurs, the updated plane frame must be adopted immediately.
        val recentered = previous.copy(
            anchorPosition = Vector3(0.8f, 1.5f, -1.400f),
            center = Vector3(0.8f, 1.5f, -1.400f),
        )
        val afterRecenter = stabilizePlaneUpdate(previous, recentered, acceptRecenter = true)
        assertVector(Vector3(0.8f, 1.5f, -1.400f), afterRecenter.anchorPosition)
    }

    @Test
    fun stabilizePlaneUpdate_ignoresHorizontalObb90DegreeSwap() {
        val previous = PlaneSurface(
            uuid = "table-1",
            anchorPosition = Vector3(0f, 0.75f, -1.2f),
            anchorRotation = Quat(0f, 0f, 0f, 1f),
            center = Vector3(0f, 0.75f, -1.2f),
            normal = Vector3.UP,
            axisU = Vector3.RIGHT,
            axisV = Vector3.BACK,
            halfWidth = 0.8f,
            halfHeight = 0.6f,
            orientation = PlaneOrientation.HORIZONTAL_UPWARD,
        )
        val markPoint = Vector3(0.2f, 0.75f, -1.1f)
        val markRot = facingQuat(Vector3.UP, Vector3.BACK)
        val localPos = previous.anchorRotation.conjugate().rotateVector(markPoint - previous.anchorPosition)
        val localRot = previous.anchorRotation.conjugate() * markRot

        // Table OBB rotates 90 degrees around +Y when expanded.
        val rot90Y = Quat(0f, kotlin.math.sin(Math.PI / 4.0).toFloat(), 0f, kotlin.math.cos(Math.PI / 4.0).toFloat())
        val incoming = previous.copy(
            anchorPosition = Vector3(0.25f, 0.75f, -1.2f),
            anchorRotation = rot90Y,
            center = Vector3(0.25f, 0.75f, -1.2f),
            halfWidth = 1.1f,
            halfHeight = 0.8f,
        )
        val stabilized = stabilizePlaneUpdate(previous, incoming)
        val restoredRot = alignToSurface(stabilized.anchorRotation * localRot, stabilized.normal)
        val restoredPos = projectOntoPlane(
            stabilized.anchorPosition + stabilized.anchorRotation.rotateVector(localPos),
            stabilized.center,
            stabilized.normal,
        )

        assertVector(Vector3.UP, restoredRot.rotateVector(Vector3.FORWARD))
        assertVector(Vector3.BACK, restoredRot.rotateVector(Vector3.UP))
        assertVector(markPoint, restoredPos)
    }

    @Test
    fun alignToSurface_keepsWallMarksUprightEvenIfSavedRotationRolled90Degrees() {
        val rolledWallRot = facingQuat(Vector3.FORWARD, Vector3.RIGHT)
        val aligned = alignToSurface(rolledWallRot, Vector3.FORWARD)
        assertVector(Vector3.FORWARD, aligned.rotateVector(Vector3.FORWARD))
        assertVector(Vector3.UP, aligned.rotateVector(Vector3.UP))
    }

    @Test
    fun markPanelMaxWidthDp_scalesWithFontSizeAndCharsPerLineAndHonorsMinWidth() {
        assertEquals(296, MARK_MIN_WIDTH_DP)
        assertEquals(344f, markPanelMaxWidthDp(fontSizeSp = 24, charsPerLine = 12).value, 0.001f)
        // Small font/chars clamp up to the 24sp x 10-char baseline (296dp) minimum width.
        assertEquals(296f, markPanelMaxWidthDp(fontSizeSp = 16, charsPerLine = 10).value, 0.001f)
        assertEquals(504f, markPanelMaxWidthDp(fontSizeSp = 32, charsPerLine = 14).value, 0.001f)
    }

    @Test
    fun stageDiagnostics_ringBufferRetainsNewestAndClears() {
        val diag = StageDiagnostics(capacity = 3)
        diag.record("Plane", "e1")
        diag.record("Plane", "e2")
        diag.record("Anchor", "e3")
        diag.record("Recenter", "e4")
        val snap = diag.snapshot()
        assertEquals(3, snap.size)
        assertTrue(snap[0].contains("[Plane] e2"))
        assertTrue(snap[1].contains("[Anchor] e3"))
        assertTrue(snap[2].contains("[Recenter] e4"))
        assertEquals(1, diag.snapshot(limit = 1).size)
        diag.clear()
        assertTrue(diag.snapshot().isEmpty())
    }

    @Test
    fun markCreate_preservesOptionalWorldAnchorUuid() {
        val pose = Pose3(Vector3.ZERO, Quat(0f, 0f, 0f, 1f))
        val mark = Mark.create("hello", "plane-1", null, pose, worldAnchorUuid = "wa-123")
        assertEquals("wa-123", mark.worldAnchorUuid)
    }

    @Test
    fun alignToSurface_removesTiltButKeepsSideAndUp() {
        // A wall facing +Z; the stored rotation is tilted ~10 degrees off the refitted plane.
        val tiltedNormal = (Vector3.FORWARD + Vector3.RIGHT * 0.18f).let { it / it.length() }
        val saved = facingQuat(tiltedNormal, Vector3.UP)
        val aligned = alignToSurface(saved, Vector3.FORWARD)
        assertVector(Vector3.FORWARD, aligned.rotateVector(Vector3.FORWARD))
        assertEquals(1f, Vector3.dot(aligned.rotateVector(Vector3.UP), Vector3.UP), 0.0001f)
        // A plane normal reported with the opposite sign must not flip the panel to the back.
        val flipped = alignToSurface(saved, Vector3.BACK)
        assertVector(Vector3.FORWARD, flipped.rotateVector(Vector3.FORWARD))
        // With the tilt removed, every panel edge stays at the same distance from the wall.
        for (corner in listOf(Vector3(0.12f, 0.1f, 0f), Vector3(-0.12f, -0.1f, 0f))) {
            assertEquals(0f, Vector3.dot(aligned.rotateVector(corner), Vector3.FORWARD), 0.0001f)
        }
    }

    @Test
    fun parseNotices_splitsIntroSectionsAndLinks() {
        val rawZh = """
            本页列出部分直接依赖。

            PICO Spatial SDK
            使用 PICO Spatial SDK 许可。
            官方开源声明：https://example.com/a

            AndroidX
            Apache License 2.0。
            Apache License 2.0：https://www.apache.org/licenses/LICENSE-2.0
        """.trimIndent()
        val noticesZh = parseNotices(rawZh)
        assertEquals("本页列出部分直接依赖。", noticesZh.intro)
        assertEquals(listOf("PICO Spatial SDK", "AndroidX"), noticesZh.sections.map { it.title })
        assertEquals(listOf("使用 PICO Spatial SDK 许可。"), noticesZh.sections[0].lines)
        assertEquals(listOf("官方开源声明" to "https://example.com/a"), noticesZh.sections[0].links)
        assertEquals(listOf("Apache License 2.0" to "https://www.apache.org/licenses/LICENSE-2.0"), noticesZh.sections[1].links)

        val rawEn = """
            Selected direct dependencies.

            PICO Spatial SDK
            Licensed under PICO Spatial SDK License.
            Official Notices: https://example.com/a
        """.trimIndent()
        val noticesEn = parseNotices(rawEn)
        assertEquals("Selected direct dependencies.", noticesEn.intro)
        assertEquals(listOf("PICO Spatial SDK"), noticesEn.sections.map { it.title })
        assertEquals(listOf("Official Notices" to "https://example.com/a"), noticesEn.sections[0].links)
    }

    @Test
    fun materialSliderStep_preservesThinAtIndexZero() {
        assertEquals(0, materialSliderStep(PanelMaterialStyle.THIN))
        assertEquals(1, materialSliderStep(PanelMaterialStyle.REGULAR))
        assertEquals(2, materialSliderStep(PanelMaterialStyle.THICK))
        assertEquals(3, materialSliderStep(PanelMaterialStyle.THICKEST))
    }

    @Test
    fun mainWindowShowAction_neverSpawnsDuplicateWhenWindowIsAlive() {
        // Already visible: do nothing, even if caller allows creating a new window.
        assertEquals(
            MainWindowShowAction.NO_OP,
            resolveMainWindowShowAction(isVisible = true, hasLiveWindow = true, allowCreate = true),
        )
        // Minimized default window is still alive: only restore, never open a second tagged window.
        assertEquals(
            MainWindowShowAction.RESTORE_ONLY,
            resolveMainWindowShowAction(isVisible = false, hasLiveWindow = true, allowCreate = true),
        )
        assertEquals(
            MainWindowShowAction.RESTORE_ONLY,
            resolveMainWindowShowAction(isVisible = false, hasLiveWindow = true, allowCreate = false),
        )
        // User explicitly closed window (no live window): open only when explicitly summoning.
        assertEquals(
            MainWindowShowAction.OPEN_NEW,
            resolveMainWindowShowAction(isVisible = false, hasLiveWindow = false, allowCreate = true),
        )
        // Stage teardown with no live window must not recreate a closed window.
        assertEquals(
            MainWindowShowAction.NO_OP,
            resolveMainWindowShowAction(isVisible = false, hasLiveWindow = false, allowCreate = false),
        )
        // Live minimized window recalls near the user only on explicit summon when out of view.
        assertEquals(
            MainWindowShowAction.RECALL_NEAR_USER,
            resolveMainWindowShowAction(isVisible = false, hasLiveWindow = true, allowCreate = true, shouldRecall = true),
        )
        assertEquals(
            MainWindowShowAction.RESTORE_ONLY,
            resolveMainWindowShowAction(isVisible = false, hasLiveWindow = true, allowCreate = false, shouldRecall = true),
        )
        assertEquals(
            MainWindowShowAction.NO_OP,
            resolveMainWindowShowAction(isVisible = true, hasLiveWindow = true, allowCreate = true, shouldRecall = true),
        )
    }

    @Test
    fun shouldRecallNotebookWindow_triggersOnlyWhenWalkedFarOrTurnedAway() {
        fun yawQuat(degrees: Double): Quat {
            val half = Math.toRadians(degrees) / 2.0
            return Quat(0f, kotlin.math.sin(half).toFloat(), 0f, kotlin.math.cos(half).toFloat())
        }
        val anchor = Vector3(0f, 1.6f, 0f) to yawQuat(0.0)
        // Missing poses never force a recall.
        assertFalse(shouldRecallNotebookWindow(null, anchor))
        assertFalse(shouldRecallNotebookWindow(anchor, null))
        // Staying within 1.2m and turning < 50 deg restores in-place.
        assertFalse(shouldRecallNotebookWindow(anchor, Vector3(0.8f, 1.6f, 0.4f) to yawQuat(35.0)))
        assertFalse(shouldRecallNotebookWindow(anchor, Vector3(1.19f, 1.6f, 0f) to yawQuat(49.0)))
        // Walking >= 1.2m away triggers recall.
        assertTrue(shouldRecallNotebookWindow(anchor, Vector3(1.21f, 1.6f, 0f) to yawQuat(0.0)))
        // Turning >= 50 deg away triggers recall even when standing in the exact same spot.
        assertTrue(shouldRecallNotebookWindow(anchor, Vector3(0f, 1.6f, 0f) to yawQuat(50.5)))
        assertTrue(shouldRecallNotebookWindow(anchor, Vector3(0f, 1.6f, 0f) to yawQuat(-120.0)))

        // In-memory session state retains tab, settings section, and sub-page across window recreation.
        NotebookSessionState.resetForTest()
        NotebookSessionState.destination = 1
        NotebookSessionState.settingsSection = SettingsSection.MARKS
        NotebookSessionState.marksSubPage = MarksSubPage.LOCATE_SOUND
        assertEquals(1, NotebookSessionState.destination)
        assertEquals(SettingsSection.MARKS, NotebookSessionState.settingsSection)
        assertEquals(MarksSubPage.LOCATE_SOUND, NotebookSessionState.marksSubPage)
        NotebookSessionState.resetForTest()
    }

    @Test
    fun mainPanelState_distinguishesMinimizedFromDestroyedAndConsumesAutoHideOnce() {
        MainPanelState.resetForTest()
        val token = 42
        MainPanelState.reportWindowCreated(token)
        assertTrue(MainPanelState.hasLiveWindow)
        assertFalse(MainPanelState.visible)

        MainPanelState.reportWindowVisible(token, true)
        assertTrue(MainPanelState.hasLiveWindow)
        assertTrue(MainPanelState.visible)

        // Minimizing (onStop) hides the window while keeping hasLiveWindow true.
        MainPanelState.reportWindowVisible(token, false)
        assertTrue(MainPanelState.hasLiveWindow)
        assertFalse(MainPanelState.visible)

        // Closing (onDestroy) clears both flags.
        MainPanelState.reportWindowDestroyed(token)
        assertFalse(MainPanelState.hasLiveWindow)
        assertFalse(MainPanelState.visible)

        // One-shot locate-mark auto-hide flag consumes once.
        MainPanelState.requestAutoHideOnStageEnter()
        assertTrue(MainPanelState.consumeAutoHideOnStageEnter())
        assertFalse(MainPanelState.consumeAutoHideOnStageEnter())
        MainPanelState.resetForTest()
    }

    @Test
    fun stagePresence_ignoresDelayedDisposeFromSupersededStageSession() {
        StagePresence.resetForTest()
        val first = StagePresence.nextSessionToken()
        StagePresence.onEnter(first)
        assertTrue(StagePresence.active)
        assertFalse(StagePresence.backgrounded)

        assertTrue(StagePresence.onBackgrounded(first))
        assertFalse(StagePresence.active)
        assertTrue(StagePresence.backgrounded)

        // New Stage opens before the old Stage finishes disposing.
        val second = StagePresence.nextSessionToken()
        StagePresence.onEnter(second)
        assertTrue(StagePresence.active)
        assertFalse(StagePresence.backgrounded)

        // Delayed ON_DESTROY / onDispose from the first Stage must not clobber the second Stage.
        assertFalse(StagePresence.onDestroyed(first))
        assertFalse(StagePresence.onDisposed(first))
        assertTrue(StagePresence.active)

        assertTrue(StagePresence.onDisposed(second))
        assertFalse(StagePresence.active)
        assertFalse(StagePresence.backgrounded)
        StagePresence.resetForTest()
    }

    @Test
    fun locateCue_waitsForResumePosePositionAndFadeOnColdEntryOnly() {
        // Cold entry: blocked until resumed, valid HMD pose, positioned >= 2 frames, and settle elapsed.
        assertFalse(
            isLocateCueReady(
                coldEntry = true,
                stageStarted = true,
                stageResumed = false,
                hasValidHmdPose = true,
                positionedFrames = MIN_LOCATE_POSITIONED_FRAMES,
                resumedAtMillis = 1000L,
                nowMillis = 2000L,
            ),
        )
        assertFalse(
            isLocateCueReady(
                coldEntry = true,
                stageStarted = true,
                stageResumed = true,
                hasValidHmdPose = false,
                positionedFrames = MIN_LOCATE_POSITIONED_FRAMES,
                resumedAtMillis = 1000L,
                nowMillis = 2000L,
            ),
        )
        assertFalse(
            isLocateCueReady(
                coldEntry = true,
                stageStarted = true,
                stageResumed = true,
                hasValidHmdPose = true,
                positionedFrames = 1,
                resumedAtMillis = 1000L,
                nowMillis = 2000L,
            ),
        )
        assertFalse(
            isLocateCueReady(
                coldEntry = true,
                stageStarted = true,
                stageResumed = true,
                hasValidHmdPose = true,
                positionedFrames = MIN_LOCATE_POSITIONED_FRAMES,
                resumedAtMillis = 1000L,
                nowMillis = 1000L + COLD_LOCATE_SETTLE_MILLIS - 1L,
            ),
        )
        assertTrue(
            isLocateCueReady(
                coldEntry = true,
                stageStarted = true,
                stageResumed = true,
                hasValidHmdPose = true,
                positionedFrames = MIN_LOCATE_POSITIONED_FRAMES,
                resumedAtMillis = 1000L,
                nowMillis = 1000L + COLD_LOCATE_SETTLE_MILLIS,
            ),
        )

        // Warm entry already inside Full Space: fires immediately once mark is positioned.
        assertTrue(
            isLocateCueReady(
                coldEntry = false,
                stageStarted = true,
                stageResumed = false,
                hasValidHmdPose = true,
                positionedFrames = MIN_LOCATE_POSITIONED_FRAMES,
                resumedAtMillis = null,
                nowMillis = 1000L,
            ),
        )
        assertFalse(
            isLocateCueReady(
                coldEntry = false,
                stageStarted = true,
                stageResumed = true,
                hasValidHmdPose = true,
                positionedFrames = 0,
                resumedAtMillis = 1000L,
                nowMillis = 5000L,
            ),
        )
    }

    @Test
    fun markFocus_defersActivationUntilStageConfirmsReadyAndHasDistinctSounds() {
        MarkFocus.resetForTest()
        MarkFocus.requestLocate("mark-1", coldEntry = true)
        assertEquals("mark-1", MarkFocus.pendingMarkId)
        assertTrue(MarkFocus.pendingColdEntry)
        assertNull(MarkFocus.highlightedMarkId)

        assertFalse(MarkFocus.activatePending("other-mark"))
        assertTrue(MarkFocus.activatePending("mark-1"))
        assertNull(MarkFocus.pendingMarkId)
        assertEquals("mark-1", MarkFocus.highlightedMarkId)
        assertEquals(1, MarkFocus.highlightSeq)

        MarkFocus.clear("mark-1")
        assertNull(MarkFocus.highlightedMarkId)

        MarkFocus.requestPlace("mark-place")
        assertEquals("mark-place", MarkFocus.pendingPlaceMarkId)
        MarkFocus.clearAll()
        assertNull(MarkFocus.pendingPlaceMarkId)
        assertNull(MarkFocus.pendingMarkId)
        assertNull(MarkFocus.highlightedMarkId)
        assertFalse(MarkFocus.pendingColdEntry)

        MarkFocus.resetForTest()

        assertEquals(1000L, COLD_LOCATE_SETTLE_MILLIS)
        assertEquals(LocateSound.WARM, DEFAULT_LOCATE_SOUND)
        assertEquals(
            listOf(
                LocateSound.NONE,
                LocateSound.WARM,
                LocateSound.ECHO,
                LocateSound.BELL,
                LocateSound.RISE,
            ),
            LocateSound.entries,
        )
        assertNull(LocateSound.NONE.assetFileName)
        val files = LocateSound.entries.mapNotNull { it.assetFileName }
        assertEquals(4, files.size)
        assertEquals(files.size, files.toSet().size)
        assertTrue(
            LocateSound.entries
                .filter { it != LocateSound.NONE }
                .all { it.assetFileName?.endsWith(".wav") == true && it.durationMillis >= 500L },
        )
    }

    @Test
    fun voicePanelPose_anchorsDirectlyAtLandingPointOnWallsAndTabletops() {
        val wallPoint = Vector3(0.4f, 1.3f, -2.0f)
        val wallRot = facingQuat(Vector3.FORWARD, Vector3.UP)
        val (wallVoicePos, wallVoiceRot) = voicePanelPose(wallPoint, Vector3.FORWARD, wallRot)
        assertVector(
            Vector3(0.4f, 1.3f, -2.0f + VOICE_NORMAL_OFFSET),
            wallVoicePos,
        )
        assertVector(Vector3.FORWARD, wallVoiceRot.rotateVector(Vector3.FORWARD))
        assertVector(Vector3.UP, wallVoiceRot.rotateVector(Vector3.UP))

        val tablePoint = Vector3(0.2f, 0.75f, -1.0f)
        val tableRot = facingQuat(Vector3.UP, Vector3.BACK)
        val (tableVoicePos, tableVoiceRot) = voicePanelPose(tablePoint, Vector3.UP, tableRot)
        assertVector(
            Vector3(0.2f, 0.75f + VOICE_NORMAL_OFFSET, -1.0f),
            tableVoicePos,
        )
        assertVector(Vector3.UP, tableVoiceRot.rotateVector(Vector3.FORWARD))
        assertVector(Vector3.BACK, tableVoiceRot.rotateVector(Vector3.UP))
    }

    @Test
    fun safeNormalized_rejectsZeroTinyAndOverflowingLength() {
        assertNull(Vector3.ZERO.safeNormalized())
        // Finite components whose squared sum overflows Float to Infinity must return null, not throw.
        assertNull(Vector3(1e25f, 1e25f, 0f).safeNormalized())
        val tinyQuat = Quat(1e-7f, 0f, 0f, 0f).safeNormalized()
        assertEquals(0f, tinyQuat.x, 0.0001f)
        assertEquals(0f, tinyQuat.y, 0.0001f)
        assertEquals(0f, tinyQuat.z, 0.0001f)
        assertEquals(1f, tinyQuat.w, 0.0001f)
        val scaledQuat = Quat(0f, 0f, 3f, 4f).safeNormalized()
        assertEquals(0.6f, scaledQuat.z, 0.0001f)
        assertEquals(0.8f, scaledQuat.w, 0.0001f)
    }

    @Test
    fun tabletopDisplayPose_tiltsTowardViewerWhileWallsStayFlush() {
        // Viewer at (0, 1.5, +1.0) looking toward -Z at a coffee table at y = 0.75.
        val tableContact = Vector3(0f, 0.75f, 0f)
        val tableRot = facingQuat(Vector3.UP, Vector3.BACK)
        val tableSurfacePos = tableContact + Vector3.UP * SURFACE_OFFSET
        assertTrue(isHorizontalUpwardRotation(tableRot))

        // Expanded tabletop panel lifts cleanly and tilts toward +Z (viewer).
        val (tiltedPos, tiltedRot) = resolvePanelDisplayPose(tableSurfacePos, tableRot, expanded = true)
        assertVector(Vector3(0f, 0.75f + TABLETOP_TILT_LIFT, 0f), tiltedPos)
        val tiltedFront = tiltedRot.rotateVector(Vector3.FORWARD)
        val tiltedUp = tiltedRot.rotateVector(Vector3.UP)
        assertTrue("Tilted front should face toward viewer (+Z)", tiltedFront.z > 0.45f)
        assertTrue("Tilted front should still angle upward (+Y)", tiltedFront.y > 0.75f)
        assertTrue("Tilted card top should rise upward (+Y)", tiltedUp.y > 0.45f)

        // Tall multi-line tabletop card lifts dynamically so its bottom edge never clips below the desk.
        val tallHeight = 0.34f
        val (tallPos, tallRot) = resolvePanelDisplayPose(
            surfacePosition = tableSurfacePos,
            surfaceRotation = tableRot,
            expanded = true,
            panelHeightMeters = tallHeight,
        )
        val bottomEdgeY = (tallPos - tallRot.rotateVector(Vector3.UP) * (tallHeight * 0.5f)).y
        assertEquals(0.75f + SURFACE_OFFSET, bottomEdgeY, 0.001f)

        // Collapsed tabletop circle sits flush at SURFACE_OFFSET with flat normal.
        val (collapsedPos, collapsedRot) = resolvePanelDisplayPose(tableSurfacePos, tableRot, expanded = false)
        assertVector(tableSurfacePos, collapsedPos)
        assertVector(Vector3.UP, collapsedRot.rotateVector(Vector3.FORWARD))

        // Expanded wall mark stays strictly flush parallel to the wall without tilt.
        val wallRot = facingQuat(Vector3.FORWARD, Vector3.UP)
        val wallSurfacePos = Vector3(0f, 1.4f, -2f + SURFACE_OFFSET)
        assertFalse(isHorizontalUpwardRotation(wallRot))
        val (wallDisplayPos, wallDisplayRot) = resolvePanelDisplayPose(wallSurfacePos, wallRot, expanded = true)
        assertVector(wallSurfacePos, wallDisplayPos)
        assertVector(Vector3.FORWARD, wallDisplayRot.rotateVector(Vector3.FORWARD))
        assertVector(Vector3.UP, wallDisplayRot.rotateVector(Vector3.UP))
    }

    @Test
    fun gazeBloomTracker_dwellsSilentlyHoldsWhileReadingReleasesAwayAndHonorsManualCollapseCooldown() {
        val tracker = GazeBloomTracker()
        val eyeOrigin = Vector3(0f, 1.6f, 0f)
        val markPos = Vector3(0f, 1.6f, -2.5f)
        val positions = mapOf("m1" to markPos)
        val candidates = setOf("m1")
        val straightAhead = Vector3(0f, 0f, -1f)
        val lookAway = Vector3(1f, 0f, 0f)
        // ~10 deg off-axis: outside enter cone (8.1 deg) but inside wider reading cone (13.1 deg).
        val readingOffset = Vector3(0.175f, 0f, -1f).safeNormalized()!!

        // Brief glance (< 420ms) does not bloom.
        assertTrue(tracker.update(eyeOrigin, straightAhead, positions, candidates, 1000L).isEmpty())
        assertTrue(tracker.update(eyeOrigin, straightAhead, positions, candidates, 1400L).isEmpty())

        // Sustained dwell (>= 420ms) blooms silently.
        assertEquals(setOf("m1"), tracker.update(eyeOrigin, straightAhead, positions, candidates, 1420L))

        // Shifting eyes across the card text (~10 deg) keeps the card steadily open.
        assertEquals(setOf("m1"), tracker.update(eyeOrigin, readingOffset, positions, candidates, 2400L))
        assertEquals(setOf("m1"), tracker.update(eyeOrigin, readingOffset, positions, candidates, 4500L))

        // Looking completely away holds until 2200ms elapses, then folds back quietly.
        assertEquals(setOf("m1"), tracker.update(eyeOrigin, lookAway, positions, candidates, 6600L))
        assertTrue(tracker.update(eyeOrigin, lookAway, positions, candidates, 6700L).isEmpty())

        // Manual collapse suppression blocks immediate re-bloom even while eyes stay fixed on the anchor.
        tracker.suppressMark("m1", durationMillis = 2500L, nowMillis = 7000L)
        assertTrue(tracker.update(eyeOrigin, straightAhead, positions, candidates, 7500L).isEmpty())
        assertTrue(tracker.update(eyeOrigin, straightAhead, positions, candidates, 9499L).isEmpty())
        // Once cooldown expires, a fresh calm dwell blooms again.
        assertTrue(tracker.update(eyeOrigin, straightAhead, positions, candidates, 9500L).isEmpty())
        assertEquals(setOf("m1"), tracker.update(eyeOrigin, straightAhead, positions, candidates, 9920L))
    }

    @Test
    fun markDisplayState_coordinatesDistanceAutoCollapseManualOverrideAndGazeBloom() {
        val state = MarkDisplayState()
        val markPos = Vector3(0f, 1.6f, -3.5f)
        val eyeOrigin = Vector3(0f, 1.6f, 0f)
        val gazeDir = Vector3(0f, 0f, -1f)

        // Newly created distant mark stays open until user walks near or manually collapses it.
        state.beginCreate("m1")
        state.finishCreate("m1", saved = true)
        assertFalse(state.updateDistanceAndCheckBloomCandidate("m1", distanceMeters = 3.5f, highlightedMarkId = null))
        assertTrue(state.isExpanded("m1", highlightedMarkId = null))

        // Older distant mark auto-collapses and becomes eligible for Gaze-Bloom.
        assertTrue(state.updateDistanceAndCheckBloomCandidate("m2", distanceMeters = 3.5f, highlightedMarkId = null))
        assertFalse(state.isExpanded("m2", highlightedMarkId = null))

        // Resting gaze for 420ms silently blooms the collapsed mark.
        state.updateGazeBloom(true, eyeOrigin, gazeDir, mapOf("m2" to markPos), setOf("m2"), nowUptime = 1000L)
        assertFalse(state.isExpanded("m2", highlightedMarkId = null))
        state.updateGazeBloom(true, eyeOrigin, gazeDir, mapOf("m2" to markPos), setOf("m2"), nowUptime = 1420L)
        assertTrue(state.isExpanded("m2", highlightedMarkId = null))

        // Walking back inside 3m restores an auto-collapsed mark, unless user manually collapsed it.
        state.setManualExpanded("m2", expanded = false, nowUptime = 2000L)
        assertFalse(state.isExpanded("m2", highlightedMarkId = null))
        state.updateDistanceAndCheckBloomCandidate("m2", distanceMeters = 1.5f, highlightedMarkId = null)
        assertFalse(state.isExpanded("m2", highlightedMarkId = null))

        // Locate highlight forces expansion immediately.
        state.forceExpandForLocate("m2")
        assertTrue(state.isExpanded("m2", highlightedMarkId = null))
    }

    @Test
    fun markDisplayState_resetsPendingDwellWhenGazeBloomPausesOrCandidatesEmpty() {
        val state = MarkDisplayState()
        val markPos = Vector3(0f, 1.6f, -3.5f)
        val eyeOrigin = Vector3(0f, 1.6f, 0f)
        val gazeDir = Vector3(0f, 0f, -1f)
        val positions = mapOf("m1" to markPos)

        assertTrue(state.updateDistanceAndCheckBloomCandidate("m1", distanceMeters = 3.5f, highlightedMarkId = null))

        // Dwell 200ms (< 420ms), then disable gaze-bloom (e.g. text input opened) before blooming.
        state.updateGazeBloom(true, eyeOrigin, gazeDir, positions, setOf("m1"), nowUptime = 1000L)
        state.updateGazeBloom(true, eyeOrigin, gazeDir, positions, setOf("m1"), nowUptime = 1200L)
        assertFalse(state.isExpanded("m1", highlightedMarkId = null))
        state.updateGazeBloom(false, eyeOrigin, gazeDir, positions, setOf("m1"), nowUptime = 1250L)

        // Resuming 10s later must NOT trigger an instant 0ms bloom on the first frame.
        state.updateGazeBloom(true, eyeOrigin, gazeDir, positions, setOf("m1"), nowUptime = 11_250L)
        assertFalse(state.isExpanded("m1", highlightedMarkId = null))
        state.updateGazeBloom(true, eyeOrigin, gazeDir, positions, setOf("m1"), nowUptime = 11_670L)
        assertTrue(state.isExpanded("m1", highlightedMarkId = null))

        // Same reset guarantee when candidateIds briefly empties before a dwell finishes.
        state.setManualExpanded("m1", expanded = false, nowUptime = 12_000L)
        state.updateGazeBloom(true, eyeOrigin, gazeDir, positions, setOf("m1"), nowUptime = 15_000L)
        state.updateGazeBloom(true, eyeOrigin, gazeDir, positions, emptySet(), nowUptime = 15_200L)
        state.updateGazeBloom(true, eyeOrigin, gazeDir, positions, setOf("m1"), nowUptime = 20_000L)
        assertFalse(state.isExpanded("m1", highlightedMarkId = null))
    }

    @Test
    fun pinnedWindowsState_tracksMultiWindowPinAndUnpinCleanly() {
        PinnedWindowsState.resetForTest()
        assertFalse(PinnedWindowsState.isPinned("a"))
        PinnedWindowsState.markOpened("a")
        PinnedWindowsState.markOpened("b")
        assertTrue(PinnedWindowsState.isPinned("a"))
        assertTrue(PinnedWindowsState.isPinned("b"))
        assertEquals(setOf("a", "b"), PinnedWindowsState.pinnedMarkIds)
        PinnedWindowsState.markClosed("a")
        assertFalse(PinnedWindowsState.isPinned("a"))
        assertTrue(PinnedWindowsState.isPinned("b"))
        PinnedWindowsState.resetForTest()
        assertTrue(PinnedWindowsState.pinnedMarkIds.isEmpty())
    }

    @Test
    fun multiTapDetector_triggersOnFiveConsecutiveTapsWithinWindowAndResetsOnGap() {
        val detector = MultiTapDetector(targetTaps = 5, maxIntervalMillis = ABOUT_EASTER_EGG_TAP_WINDOW_MILLIS)
        assertFalse(detector.recordTap(1000L))
        assertFalse(detector.recordTap(1400L))
        assertFalse(detector.recordTap(2900L)) // Exactly at 1500ms boundary still counts.
        assertFalse(detector.recordTap(3200L))
        assertTrue(detector.recordTap(3600L))

        // Counter resets after triggering so a single follow-up tap does not immediately re-trigger.
        assertFalse(detector.recordTap(3800L))
        assertFalse(detector.recordTap(4000L))
        // Exceeding the 1500ms gap resets back to tap 1.
        assertFalse(detector.recordTap(5501L))
        assertFalse(detector.recordTap(5700L))
        assertFalse(detector.recordTap(5900L))
        assertFalse(detector.recordTap(6100L))
        assertTrue(detector.recordTap(6300L))
    }

    @Test
    fun openSourceNoticeAssets_parseCleanlyWithoutInternalReleaseReminders() {
        fun assetFile(name: String): File =
            listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name"))
                .first { it.isFile }

        val zhRaw = assetFile("open_source_notices.zh-CN.txt").readText(Charsets.UTF_8)
        val zh = parseNotices(zhRaw)
        assertTrue(!zh.intro.isNullOrBlank())
        assertFalse(zh.intro!!.contains("发布前"))
        val zhFooterLinks = parseInlineLinks(zh.intro!!).filterIsInstance<InlineTextSegment.Link>()
        assertEquals(
            listOf(
                InlineTextSegment.Link(
                    "《第三方软件声明》",
                    "https://github.com/qingning0505/Impression/blob/main/docs/THIRD_PARTY_NOTICES.zh-CN.md",
                ),
            ),
            zhFooterLinks,
        )
        assertEquals(2, zh.sections.size)
        assertEquals(3, zh.sections[0].links.size)
        assertEquals(1, zh.sections[1].links.size)

        val enRaw = assetFile("open_source_notices.txt").readText(Charsets.UTF_8)
        val en = parseNotices(enRaw)
        assertTrue(!en.intro.isNullOrBlank())
        assertFalse(en.intro!!.contains("before release", ignoreCase = true))
        val enFooterLinks = parseInlineLinks(en.intro!!).filterIsInstance<InlineTextSegment.Link>()
        assertEquals(
            listOf(
                InlineTextSegment.Link(
                    "Third-Party Notices",
                    "https://github.com/qingning0505/Impression/blob/main/docs/THIRD_PARTY_NOTICES.md",
                ),
            ),
            enFooterLinks,
        )
        assertEquals(2, en.sections.size)
        assertEquals(3, en.sections[0].links.size)
        assertEquals(1, en.sections[1].links.size)
    }

    private fun assertVector(expected: Vector3, actual: Vector3) {
        assertEquals(expected.x, actual.x, 0.0001f)
        assertEquals(expected.y, actual.y, 0.0001f)
        assertEquals(expected.z, actual.z, 0.0001f)
    }
}
