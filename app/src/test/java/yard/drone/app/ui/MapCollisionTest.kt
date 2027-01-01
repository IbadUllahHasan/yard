package yard.drone.app.ui

import yard.drone.app.physics.Extent
import yard.drone.app.physics.HomePilot
import yard.drone.app.physics.Obstacle
import yard.drone.app.physics.ObstacleGrid
import yard.drone.app.physics.ObstacleKind
import yard.drone.app.physics.PhysicsMode
import yard.drone.app.physics.Presets
import yard.drone.app.physics.ReturnPath
import yard.drone.app.physics.Simulator
import yard.drone.app.physics.Sticks
import yard.drone.app.physics.bodyRadius
import yard.drone.app.physics.climbSticks
import yard.drone.app.physics.stopSticks
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Flights through the real maps. Positions are picture axes: x east, y up, z north. */
class MapCollisionTest {
    @Test
    fun everythingSolidThatIsDrawnCanBeHitExceptThePad() {
        for (map in FlightMap.entries) {
            val world = builtWorld(map)
            val grid = ObstacleGrid(world.obstacles)
            for (face in world.solid + world.small) {
                val x = face.pts.map { it.x }.average()
                val y = face.pts.map { it.y }.average()
                val z = face.pts.map { it.z }.average()
                // The pad, and paint on a street.
                if (y < 0.2 && (hypot(x, z) < 2.3 || y > 0.0)) continue
                val gap = grid.at(x, z).minOfOrNull { it.distance(x, z, y) } ?: 9.0
                assertTrue("$map face at $x, $y, $z is $gap from anything solid", gap < 0.09)
            }
        }
        // The water and the land are not in the lists. The simulator knows them from the terrain, and buses only drive.
        assertEquals(
            ObstacleKind.entries.toSet() - ObstacleKind.WATER - ObstacleKind.GROUND - ObstacleKind.BUS,
            FlightMap.entries.flatMap(::kinds).toSet(),
        )
    }

    @Test
    fun aboveThePadAndLandingOnItAreClear() {
        for (map in FlightMap.entries) {
            val sim = on(map)
            assertNull("$map hover", hover(sim))
            sim.state.z = 0.3
            val down = Sticks().also { it.throttle = -1.0 }
            repeat(100) { sim.step(0.02, down) }
            assertNull("$map pad", sim.crash)
            assertEquals(0.0, sim.state.z, 0.01)
        }
    }

    @Test
    fun neighbourhoodHitsAndNearMisses() {
        val map = FlightMap.NEIGHBOURHOOD
        // North from the green, across the street: under the cables, into them, and over them.
        assertNull(fly(map, 8f, 5f, 44f, 0f, meters = 14.5))
        assertEquals(ObstacleKind.POWER_LINE, fly(map, 15f, 7.83f, 44f, 0f, meters = 14.5))
        assertNull(fly(map, 15f, 9.6f, 44f, 0f, meters = 14.5))
        assertEquals(ObstacleKind.POLE, fly(map, 0f, 5f, 40f, 0f))
        assertEquals(ObstacleKind.PLAYGROUND, fly(map, 4f, 1f, 5f, 90f))
        assertEquals(ObstacleKind.FENCE, fly(map, 0f, 1f, -3f, 90f))
        assertEquals(ObstacleKind.TREE, fly(map, -16f, 3.5f, 0f, 0f))
        assertEquals(ObstacleKind.BENCH, fly(map, 2.6f, 0.7f, 8f, 0f))
        assertEquals(ObstacleKind.HOUSE, fly(map, 30f, 1.5f, 48f, 180f))
        // Down the middle of the street at the height of a car's roof, between the parked cars.
        assertNull(fly(map, -20f, 1.2f, 50f, 90f, meters = 40.0))
    }

    @Test
    fun roofsAndFirsAreHitWhereTheyAreDrawn() {
        val alongEast = Obstacle.Gable(ObstacleKind.HOUSE, Extent(0.0, 10.0, 0.0, 6.0, 3.0, 6.0))
        val alongNorth = Obstacle.Gable(ObstacleKind.HOUSE, Extent(0.0, 6.0, 0.0, 10.0, 3.0, 6.0), ridgeNorth = true)
        for ((a, c, up) in listOf(Triple(5.0, 3.0, 7.0), Triple(5.0, 1.0, 6.0), Triple(5.0, 1.0, 3.5), Triple(12.0, 3.0, 4.0))) {
            assertEquals(alongEast.distance(a, c, up), alongNorth.distance(c, a, up), 1e-9)
        }
        assertEquals(1.0, alongNorth.distance(3.0, 5.0, 7.0), 1e-9)
        assertEquals(0.0, alongNorth.distance(1.0, 5.0, 3.5), 1e-9)
        val fir = Obstacle.Cone(ObstacleKind.TREE, 0.0, 0.0, base = 1.0, top = 5.0, radius = 2.0)
        assertEquals(0.0, fir.distance(0.9, 0.0, 3.0), 1e-9)
        assertEquals(2.0 / hypot(2.0, 4.0) * 2.0, fir.distance(0.0, 2.0, 3.0), 1e-9)
        assertEquals(1.0, fir.distance(1.0, 1.0, 0.0), 1e-9)
    }

