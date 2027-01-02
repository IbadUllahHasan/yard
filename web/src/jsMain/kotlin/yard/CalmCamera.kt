package yard.drone.web

import yard.drone.app.sim.AircraftState
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

/**
 * What the pilot sees from the drone's own camera, made easier on the eyes. The drone flies as it always does.
 * Only the picture eases in and out of a turn, as a gimbal does, and follows a little behind.
 */
internal class CalmCamera {
    private var shown: AircraftState? = null
    private var seen: AircraftState? = null

    /** How fast the picture turns, in degrees a second. */
    private var turnRate = 0f
    private var tiltRate = 0f

    /** How dark the edges are, from 0 to 1. They hide what rushes by there, which is what makes people dizzy. */
    var edges = 0f
        private set

    /** Whether it has not shown anything yet. */
    val isNew: Boolean get() = shown == null

    /** The next flight, or the next look through this camera, starts without easing. */
    fun forget() {
        shown = null
        seen = null
        turnRate = 0f
        tiltRate = 0f
        edges = 0f
    }

    fun follow(dt: Float, eye: AircraftState): AircraftState {
        val from = shown
        val before = seen
        seen = eye
        if (from == null || before == null || hypot(hypot(eye.x - from.x, eye.z - from.z), eye.y - from.y) > JUMP_METERS) {
            forget()
            seen = eye
            return eye.also { shown = it }
        }
        if (dt <= 0f) return from
        // The flight is worked out in steps of 2 ms, so a picture gets eight of them or nine, and that shows as a
        // tremble. Going on at the drone's own speed and only leaning toward where it is takes that out.
        val moves = eye.x != before.x || eye.y != before.y || eye.z != before.z
        val lean = 1f - exp(-dt / LEAN_S)
        fun along(from: Float, to: Float, speed: Float) = (from + if (moves) speed * dt else 0f).let { it + (to - it) * lean }

        val turn = ease(wrapped(from.yawDeg - eye.yawDeg), turnRate, 2f / TURN_S, dt)
        turnRate = turn.second
        val tilt = ease(from.gimbalDeg - eye.gimbalDeg, tiltRate, 2f / TILT_S, dt)
        tiltRate = tilt.second

        val fast = ((abs(turnRate) - CALM_RATE) / (FAST_RATE - CALM_RATE)).coerceIn(0f, 1f)
        val goal = fast * fast * (3f - 2f * fast)
        edges += (goal - edges) * (1f - exp(-dt / if (goal > edges) EDGES_IN_S else EDGES_OUT_S))
        if (goal == 0f && edges < 0.01f) edges = 0f

        return eye.copy(
            x = along(from.x, eye.x, eye.vx),
            y = along(from.y, eye.y, eye.vy),
            z = along(from.z, eye.z, eye.vz),
            yawDeg = eye.yawDeg + turn.first,
            gimbalDeg = (eye.gimbalDeg + tilt.first).coerceIn(-90f, 90f),
        ).also { shown = it }
    }

    /** A spring that never swings past its goal. [off] is how far from the goal it is. Gives the next distance and speed. */
    private fun ease(off: Float, speed: Float, pull: Float, dt: Float): Pair<Float, Float> {
        val fade = exp(-pull * dt)
        val gone = (speed + pull * off) * dt
        return (off + gone) * fade to (speed - pull * gone) * fade
    }

    private fun wrapped(degrees: Float): Float {
        val turn = degrees.mod(360f)
        return if (turn > 180f) turn - 360f else turn
    }

    private companion object {
        /** How far the picture is behind in a steady turn, in seconds. */
        const val TURN_S = 0.16f

        /** One notch of the mouse wheel is a jump of 5 degrees without this. */
        const val TILT_S = 0.14f
        const val LEAN_S = 0.12f

        /** So far in one picture is a new start. */
        const val JUMP_METERS = 3f

        /** Degrees a second. A full turn on Normal is 60, and on Sport 130. */
        const val CALM_RATE = 30f
        const val FAST_RATE = 110f
        const val EDGES_IN_S = 0.18f
        const val EDGES_OUT_S = 0.35f
    }
}
