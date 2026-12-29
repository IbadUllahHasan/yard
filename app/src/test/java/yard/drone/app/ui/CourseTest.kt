package yard.drone.app.ui

import yard.drone.app.physics.ObstacleGrid
import yard.drone.app.physics.PhysicsMode
import yard.drone.app.physics.Presets
import yard.drone.app.physics.bodyRadius
import yard.drone.app.sim.Gate
import yard.drone.app.sim.GateRace
import yard.drone.app.sim.LandingRun
import yard.drone.app.sim.Spot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CourseTest {
    private val body = Presets.of(PhysicsMode.NORMAL).bodyRadius().toFloat()

    /** Room around a point, the land and the water included. */
    private class Room(map: FlightMap) {
        private val world = builtWorld(map)
        private val near = ObstacleGrid(world.obstacles)
        fun at(p: Spot): Float {
            val x = p.x.toDouble()
            val y = p.y.toDouble()
            val z = p.z.toDouble()
            val low = max(world.terrain.height(x, z), world.terrain.water ?: -999.0)
            return minOf(y - low, near.at(x, z).minOfOrNull { it.distance(x, z, y) } ?: 9.0).toFloat()
        }
    }

    private fun between(a: Spot, b: Spot): List<Spot> {
        val steps = (a.distance(b.x, b.y, b.z) / 0.2f).toInt() + 1
        return (0..steps).map { i ->
            val t = i.toFloat() / steps
            Spot(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t)
        }
    }

    @Test
    fun everyRaceCanBeFlownStraightFromGateToGate() {
        val wrong = ArrayList<String>()
        for (map in FlightMap.entries) {
            val room = Room(map)
            val gates = courseOf(map).gates
            assertTrue(gates.size >= 8)
            var from = Spot(0f, 1.2f, 0f)
            for ((i, gate) in gates.withIndex()) {
                val tight = between(from, gate.at).minBy(room::at)
                if (room.at(tight) < body + 0.4f) wrong += "$map to gate ${i + 1}: ${room.at(tight)} at $tight"
                val yaw = Math.toRadians(gate.yawDeg.toDouble())
                for (k in 0 until 24) {
                    val a = 2 * PI * k / 24
                    val level = (cos(a) * (Gate.RADIUS + 0.32)).toFloat()
                    val rim = Spot(
                        gate.at.x + (cos(yaw) * level).toFloat(),
                        gate.at.y + (sin(a) * (Gate.RADIUS + 0.32)).toFloat(),
                        gate.at.z - (sin(yaw) * level).toFloat(),
                    )
                    if (room.at(rim) < 0.05f) wrong += "$map gate ${i + 1} touches something at $rim"
                }
                from = gate.at
            }
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test
    fun aRaceCountsTheGatesInOrderAndStopsTheClock() {
        for (map in FlightMap.entries) {
            val race = GateRace(courseOf(map).gates)
            var at = Spot(0f, 1.2f, 0f)
            val stops = race.gates.map { it.at }
            // Aim a little past the last one.
            val last = stops.last()
            val yaw = Math.toRadians(race.gates.last().yawDeg.toDouble())
            val end = Spot(last.x + 2f * sin(yaw).toFloat(), last.y, last.z + 2f * cos(yaw).toFloat())
            for (to in stops + end) for (next in between(at, to)) {
                race.fly(0.05, at, next)
                at = next
            }
            assertTrue("$map stopped at ${race.next}", race.done)
            val time = race.seconds
            race.fly(0.05, at, last)
            assertEquals(time, race.seconds, 0.0)
        }
        val gate = Gate(Spot(0f, 5f, 10f), 0f)
        assertTrue(gate.isPassed(Spot(2f, 5f, 9.9f), Spot(2f, 5f, 10.3f)))
        assertTrue(gate.isPassed(Spot(2f, 5f, 10.3f), Spot(2f, 5f, 9.9f)))
        assertFalse(gate.isPassed(Spot(2.4f, 5f, 9.9f), Spot(2.4f, 5f, 10.3f)))
        assertFalse(gate.isPassed(Spot(0f, 5f, 9f), Spot(0f, 5f, 9.9f)))
    }

    @Test
    fun everyTargetIsLevelAndOpenToTheSky() {
        val wrong = ArrayList<String>()
        for (map in FlightMap.entries) {
            val world = builtWorld(map)
            val room = Room(map)
            for ((i, target) in courseOf(map).targets.withIndex()) {
                if (world.terrain.isWater(target.x.toDouble(), target.z.toDouble()) && target.y < world.terrain.water!!) {
                    wrong += "$map target ${i + 1} is under water"
                }
                for (k in 0 until 16) for (r in listOf(0.6f, 1.2f, LandingRun.RADIUS)) {
                    val x = target.x + r * cos(2 * PI * k / 16).toFloat()
                    val z = target.z + r * sin(2 * PI * k / 16).toFloat()
                    val floor = world.floorAt(x, z)
                    if (abs(floor - target.y) > 0.45f) wrong += "$map target ${i + 1} drops ${target.y - floor} at $r m"
                    for (up in listOf(0.7f, 2f, 6f, 12f)) {
                        val gap = room.at(Spot(x, target.y + up, z))
                        if (gap < body + 0.1f) wrong += "$map target ${i + 1} has $gap m of room $up m up"
                    }
                }
            }
        }
        assertTrue(wrong.distinct().joinToString("\n"), wrong.isEmpty())
    }

    @Test
    fun theMiddleOfATargetIsWorthTheMost() {
        fun points(off: Float) = LandingRun(listOf(Spot(0f, 0f, 0f))).land(Spot(off, 0f, 0f))
        assertEquals(100, points(0.1f))
        assertEquals(50, points(LandingRun.BULLSEYE + (LandingRun.RADIUS - LandingRun.BULLSEYE) / 2f))
        assertNull(points(2f))
        val run = LandingRun(listOf(Spot(0f, 0f, 0f), Spot(9f, 3f, 0f)))
        assertNull(run.land(Spot(9f, 3f, 0f)))
        assertEquals(100, run.land(Spot(0f, 0f, 0f)))
        assertNull(run.land(Spot(9f, 0f, 0f)))
        assertEquals(100, run.land(Spot(9f, 3f, 0f)))
        assertTrue(run.done)
        assertEquals(200, run.points)
    }
}
