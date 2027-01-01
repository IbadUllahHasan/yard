package yard.drone.app.ui

import yard.drone.app.physics.ObstacleGrid
import yard.drone.app.physics.Wind
import yard.drone.app.physics.bodyRadius
import yard.drone.app.physics.PhysicsMode
import yard.drone.app.physics.Presets
import yard.drone.app.sim.Gate
import yard.drone.app.sim.Spot
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * One flight a day: a race through gates that end near the pad, and then a landing on it.
 * Everything follows from the date, so it is the same for everyone without any server.
 */
internal class Daily private constructor(val day: LocalDate) {
    private val random = Random(day.toEpochDay() * 7919L)

    /** A different map every day. */
    val map: FlightMap = FlightMap.entries[Math.floorMod(day.toEpochDay(), FlightMap.entries.size.toLong()).toInt()]
    val light: Daylight = listOf(Daylight.DAY, Daylight.DAY, Daylight.SUNSET, Daylight.SUNSET, Daylight.NIGHT).random(random)
    val weather: Weather = listOf(Weather.CLEAR, Weather.CLEAR, Weather.CLEAR, Weather.RAIN, Weather.FOG).random(random)
    val wind: Wind = Wind.entries.random(random)
    private val seed = random.nextLong()

    val course: Course by lazy {
        val world = builtWorld(map)
        val gates = Gate.through(dailySpots(map, Random(seed)) ?: courseOf(map).gates.map { it.at })
        Course(gates, listOf(Spot(0f, world.floorAt(0f, 0f), 0f)))
    }

    /** A quick pilot's time through the gates, in seconds. */
    val par: Float by lazy {
        val stops = listOf(Spot(0f, 1.2f, 0f)) + course.gates.map { it.at }
        stops.zipWithNext { a, b -> a.distance(b.x, b.y, b.z) }.sum() / PAR_SPEED + PAR_TURN_S * course.gates.size
    }

    /** 900 for the par time, and more for less. The landing adds up to 100. */
    fun score(seconds: Float, landing: Int): Int = (GATE_POINTS * par / seconds.coerceAtLeast(1f)).roundToInt() + landing

    /** Such as "Coast at sunset, in fog, with a breeze". */
    val about: String
        get() = map.label + when (light) {
            Daylight.DAY -> " by day"
            Daylight.SUNSET -> " at sunset"
            Daylight.NIGHT -> " at night"
        } + when (weather) {
            Weather.CLEAR -> ""
            Weather.RAIN -> ", in rain"
            Weather.FOG -> ", in fog"
        } + when (wind) {
            Wind.CALM -> ", no wind"
            Wind.BREEZE -> ", with a breeze"
            Wind.GUSTY -> ", with gusty wind"
        }

    val title: String get() = day.format(DATE)

    companion object {
        const val GATES = 8
        const val GATE_POINTS = 900f
        private const val PAR_SPEED = 8.5f
        private const val PAR_TURN_S = 1.2f
        private val DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)

        private var last: Daily? = null

        @Synchronized
        fun of(day: LocalDate): Daily = last?.takeIf { it.day == day } ?: Daily(day).also { last = it }
    }
}

/** How a finished daily challenge went. [best] is today's best, and [streak] counts days in a row. */
internal data class DailyResult(val day: Daily, val score: Int, val seconds: Float, val landing: Int, val best: Int, val isBest: Boolean, val streak: Int)

/** How much room there is around a spot, up to [FAR] meters. The land and the water count too. */
internal class Clearance(private val world: BuiltWorld) {
    private val near = ObstacleGrid(world.obstacles)

    fun at(p: Spot): Float {
        val x = p.x.toDouble()
        val y = p.y.toDouble()
        val z = p.z.toDouble()
        val low = maxOf(world.terrain.height(x, z), world.terrain.water ?: -999.0)
        return minOf(y - low, near.at(x, z).minOfOrNull { it.distance(x, z, y) } ?: FAR).toFloat()
    }

    /** Whether something with [radius] can go straight from [a] to [b]. */
    fun isOpen(a: Spot, b: Spot, radius: Float): Boolean {
        val steps = (a.distance(b.x, b.y, b.z) / 0.25f).toInt() + 1
        return (0..steps).all { i ->
            val t = i.toFloat() / steps
            at(Spot(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t)) > radius
        }
    }

    /** Whether nothing touches the ring of a gate. */
    fun fits(gate: Gate): Boolean {
        val yaw = Math.toRadians(gate.yawDeg.toDouble())
        return (0 until 24).all { k ->
            val a = 2 * PI * k / 24
            val level = cos(a) * (Gate.RADIUS + 0.32)
            at(
                Spot(
                    gate.at.x + (cos(yaw) * level).toFloat(),
                    gate.at.y + (sin(a) * (Gate.RADIUS + 0.32)).toFloat(),
                    gate.at.z - (sin(yaw) * level).toFloat(),
                ),
            ) > 0.3f
        }
    }

    private companion object {
        const val FAR = 9.0
    }
}

/**
 * Gates in random places, each a straight and free flight from the last one, and never a sharp turn back.
 * Null when luck runs out, which the tests have not seen.
 */
private fun dailySpots(map: FlightMap, random: Random): List<Spot>? {
    val world = builtWorld(map)
    val room = Clearance(world)
    val body = Presets.of(PhysicsMode.NORMAL).bodyRadius().toFloat() + 0.7f
    val reach = when (map) {
        FlightMap.NEIGHBOURHOOD -> 95f
        FlightMap.LAKESIDE, FlightMap.COAST -> 150f
        FlightMap.CITY -> 170f
    }
    val pad = Spot(0f, world.floorAt(0f, 0f) + 1.2f, 0f)
    val overPad = pad.copy(y = pad.y + 5f)

    fun next(spots: List<Spot>, isLast: Boolean): Spot? {
        val from = spots.last()
        val before = spots.getOrNull(spots.size - 2)
        repeat(120) {
            val way = random.nextFloat() * 2f * PI.toFloat()
            val far = 28f + random.nextFloat() * 40f
            val x = from.x + sin(way) * far
            val z = from.z + cos(way) * far
            if (abs(x) > reach || abs(z) > reach) return@repeat
            if (before != null) {
                val turn = way - atan2(from.x - before.x, from.z - before.z)
                // At most 100 degrees off the way it came.
                if (cos(turn) < -0.17f) return@repeat
            }
            val low = maxOf(world.terrain.height(x.toDouble(), z.toDouble()), world.terrain.water ?: -999.0).toFloat()
            val at = Spot(x, low + 5f + random.nextFloat() * 11f, z)
            if (abs(at.y - from.y) > 0.5f * far) return@repeat
            if (spots.any { it.distance(at.x, at.y, at.z) < 18f }) return@repeat
            if (isLast && at.distance(0f, pad.y, 0f) !in 22f..75f) return@repeat
            if (!room.isOpen(from, at, body)) return@repeat
            if (isLast && !room.isOpen(at, overPad, body)) return@repeat
            return at
        }
        return null
    }

    repeat(400) {
        val spots = arrayListOf(pad)
        while (spots.size <= Daily.GATES) spots += next(spots, isLast = spots.size == Daily.GATES) ?: break
        val gates = spots.drop(1)
        if (gates.size == Daily.GATES && Gate.through(gates).all(room::fits)) return gates
    }
    return null
}