    @Test
    fun theGridMissesNothingThatIsInReach() {
        val random = Random(3)
        for (map in FlightMap.entries) {
            val all = builtWorld(map).obstacles
            val grid = ObstacleGrid(all)
            repeat(400) {
                val east = random.nextDouble(-170.0, 170.0)
                val north = random.nextDouble(-170.0, 170.0)
                val up = random.nextDouble(0.0, 12.0)
                val near = all.filter { it.distance(east, north, up) < ObstacleGrid.REACH }
                assertEquals(near, grid.at(east, north).filter { it.distance(east, north, up) < ObstacleGrid.REACH })
            }
        }
        assertTrue(ObstacleGrid.REACH > Presets.of(PhysicsMode.NORMAL).bodyRadius())
    }

    @Test
    fun lakesideHitsAndNearMisses() {
        val map = FlightMap.LAKESIDE
        // Along the creek: under the bridge, into the side of it, and over it.
        assertNull(fly(map, 150f, 1f, 10f, 0f, meters = 50.0))
        assertEquals(ObstacleKind.BRIDGE, fly(map, 150f, 5f, 10f, 0f))
        assertNull(fly(map, 150f, 8f, 10f, 0f, meters = 50.0))
        assertEquals(ObstacleKind.GROUND, fly(map, 20f, 2f, 130f, 0f, meters = 120.0))
        assertEquals(ObstacleKind.WATER, sink(map, 60f, 100f))
    }

    @Test
    fun cityHitsAndNearMisses() {
        val map = FlightMap.CITY
        assertNull(fly(map, 40f, 3f, -190f, 0f, meters = 380.0))
        assertEquals(ObstacleKind.BUILDING, fly(map, 15f, 10f, 35f, 0f))
        assertEquals(ObstacleKind.CRANE, fly(map, 80f, 52.05f, 60f, 0f, meters = 60.0))
    }

    @Test
    fun coastHitsAndNearMisses() {
        val map = FlightMap.COAST
        // Through the first arch, into its side, and over it.
        assertNull(fly(map, -22f, -8f, 100f, 0f, meters = 55.0))
        assertEquals(ObstacleKind.ROCK, fly(map, -35f, -14f, 100f, 0f, meters = 55.0))
        assertNull(fly(map, -22f, 8f, 100f, 0f, meters = 55.0))
        assertEquals(ObstacleKind.LIGHTHOUSE, fly(map, 105f, 8f, 40f, 0f))
        // From the sea into the cliff, and down into the sea.
        assertEquals(ObstacleKind.GROUND, fly(map, 30f, -9f, 90f, 180f))
        assertEquals(ObstacleKind.WATER, sink(map, 0f, 200f))
    }

    @Test
    fun theDroneLandsOnRoofsHillsAndTheJettyAndTakesOffAgain() {
        val spots = listOf(
            Triple(FlightMap.CITY, -60f, 65f),
            Triple(FlightMap.LAKESIDE, 18f, 60f),
            Triple(FlightMap.LAKESIDE, 150f, 35f),
            Triple(FlightMap.COAST, 20f, -120f),
        )
        for ((map, x, z) in spots) {
            val sim = on(map)
            val top = sim.obstacles.filter { it is Obstacle.Block && it.isUnder(x.toDouble(), z.toDouble()) }
                .maxOfOrNull { it.extent.maxUp } ?: sim.ground.height(x.toDouble(), z.toDouble())
            assertTrue("$map $top", abs(top) > 0.3)
            sim.adoptCamera(x, top.toFloat() + 4f, z, 0f)
            val sticks = Sticks().also { it.throttle = -1.0 }
            repeat(500) { sim.step(0.02, sticks) }
            assertNull("$map $x $z ${sim.state.z} $top", sim.crash)
            assertTrue("$map $x $z ${sim.state.z} $top", sim.onGround)
            assertEquals("$map", top, sim.state.z, 0.15)
            sticks.throttle = 1.0
            repeat(100) { sim.step(0.02, sticks) }
            assertTrue("$map $x $z ${sim.crash} ${sim.state.z} $top", sim.state.clearance > 2.0)
        }
        val steep = on(FlightMap.COAST)
        steep.adoptCamera(30f, 12f, 62f, 0f)
        repeat(1500) { steep.step(0.02, Sticks().also { it.throttle = -1.0 }) }
        assertEquals(ObstacleKind.GROUND, steep.crash)
    }

