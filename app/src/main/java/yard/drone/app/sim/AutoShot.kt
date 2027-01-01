package yard.drone.app.sim

import yard.drone.app.physics.DroneState
import yard.drone.app.physics.HomePilot
import yard.drone.app.physics.Obstacle
import yard.drone.app.physics.ParamId
import yard.drone.app.physics.PhysicsParams
import yard.drone.app.physics.Sticks
import yard.drone.app.physics.Terrain
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/** The moves the drone can film by itself, around whatever the camera points at. */
enum class AutoShot(val label: String) {
    CIRCLE("Circle"),
    PULL_AWAY("Pull away"),
    ROCKET("Rocket"),
    SPIRAL("Spiral"),
}

/** East, north, up, in meters. */
data class Place(val east: Double, val north: Double, val up: Double)

/** Where one automatic shot goes, worked out before it starts. */
class ShotPath private constructor(
    val shot: AutoShot,
    val subject: Place,
    private val from: Place,
    params: PhysicsParams,
    /** How much of the full move there is room for. */
    private val share: Double,
) {
    private val radius = hypot(from.east - subject.east, from.north - subject.north)
    private val bearing = atan2(from.east - subject.east, from.north - subject.north)
    private val out = when (shot) {
        AutoShot.PULL_AWAY -> 30.0 * share
        AutoShot.SPIRAL -> 14.0 * share
        else -> 0.0
    }
    private val rise = when (shot) {
        AutoShot.PULL_AWAY -> 20.0 * share
        AutoShot.ROCKET -> 35.0 * share
        AutoShot.SPIRAL -> 12.0 * share
        AutoShot.CIRCLE -> 0.0
    }
    private val turn = if (shot == AutoShot.CIRCLE || shot == AutoShot.SPIRAL) 2.0 * PI else 0.0

    /** Slow enough for a smooth film, and always well inside what this flight mode can do. */
    val seconds: Double = maxOf(
        LEAST_S,
        turn * (radius + out / 2.0) / minOf(5.0, 0.6 * params.get(ParamId.VMAX)),
        out / minOf(4.0, 0.6 * params.get(ParamId.VMAX)),
        rise / (0.7 * params.get(ParamId.ASCENT)),
        turn / Math.toRadians(MOST_TURN),
    ) / (1.0 - EASE)

    fun at(time: Double): Place {
        val done = eased((time / seconds).coerceIn(0.0, 1.0))
        val angle = bearing + turn * done
        val away = radius + out * done
        return Place(subject.east + away * sin(angle), subject.north + away * cos(angle), from.up + rise * done)
    }

    /** Speeds up over the first [EASE] of the time, slows down over the last, and is steady in between. */
    private fun eased(t: Double): Double {
        val top = 1.0 / (1.0 - EASE)
        return when {
            t < EASE -> top * t * t / (2.0 * EASE)
            t > 1.0 - EASE -> 1.0 - top * (1.0 - t) * (1.0 - t) / (2.0 * EASE)
            else -> top * (t - EASE / 2.0)
        }
    }

    private fun isFree(isClear: (Place) -> Boolean): Boolean {
        val steps = (seconds / CHECK_S).toInt()
        return (1..steps).all { isClear(at(it * CHECK_S)) }
    }

    companion object {
        private const val EASE = 0.15
        private const val LEAST_S = 7.0

        /** Degrees a second. Any faster is hard to watch, and hard to follow for the drone. */
        private const val MOST_TURN = 14.0
        private const val CHECK_S = 0.1
        const val NEAREST = 3.0
        const val FARTHEST = 60.0

        /**
         * The longest version of a shot that nothing is in the way of, or null when there is none.
         * [isClear] says whether the drone fits at a place with room to spare.
         */
        fun plan(shot: AutoShot, subject: Place, state: DroneState, params: PhysicsParams, isClear: (Place) -> Boolean): ShotPath? {
            val from = Place(state.x, state.y, state.z)
            // A circle is whole or it is nothing.
            val shares = if (shot == AutoShot.CIRCLE) listOf(1.0) else listOf(1.0, 0.75, 0.5)
            return shares.firstNotNullOfOrNull { share ->
                ShotPath(shot, subject, from, params, share).takeIf { it.isFree(isClear) }
            }
        }

        /**
         * What the middle of the picture shows: a house or a tree as a whole, or a spot on the ground.
         * Null when that is only sky, or too far away. [yawDeg] is a compass direction and [tiltDeg] is 0 at the horizon.
         */
        fun subject(eye: Place, yawDeg: Double, tiltDeg: Double, obstacles: List<Obstacle>, ground: Terrain): Place? {
            val yaw = Math.toRadians(yawDeg)
            val tilt = Math.toRadians(tiltDeg)
            val east = sin(yaw) * cos(tilt)
            val north = cos(yaw) * cos(tilt)
            val up = sin(tilt)
            // Only what the line of sight can touch.
            val near = obstacles.filter { thing ->
                val e = (thing.extent.minEast + thing.extent.maxEast) / 2.0 - eye.east
                val n = (thing.extent.minNorth + thing.extent.maxNorth) / 2.0 - eye.north
                val size = hypot(thing.extent.maxEast - thing.extent.minEast, thing.extent.maxNorth - thing.extent.minNorth) / 2.0
                hypot(e, n) < FARTHEST + size
            }
            var far = 0.5
            while (far < FARTHEST) {
                val spot = Place(eye.east + east * far, eye.north + north * far, eye.up + up * far)
                val hit = near.firstOrNull { it.distance(spot.east, spot.north, spot.up) < 0.1 }
                if (hit != null) return Place(
                    (hit.extent.minEast + hit.extent.maxEast) / 2.0,
                    (hit.extent.minNorth + hit.extent.maxNorth) / 2.0,
                    spot.up,
                )
                if (spot.up < max(ground.height(spot.east, spot.north), ground.water ?: Double.NEGATIVE_INFINITY)) return spot
                far += 0.2
            }
            return null
        }
    }
}

