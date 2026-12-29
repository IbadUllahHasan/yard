package yard.drone.app.sim

import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashAndChaseTest {
    @Test
    fun aHitDroneDropsAndComesToLieOnItsSide() {
        val fall = CrashFall()
        fall.start(up = 10.0, low = 2.0)
        assertEquals(1f, fall.flash, 0f)
        var last = 10.0
        var seconds = 0.0
        while (!fall.settled) {
            fall.step(0.02)
            seconds += 0.02
            assertTrue(fall.up in 2.0..10.0)
            if (seconds < 1.0) assertTrue(fall.up < last)
            last = fall.up
            check(seconds < 10.0)
        }
        assertTrue("$seconds", seconds in 1.5..4.0)
        assertEquals(2.0, fall.up, 0.02)
        assertTrue(fall.rollDeg > 60.0)
        assertTrue(fall.flash < 0.01f)
        fall.start(up = 0.0, low = 0.0)
        repeat(100) { fall.step(0.02) }
        assertTrue(fall.settled)
    }

    @Test
    fun theViewFromBehindKeepsTheDroneInFrontOfIt() {
        val chase = ChaseCamera()
        val craft = AircraftState.start().copy(x = 5f, y = 9f, z = -3f, yawDeg = 90f)
        chase.reset(90f)
        val eye = chase.follow(0.02, craft) { _, _, _ -> true }
        assertTrue(eye.x < 3.5f)
        assertEquals(-3f, eye.z, 0.01f)
        assertTrue(eye.y in 9.4f..10.4f)
        assertTrue(eye.gimbalDeg in -20f..-5f)
        // Straight down looks from right above.
        var above = eye
        repeat(50) { above = chase.follow(0.02, craft.copy(gimbalDeg = -90f)) { _, _, _ -> true } }
        assertTrue(hypot(above.x - 5f, above.z + 3f) < 0.4f)
        assertTrue(above.y > 10.7f)
    }

    @Test
    fun theViewFromBehindSwingsAroundLateAndStaysOutOfWalls() {
        val chase = ChaseCamera()
        val craft = AircraftState.start().copy(y = 5f)
        chase.reset(0f)
        chase.follow(0.02, craft) { _, _, _ -> true }
        // Turning from 170 to -170 degrees goes the short way.
        chase.reset(170f)
        val turning = chase.follow(0.1, craft.copy(yawDeg = -170f)) { _, _, _ -> true }
        assertTrue("${turning.yawDeg}", turning.yawDeg in 171f..185f)
        chase.reset(0f)
        val wall = chase.follow(0.02, craft) { _, _, z -> z > -1.0 }
        assertTrue("${wall.z}", wall.z > -1.0f)
        val open = chase.follow(0.02, craft) { _, _, _ -> true }
        assertTrue(abs(open.z - wall.z) < 0.2f)
        assertFalse(open.z < -1.3f)
    }
}