    @Test
    fun returnHomeLandsOnThePadFromBehindEverythingWithoutAHit() {
        val random = Random(7)
        for (map in FlightMap.entries) {
            for (mode in PhysicsMode.entries) {
                var home = 0
                repeat(TRIALS) { trial ->
                    val sim = on(map, mode, seed = trial + 1L)
                    val body = sim.params.bodyRadius()
                    do {
                        val east = random.nextDouble(-25.0, 25.0)
                        val north = random.nextDouble(-20.0, 35.0)
                        val up = sim.ground.height(east, north) + random.nextDouble(0.5, 14.0)
                        sim.adoptCamera(east.toFloat(), up.toFloat(), north.toFloat(), random.nextDouble(-180.0, 180.0).toFloat())
                    } while (sim.obstacles.any { it.distance(sim.state.x, sim.state.y, sim.state.z) < body + 0.4 })
                    val from = "$map $mode ${sim.state.x}, ${sim.state.z}, ${sim.state.y}"
                    val end = returnHome(sim)
                    assertNull("$from hit something", sim.crash)
                    if (end == ReturnPath.Move.GO) home++
                }
                // The rest start under a tree, where it stops and says so.
                assertTrue("$map $mode landed $home times", home >= TRIALS * 0.85)
            }
        }
    }

    @Test
    fun returnHomeWorksFromAllOverEveryMap() {
        val random = Random(11)
        for (map in FlightMap.entries) {
            var home = 0
            repeat(TRIALS) { trial ->
                val sim = on(map, seed = trial + 1L)
                val body = sim.params.bodyRadius()
                do {
                    val east = random.nextDouble(-160.0, 160.0)
                    val north = random.nextDouble(-140.0, 140.0)
                    val low = maxOf(sim.ground.height(east, north), sim.ground.water ?: -99.0)
                    val up = low + random.nextDouble(0.5, 16.0)
                    sim.adoptCamera(east.toFloat(), up.toFloat(), north.toFloat(), random.nextDouble(-180.0, 180.0).toFloat())
                } while (sim.obstacles.any { it.distance(sim.state.x, sim.state.y, sim.state.z) < body + 0.4 })
                val from = "$map ${sim.state.x}, ${sim.state.z}, ${sim.state.y}"
                val end = returnHome(sim)
                assertNull("$from hit something", sim.crash)
                if (end == ReturnPath.Move.GO) home++
            }
            assertTrue("$map landed $home times", home >= TRIALS * 0.8)
        }
    }

    @Test
    fun aHitSaysWhatWasHitAndABlockedReturnSaysWhy() {
        assertEquals("You hit a house", crashMessage(ObstacleKind.HOUSE))
        assertEquals("You hit a pole", crashMessage(ObstacleKind.POLE))
        assertEquals(
            "Return home stopped because a tree is overhead. Fly clear of it, then try again.",
            returnBlockedMessage(ObstacleKind.TREE),
        )
    }

    private fun kinds(map: FlightMap) = builtWorld(map).obstacles.map { it.kind }.toSet()

    private fun on(map: FlightMap, mode: PhysicsMode = PhysicsMode.NORMAL, seed: Long = 1L) =
        Simulator(Presets.of(mode), seed).also {
            it.obstacles = builtWorld(map).obstacles
            it.ground = builtWorld(map).terrain
        }

    private fun hover(sim: Simulator): ObstacleKind? {
        val idle = Sticks()
        repeat(500) { sim.step(0.02, idle) }
        return sim.crash
    }

    /** Full forward along [yaw] until something is hit or [meters] have gone by. */
    private fun fly(map: FlightMap, x: Float, y: Float, z: Float, yaw: Float, meters: Double = 40.0): ObstacleKind? {
        val sim = on(map)
        sim.adoptCamera(x, y, z, yaw)
        val sticks = Sticks().also { it.pitch = 1.0 }
        var steps = 0
        while (sim.crash == null && hypot(sim.state.x - x, sim.state.y - z) < meters) {
            sim.step(0.02, sticks)
            check(++steps < 5000) { "never covered $meters m" }
        }
        return sim.crash
    }

    private fun sink(map: FlightMap, x: Float, z: Float): ObstacleKind? {
        val sim = on(map)
        sim.adoptCamera(x, 5f, z, 0f)
        val sticks = Sticks().also { it.throttle = -1.0 }
        repeat(1500) { sim.step(0.02, sticks) }
        return sim.crash
    }

    /** Runs [ReturnPath] and [HomePilot], as the app does, until the drone has landed, is blocked, or stopped by a hit. */
    private fun returnHome(sim: Simulator): ReturnPath.Move? {
        val path = ReturnPath()
        val sticks = Sticks()
        val atti = sim.params.mode == PhysicsMode.ATTI
        repeat(15000) {
            val move = path.next(sim.state, 0.0, 0.0, sim.params.bodyRadius(), sim.obstacles, sim.ground)
            when (move) {
                ReturnPath.Move.BLOCKED -> return move
                ReturnPath.Move.CLIMB -> climbSticks(sticks, sim.state, atti, sim.obstacles)
                ReturnPath.Move.BRAKE -> stopSticks(sticks, sim.state, atti)
                ReturnPath.Move.GO -> {
                    if (sim.onGround && hypot(sim.state.x, sim.state.y) < 0.8) return move
                    HomePilot.steer(sim.state, sim.params, 0.0, 0.0, sticks)
                }
            }
            sim.step(0.02, sticks)
            if (sim.crash != null) return null
        }
        return null
    }

    private companion object {
        const val TRIALS = 40
    }
}
