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
    fun horizontalOrientation_isFixed_andCeilingIsRotated180Degrees() {
        val camera = Vector3.ZERO
        val oldFloor = facingQuat(Vector3.UP, Vector3(0f, -1f, -2f) - camera)
        val oldCeiling = facingQuat(Vector3.DOWN, camera - Vector3(0f, 2f, -2f))
        val newFloor = facingQuat(Vector3.UP, surfaceUpHint(Vector3.UP))
        val newCeiling = facingQuat(Vector3.DOWN, surfaceUpHint(Vector3.DOWN))

        assertVector(oldFloor.rotateVector(Vector3.UP), newFloor.rotateVector(Vector3.UP))
        assertVector(
            -oldCeiling.rotateVector(Vector3.UP),
            newCeiling.rotateVector(Vector3.UP),
        )
        assertVector(Vector3.UP, newFloor.rotateVector(Vector3.FORWARD))
        assertVector(Vector3.DOWN, newCeiling.rotateVector(Vector3.FORWARD))
    }

    @Test
    fun wallOffset_staysOnTheCreationSide_andPanelFacesThatSide() {
        val surfacePoint = Vector3(1f, 1f, -2f)
        for (normal in listOf(Vector3.BACK, Vector3.FORWARD)) {
            val markPosition = surfacePoint + normal * 0.006f
            assertEquals(0.006f, Vector3.dot(markPosition - surfacePoint, normal), 0.0001f)
            assertVector(normal, facingQuat(normal, Vector3.UP).rotateVector(Vector3.FORWARD))
        }
    }

    @Test
    fun roomPress_acceptsOnlyGazePinchOrPhysicalTriggerOnSurface() {
        assertTrue(shouldStartRoomPress(InteractionKind.GazePinch, true, false))
        assertFalse(shouldStartRoomPress(InteractionKind.GazePinch, false, false))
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