/** Flies a [ShotPath] by moving the sticks, and keeps the camera on the subject. */
class ShotPilot(val path: ShotPath) {
    var time = 0.0
        private set

    val done: Boolean get() = time >= path.seconds

    /** Sets the sticks for the next [dt] seconds and returns where the camera has to point. */
    fun steer(dt: Double, state: DroneState, params: PhysicsParams, gimbalDeg: Float, out: Sticks): Float {
        time += dt
        val now = path.at(time)
        // The drone answers late, so it gets the speed it needs a little later.
        val lag = params.get(ParamId.INPUT_DELAY) + params.get(ParamId.TAU_CMD) + params.get(ParamId.TAU_ATT) +
            1.0 / params.get(ParamId.KV).coerceAtLeast(0.1)
        val soon = path.at(time + lag)
        val sooner = path.at(time + lag + STEP)
        val expo = params.get(ParamId.EXPO)
        val dead = params.get(ParamId.DEADZONE_PR) / 100.0
        val deadLeft = params.get(ParamId.DEADZONE_YT) / 100.0

        var east = (sooner.east - soon.east) / STEP + PULL * (halfway(now.east, soon.east) - state.x - state.vx * lag / 2.0)
        var north = (sooner.north - soon.north) / STEP + PULL * (halfway(now.north, soon.north) - state.y - state.vy * lag / 2.0)
        val top = params.get(ParamId.VMAX)
        val size = hypot(east, north)
        if (size > top) {
            east *= top / size
            north *= top / size
        }
        // By the time it answers, it will have turned on.
        val heading = state.psi + state.yawRate * (params.get(ParamId.INPUT_DELAY) + params.get(ParamId.TAU_CMD))
        val s = sin(heading)
        val c = cos(heading)
        val lagUp = params.get(ParamId.INPUT_DELAY) + params.get(ParamId.TAU_VZ)
        val climb = (path.at(time + lagUp + STEP).up - path.at(time + lagUp).up) / STEP + PULL * (now.up - state.z)
        val limit = params.get(if (climb > 0.0) ParamId.ASCENT else ParamId.DESCENT)

        val toEast = path.subject.east - state.x
        val toNorth = path.subject.north - state.y
        val wanted = atan2(toEast, toNorth)
        val ahead = atan2(path.subject.east - sooner.east, path.subject.north - sooner.north) -
            atan2(path.subject.east - soon.east, path.subject.north - soon.north)
        val rate = turnBy(ahead) / STEP + 1.6 * turnBy(wanted - state.psi)
        out.set(
            pitch = HomePilot.stickFor((east * s + north * c) / top, dead, expo),
            roll = HomePilot.stickFor((east * c - north * s) / top, dead, expo),
            throttle = HomePilot.stickFor((climb / limit).coerceIn(-1.0, 1.0), deadLeft, expo),
            yaw = HomePilot.stickFor((rate / Math.toRadians(params.get(ParamId.YAW_RATE))).coerceIn(-1.0, 1.0), deadLeft, expo),
        )
        val tilt = Math.toDegrees(atan2(path.subject.up - state.z, hypot(toEast, toNorth))).coerceIn(-90.0, 0.0)
        val move = (tilt - gimbalDeg).coerceIn(-TILT_RATE * dt, TILT_RATE * dt)
        return (gimbalDeg + move).toFloat()
    }

    private fun halfway(a: Double, b: Double): Double = (a + b) / 2.0

    private fun turnBy(angle: Double): Double = atan2(sin(angle), cos(angle))

    private companion object {
        const val STEP = 0.05

        /** How hard it goes back to the path, per second. */
        const val PULL = 1.3
        const val TILT_RATE = 35.0
    }
}
