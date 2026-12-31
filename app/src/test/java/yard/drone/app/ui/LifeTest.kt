package yard.drone.app.ui

import yard.drone.app.physics.Obstacle
import yard.drone.app.physics.ObstacleGrid
import yard.drone.app.physics.ObstacleKind
import yard.drone.app.sim.Activity
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.Route
import yard.drone.app.sim.Spot
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What moves on the maps by itself. */
class LifeTest {
    private fun solid(mover: Mover, time: Float): Obstacle.Turned {
        val at = mover.at(time)
        val floor = mover.floor(at.x, at.z).toDouble()
        return Obstacle.Turned(
            mover.being.hit ?: ObstacleKind.CAR, at.x.toDouble(), at.z.toDouble(), at.yawDeg.toDouble(),
            maxOf(mover.being.halfLength, 0.25f).toDouble(), maxOf(mover.being.halfWidth, 0.3f).toDouble(),
            floor + 0.35, floor + maxOf(mover.being.height, 1.75f),
        )
    }

    /** Spots along the outline, close enough together that nothing on the maps fits between them. */
    private fun outline(box: Obstacle.Turned): List<Pair<Double, Double>> {
        val s = kotlin.math.sin(Math.toRadians(box.headingDeg))
        val c = kotlin.math.cos(Math.toRadians(box.headingDeg))
        val parts = 12
        return (0..parts).flatMap { i ->
            val along = box.halfLength * (2.0 * i / parts - 1.0)
            listOf(-1.0, 1.0).map { side ->
                val across = side * box.halfWidth
                (box.east + along * s + across * c) to (box.north + along * c - across * s)
            }
        }
    }

    @Test
    fun nothingThatMovesRunsIntoTheMap() {
        for (map in FlightMap.entries) {
            val world = builtWorld(map)
            val grid = ObstacleGrid(world.obstacles)
            for (mover in Life.of(map, Activity.FREE).movers.distinctBy { it.route to it.being }) {
                if (mover.being == Being.BIRD) continue
                var time = 0f
                while (time < mover.route.seconds) {
                    val box = solid(mover, time)
                    for ((x, z) in outline(box)) for (up in listOf(box.base, (box.base + box.top) / 2, box.top)) {
                        val hit = grid.at(x, z).firstOrNull { it.distance(x, z, up) <= 0.0 }
                        assertTrue("$map ${mover.being} at ${box.east}, ${box.north} is in $hit", hit == null)
                        if (mover.being.hit == ObstacleKind.BOAT) {
                            assertTrue("$map ${mover.being} at $x, $z has run aground", world.terrain.height(x, z) < world.waterLevel - 0.3)
                        } else {
                            assertTrue("$map ${mover.being} at $x, $z is in the water", !world.terrain.isWater(x, z) || grid.at(x, z).any { it.kind == ObstacleKind.BRIDGE })
                        }
                    }
                    time += if (mover.being == Being.WALKER) 0.5f else 0.2f
                }
            }
        }
    }

    @Test
    fun nothingThatDrivesOrSailsMeetsAnother() {
        for (map in FlightMap.entries) {
            val movers = Life.of(map, Activity.FREE).movers.filter { it.being.hit != null }
            for (step in 0 until 400) {
                val boxes = movers.map { solid(it, step * 1.37f) }.sortedBy { it.east }
                for (i in boxes.indices) for (j in i + 1 until boxes.size) {
                    val a = boxes[i]
                    val b = boxes[j]
                    if (b.east - a.east > 19.0) break
                    // A boat goes under the cars on a bridge.
                    if (a.top < b.base || b.top < a.base) continue
                    if (hypot(b.east - a.east, b.north - a.north) > a.halfLength + b.halfLength + 3) continue
                    for ((x, z) in outline(a)) assertTrue("$map $a meets $b", b.distance(x, z, b.base + 0.1) > 0.0)
                    for ((x, z) in outline(b)) assertTrue("$map $b meets $a", a.distance(x, z, a.base + 0.1) > 0.0)
                }
            }
        }
    }

    @Test
    fun aRouteIsSmoothAndComesBackToItsStart() {
        val route = Route.loop(Route.around(0f, 0f, 160f, 80f), 7f, 10f, 4f)
        var last = route.at(0f)
        var fastest = 0f
        var time = 0f
        while (time < route.seconds * 1.2f) {
            time += 0.05f
            val now = route.at(time)
            val speed = hypot(now.x - last.x, now.z - last.z) / 0.05f
            fastest = maxOf(fastest, speed)
            assertTrue("$speed m/s at $time s", speed in 3.4f..10.6f)
            assertTrue("turned at $time s", abs((now.yawDeg - last.yawDeg + 540f).mod(360f) - 180f) < 4f)
            last = now
        }
        assertEquals(10f, fastest, 0.6f)
        val start = route.at(0f)
        val end = route.at(route.seconds)
        assertEquals(start.x, end.x, 0.05f)
        assertEquals(start.z, end.z, 0.05f)
        // North along the west side: the driver has the blocks to the right.
        val west = generateSequence(0f) { it + 0.1f }.map(route::at).first { it.x < 0.01f && it.z in 30f..50f }
        assertEquals(0f, (west.yawDeg + 180f).mod(360f) - 180f, 0.5f)
    }

    @Test
    fun nobodyDrivesOverALandingTarget() {
        for (map in FlightMap.entries) {
            val targets = courseOf(map).targets.filter { it.y < 3f }
            val movers = Life.of(map, Activity.LANDING).movers.filter { it.being.hit != null }
            for (mover in movers) for (target in targets) assertTrue("$map", !mover.route.passes(target.x, target.z, 4f))
        }
        assertTrue(Life.of(FlightMap.NEIGHBOURHOOD, Activity.FREE).movers.size > Life.of(FlightMap.NEIGHBOURHOOD, Activity.LANDING).movers.size)
    }

    @Test
    fun aPoseIsPlacedLikeTheDrone() {
        val craft = AircraftState.start().copy(x = 3f, y = 4f, z = 5f, yawDeg = 37f, pitchDeg = 12f, rollDeg = -21f)
        val pose = Pose(0).apply { x = 3f; y = 4f; z = 5f; yawDeg = 37f; pitchDeg = 12f; rollDeg = -21f }
        val out = FloatArray(16)
        placePose(pose, out)
        val expected = placeOnCraft(craft)
        for (i in 0..15) assertEquals("number $i", expected[i], out[i], 1e-5f)
    }

    @Test
    fun onlyWhatIsNearIsDrawnAndBirdsKeepClearOfTheDrone() {
        val life = Life.of(FlightMap.CITY, Activity.FREE)
        assertTrue("${life.movers.size}", life.movers.size > 300)
        for (step in 0 until 60) {
            val here = Spot(-440f + step * 15f, 20f, -300f + step * 9f)
            val poses = life.poses(step * 3f, here, here)
            assertTrue("${poses.size} at once", poses.size < 450)
        }
        val bird = life.movers.first { it.being == Being.BIRD }
        val body = LifeModels.of(Being.BIRD, 0)
        for (step in 0 until 200) {
            val at = bird.route.at(step * 0.5f + bird.start)
            val drone = Spot(at.x, bird.floor(at.x, at.z), at.z)
            val near = life.poses(step * 0.5f, drone, drone).filter { it.model == body }.minOf { drone.distance(it.x, it.y, it.z) }
            assertTrue("a bird $near m away", near > 3f)
        }
    }
}
