package yard.drone.app.sim

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** What the pilot is out to do. */
enum class Activity(val label: String) {
    FREE("Free flight"),
    GATES("Gate race"),
    LANDING("Precision landing"),
    DAILY("Daily"),
    SCHOOL("Flight school"),
}

/** A spot on the map in the picture's axes: x east, y up, z north. */
data class Spot(val x: Float, val y: Float, val z: Float) {
    fun distance(x: Float, y: Float, z: Float): Float {
        val dx = x - this.x
        val dy = y - this.y
        val dz = z - this.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}

/** A round gate. [yawDeg] is the compass direction through it. It counts from either side. */
data class Gate(val at: Spot, val yawDeg: Float) {
    fun isPassed(from: Spot, to: Spot): Boolean {
        val yaw = Math.toRadians(yawDeg.toDouble())
        val aheadX = sin(yaw).toFloat()
        val aheadZ = cos(yaw).toFloat()
        val before = (from.x - at.x) * aheadX + (from.z - at.z) * aheadZ
        val after = (to.x - at.x) * aheadX + (to.z - at.z) * aheadZ
        if ((before < 0f) == (after < 0f)) return false
        val t = before / (before - after)
        val x = from.x + (to.x - from.x) * t
        val y = from.y + (to.y - from.y) * t
        val z = from.z + (to.z - from.z) * t
        return at.distance(x, y, z) < RADIUS
    }

    companion object {
        const val RADIUS = 2.2f

        /** Turns each gate halfway between the way in and the way out. The first way in is from the pad. */
        fun through(spots: List<Spot>): List<Gate> = spots.mapIndexed { i, at ->
            val last = spots.getOrNull(i - 1) ?: Spot(0f, 1f, 0f)
            val next = spots.getOrNull(i + 1) ?: at
            fun way(a: Spot, b: Spot): Pair<Float, Float> {
                val length = hypot(b.x - a.x, b.z - a.z).coerceAtLeast(1e-3f)
                return (b.x - a.x) / length to (b.z - a.z) / length
            }
            val (inX, inZ) = way(last, at)
            val (outX, outZ) = if (next === at) inX to inZ else way(at, next)
            Gate(at, Math.toDegrees(kotlin.math.atan2((inX + outX).toDouble(), (inZ + outZ).toDouble())).toFloat())
        }
    }
}

/** Gates in order, against the clock. The clock runs from the moment the drone is off the ground. */
class GateRace(val gates: List<Gate>) {
    var next = 0
        private set
    var seconds = 0.0
        private set
    val done: Boolean get() = next == gates.size

    /** True when this step went through the next gate. */
    fun fly(dt: Double, from: Spot, to: Spot): Boolean {
        if (done) return false
        seconds += dt
        if (!gates[next].isPassed(from, to)) return false
        next++
        return true
    }
}

/** Landings on marked spots, in order. The closer to the middle, the more points. */
class LandingRun(val targets: List<Spot>) {
    private val landings = ArrayList<Int>()
    val next: Int get() = landings.size
    val points: Int get() = landings.sum()
    val done: Boolean get() = next == targets.size

    /** The points for standing here, or null when this is not on the next target. */
    fun land(at: Spot): Int? {
        if (done) return null
        val target = targets[next]
        val off = hypot(at.x - target.x, at.z - target.z)
        if (off > RADIUS || kotlin.math.abs(at.y - target.y) > 0.5f) return null
        val points = (MOST * (1f - (off - BULLSEYE).coerceAtLeast(0f) / (RADIUS - BULLSEYE))).roundToInt()
        landings += points
        return points
    }

    companion object {
        const val RADIUS = 1.8f
        const val BULLSEYE = 0.15f
        const val MOST = 100
    }
}

/** How a finished challenge went. [value] is seconds for a race and points for landings. */
data class ChallengeResult(val activity: Activity, val value: Float, val best: Float, val isBest: Boolean)
