package ru.tamada.app.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceSearchTest {
    @Test
    fun headIsSoughtAtTheTopOfAPersonAndInsideTheFrame() {
        assertEquals(PixelBox(95, 92, 110, 110), FaceSearch.headArea(PixelBox(100, 100, 100, 300), 512, 384))
        val atEdge = FaceSearch.headArea(PixelBox(440, 0, 72, 380), 512, 384)!!
        assertTrue(atEdge.left + atEdge.width <= 512 && atEdge.top >= 0)
        assertNull(FaceSearch.headArea(PixelBox(10, 10, 12, 30), 512, 384))
    }

    @Test
    fun oneFaceInTwoOverlappingBoxesCountsOnce() {
        val faces = listOf(PixelBox(100, 50, 40, 40), PixelBox(106, 48, 42, 42), PixelBox(200, 50, 40, 40))
        assertEquals(2, FaceSearch.countDistinct(faces))
    }

    @Test
    fun raisedHandIsJudgedByThePersonNotTheFrame() {
        // Far from the camera: nose to shoulder is 3% of the frame. A glass at the chest is not a raised one.
        assertFalse(FaceSearch.isHandRaised(noseY = 0.40f, shoulderY = 0.43f, wristY = 0.47f))
        assertTrue(FaceSearch.isHandRaised(noseY = 0.40f, shoulderY = 0.43f, wristY = 0.41f))
        // Close up the same pose takes a third of the frame.
        assertTrue(FaceSearch.isHandRaised(noseY = 0.30f, shoulderY = 0.60f, wristY = 0.45f))
    }
}
