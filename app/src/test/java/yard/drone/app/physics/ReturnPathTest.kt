package yard.drone.app.physics

import yard.drone.app.physics.ReturnPath.Move
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReturnPathTest {
    private val building = Obstacle.Block(ObstacleKind.BUILDING, Extent(-3.0, 3.0, 10.0, 14.0, 0.0, 8.0))
    private val tree = Obstacle.Ball(ObstacleKind.TREE, 0.0, 20.0, 4.0, 1.5)

    @Test
    fun aBuildingOnTheLineIsClimbedAndOneBesideItIsNot() {
        assertEquals(Move.CLIMB, next(at(0.0, 20.0, 2.0), building))
        assertEquals(Move.CLIMB, next(at(0.0, 20.0, 8.5), building))
        assertEquals(Move.GO, next(at(0.0, 20.0, 9.3), building))
        assertEquals(Move.GO, next(at(12.0, 20.0, 2.0), building))
    }

    @Test
    fun somethingBehindTheDroneOrPastThePadDoesNotMatter() {
        assertEquals(Move.GO, next(at(0.0, 7.0, 2.0), building))
        assertEquals(Move.GO, next(at(0.0, -9.0, 2.0), building))
        // Hovering against the near wall. The way home leads straight off it.
        assertEquals(Move.GO, next(at(0.0, 9.7, 2.0), building))
    }

    @Test
    fun aClimbKeepsGoingPastTheHeightThatIsJustEnough() {
        val path = ReturnPath()
        assertEquals(Move.CLIMB, next(at(0.0, 20.0, 9.0), building, path = path))
        assertEquals(Move.CLIMB, next(at(0.0, 20.0, 9.5), building, path = path))
        assertEquals(Move.GO, next(at(0.0, 20.0, 10.1), building, path = path))
        assertEquals(Move.GO, next(at(0.0, 20.0, 9.5), building, path = path))
    }

    @Test
    fun aTreeOverheadStopsTheReturnInsteadOfClimbingIntoIt() {
        val path = ReturnPath()
        val moving = at(0.0, 20.0, 1.5).also { it.vy = 3.0 }
        assertEquals(Move.BRAKE, next(moving, building, tree, path = path))
        assertNull(path.overhead)
        assertEquals(Move.BLOCKED, next(at(0.0, 20.0, 1.5), building, tree, path = path))
        assertEquals(ObstacleKind.TREE, path.overhead)
        // The widest part of the tree is above and to the side.
        assertEquals(Move.BLOCKED, next(at(1.4, 20.0, 2.5), building, tree))
        assertEquals(Move.CLIMB, next(at(2.0, 20.0, 2.5), building, tree))
    }

    @Test
    fun climbingRightBesideAWallIsAllowed() {
        val wall = Obstacle.Block(ObstacleKind.BUILDING, Extent(0.3, 6.0, 15.0, 25.0, 0.0, 9.0))
        assertEquals(Move.CLIMB, next(at(0.0, 20.0, 2.0), building, wall))
    }

    @Test
    fun attiBrakesAgainstItsOwnSpeed() {
        for (heading in listOf(0.0, 90.0, 215.0)) {
            val sim = Simulator(Presets.of(PhysicsMode.ATTI))
            sim.state.psi = Math.toRadians(heading)
            sim.state.vx = 6.0
            sim.state.vy = -5.0
            val sticks = Sticks()
            repeat(300) {
                stopSticks(sticks, sim.state, atti = true)
                sim.step(0.02, sticks)
            }
            assertTrue("$heading speed ${sim.state.speedH()}", sim.state.speedH() < 0.5)
        }
        val sticks = Sticks().also { it.pitch = 1.0 }
        stopSticks(sticks, at(0.0, 0.0, 5.0).also { it.vx = 9.0 }, atti = false)
        assertEquals(0.0, sticks.pitch, 0.0)
        assertEquals(0.0, sticks.roll, 0.0)
    }

    private fun at(east: Double, north: Double, up: Double) = DroneState().also {
        it.x = east
        it.y = north
        it.z = up
    }

    private fun next(state: DroneState, vararg obstacles: Obstacle, path: ReturnPath = ReturnPath()): Move =
        path.next(state, 0.0, 0.0, 0.166, obstacles.toList())
}
