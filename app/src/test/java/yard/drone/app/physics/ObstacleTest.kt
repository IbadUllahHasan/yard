package yard.drone.app.physics

import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObstacleTest {
    private val pole = Obstacle.Block(ObstacleKind.POLE, Extent(-0.07, 0.07, 9.93, 10.07, 0.0, 3.0))
    private val roof = Obstacle.Gable(ObstacleKind.HOUSE, Extent(0.0, 10.0, -2.0, 2.0, 3.0, 5.0))

    @Test
    fun aBlockMeasuresToItsNearestFaceEdgeOrCorner() {
        val block = Obstacle.Block(ObstacleKind.BUILDING, Extent(0.0, 4.0, 0.0, 6.0, 0.0, 8.0))
        assertEquals(0.0, block.distance(1.0, 1.0, 1.0), 1e-9)
        assertEquals(2.0, block.distance(-2.0, 3.0, 4.0), 1e-9)
        assertEquals(5.0, block.distance(7.0, 10.0, 4.0), 1e-9)
        assertEquals(3.0, block.distance(2.0, 3.0, 11.0), 1e-9)
    }

    @Test
    fun aBallMeasuresFromItsSurface() {
        val ball = Obstacle.Ball(ObstacleKind.TREE, 1.0, 2.0, 3.0, 1.5)
        assertEquals(0.0, ball.distance(1.0, 2.0, 4.0), 1e-9)
        assertEquals(0.5, ball.distance(3.0, 2.0, 3.0), 1e-9)
        assertEquals(1.5, ball.distance(1.0, 2.0, 6.0), 1e-9)
    }

    @Test
    fun aRoofFollowsItsSlopesOnBothSides() {
        assertEquals(0.0, roof.distance(5.0, 0.0, 4.9), 1e-9)
        assertEquals(1.0, roof.distance(5.0, 0.0, 6.0), 1e-9)
        assertEquals(1.0, roof.distance(5.0, 1.0, 2.0), 1e-9)
        assertEquals(3.0, roof.distance(13.0, 0.0, 4.0), 1e-9)
        for (side in listOf(-1.0, 1.0)) {
            // Beside the ridge but above the slope: a box would call this a hit.
            assertEquals(sqrt(0.5), roof.distance(5.0, side * 1.5, 4.5), 1e-9)
            assertEquals(1.0, roof.distance(5.0, side * 3.0, 3.0), 1e-9)
        }
    }

    @Test
    fun flyingIntoAPoleStopsTheDroneAtItAndKeepsItThere() {
        for (mode in PhysicsMode.entries) {
            val sim = flyNorth(mode, east = 0.0)
            assertEquals("$mode", ObstacleKind.POLE, sim.crash)
            val gap = pole.distance(sim.state.x, sim.state.y, sim.state.z)
            assertTrue("$mode gap $gap", gap in sim.params.bodyRadius()..sim.params.bodyRadius() + 0.07)
            assertEquals(0.0, sim.state.speedH(), 0.0)
            assertEquals(0.0, sim.state.vz, 0.0)

            val north = sim.state.y
            val up = sim.state.z
            val away = Sticks().also { it.pitch = -1.0; it.throttle = 1.0 }
            repeat(100) { sim.step(0.02, away) }
            assertEquals(north, sim.state.y, 0.0)
            assertEquals(up, sim.state.z, 0.0)
        }
    }

    @Test
    fun aPropTipHitsWhereTheMiddleOfTheDroneWouldMiss() {
        val body = Presets.of(PhysicsMode.SPORT).bodyRadius()
        assertEquals(0.166, body, 0.001)
        assertEquals(ObstacleKind.POLE, flyNorth(PhysicsMode.SPORT, east = 0.07 + body - 0.02).crash)
        val missed = flyNorth(PhysicsMode.SPORT, east = 0.07 + body + 0.02)
        assertNull(missed.crash)
        assertTrue("north ${missed.state.y}", missed.state.y > 12.0)
    }

    @Test
    fun theFastestDroneCannotSkipPastAThinPole() {
        val params = Presets.of(PhysicsMode.SPORT)
        params.set(ParamId.VMAX, 30.0)
        params.set(ParamId.KD, 0.0)
        params.set(ParamId.DIAGONAL_MM, 50.0)
        params.set(ParamId.PROP_DIAM_MM, 20.0)
        for (offset in 0 until 10) {
            val sim = Simulator(params)
            sim.obstacles = listOf(pole)
            sim.state.y = offset * 0.006
            sim.state.vy = 30.0
            val sticks = Sticks().also { it.pitch = 1.0 }
            repeat(40) { sim.step(0.02, sticks) }
            assertEquals("offset $offset", ObstacleKind.POLE, sim.crash)
        }
    }

    @Test
    fun landingOnARoofIsAHitAndHoveringAboveItIsNot() {
        val down = Simulator(Presets.of(PhysicsMode.NORMAL))
        down.obstacles = listOf(roof)
        down.adoptCamera(5f, 7f, 0f, 0f)
        val sticks = Sticks()
        repeat(250) { down.step(0.02, sticks) }
        assertNull(down.crash)
        sticks.throttle = -1.0
        repeat(250) { down.step(0.02, sticks) }
        assertEquals(ObstacleKind.HOUSE, down.crash)
        assertTrue("up ${down.state.z}", down.state.z > 5.0)
    }

    @Test
    fun resetAndANewStartingPointBothClearAHit() {
        val sticks = Sticks().also { it.throttle = 1.0 }
        val again = flyNorth(PhysicsMode.NORMAL, east = 0.0)
        again.reset()
        assertNull(again.crash)
        again.startMotors()
        repeat(100) { again.step(0.02, sticks) }
        assertTrue("up ${again.state.z}", again.state.z > 1.6)

        val moved = flyNorth(PhysicsMode.NORMAL, east = 0.0)
        moved.adoptCamera(3f, 4f, -12f, 0f)
        assertNull(moved.crash)
        repeat(50) { moved.step(0.02, sticks) }
        assertTrue("up ${moved.state.z}", moved.state.z > 4.1)
    }

    private fun flyNorth(mode: PhysicsMode, east: Double): Simulator {
        val sim = Simulator(Presets.of(mode))
        sim.obstacles = listOf(pole)
        sim.state.x = east
        val sticks = Sticks().also { it.pitch = 1.0 }
        repeat(250) { sim.step(0.02, sticks) }
        return sim
    }
}
