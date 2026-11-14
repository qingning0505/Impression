package com.qingning.impression

import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.qingning.impression.stage.facingQuat
import com.qingning.impression.stage.shouldStartRoomPress
import com.qingning.impression.stage.surfaceUpHint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialInteractionTest {

    @Test
    fun horizontalOrientation_facesCreatorAndCeilingIsOpposite() {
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
        assertVector(-floor.rotateVector(Vector3.UP), ceiling.rotateVector(Vector3.UP))
        assertVector(Vector3.UP, floor.rotateVector(Vector3.FORWARD))
        assertVector(Vector3.DOWN, ceiling.rotateVector(Vector3.FORWARD))
    }

    @Test
    fun wallOffset_usesLargeNegativePanelLocalZ() {
        val surfacePoint = Vector3(1f, 1f, -2f)
        for (normal in listOf(Vector3.BACK, Vector3.FORWARD)) {
            val rotation = facingQuat(normal, Vector3.UP)
            val markPosition = surfacePoint + rotation.rotateVector(Vector3(0f, 0f, -0.08f))
            assertEquals(-0.08f, Vector3.dot(markPosition - surfacePoint, normal), 0.0001f)
            assertVector(normal, rotation.rotateVector(Vector3.FORWARD))
        }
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

    private fun assertVector(expected: Vector3, actual: Vector3) {
        assertEquals(expected.x, actual.x, 0.0001f)
        assertEquals(expected.y, actual.y, 0.0001f)
        assertEquals(expected.z, actual.z, 0.0001f)
    }
}
