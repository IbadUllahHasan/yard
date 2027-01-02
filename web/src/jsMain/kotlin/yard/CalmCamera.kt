package yard.drone.web

import yard.drone.app.sim.AircraftState
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

/**
 * Makes the picture easier on the eyes. The drone flies as it always does.
 *
 * The view answers the sticks at once: a drone takes a moment to start and stop turning, and a picture that
 * turns on after the pilot has let go is what makes people dizzy. So in first person it looks where the drone
 * will look when that moment is over, and eases in and out only a little.
 */
internal class CalmCamera {
    /** Where the drone was, and where it was shown. */
    private var seen: AircraftState? = null
    private var shownX = 0f
    private var shownY = 0f
    private var shownZ = 0f

    /** Where the view looked in first person, and how fast it turned, in degrees and degrees a second. */
    private var looks = false
    private var yaw = 0f
    private var tilt = 0f
    private var turnRate = 0f
    private var tiltRate = 0f

    /** How dark the edges are, from 0 to 1. They hide what rushes by there. */
    var edges = 0f
        private set

    /** Whether it has not shown anything yet. */
    val isNew: Boolean get() = seen == null

    /** What the pilot sees from, and the drone as it is in that picture. */
    class View(val eye: AircraftState, val craft: AircraftState)

    /** The next flight starts without easing. */
    fun forget() {
        seen = null
        looks = false
    }

    /** [eye] is the model's own view. [lagS] is how long the drone takes to follow the stick in a turn. */
    fun follow(dt: Float, eye: AircraftState, craft: AircraftState, firstPerson: Boolean, lagS: Float): View {
        val before = seen
        seen = craft
        val jumped = before == null || hypot(hypot(craft.x - shownX, craft.z - shownZ), craft.y - shownY) > JUMP_METERS
        if (jumped) {
            shownX = craft.x
            shownY = craft.y
            shownZ = craft.z
            looks = false
        } else if (dt > 0f) {
            // The flight is worked out in steps of 2 ms, so a picture gets eight of them or nine, and that shows as a
            // tremble. Going on at the drone's own speed and only leaning toward where it is takes that out.
            val moves = craft.x != before!!.x || craft.y != before.y || craft.z != before.z
            val lean = 1f - exp(-dt / LEAN_S)
            fun along(from: Float, to: Float, speed: Float) = (from + if (moves) speed * dt else 0f).let { it + (to - it) * lean }
            shownX = along(shownX, craft.x, craft.vx)
            shownY = along(shownY, craft.y, craft.vy)
            shownZ = along(shownZ, craft.z, craft.vz)
        }
        val x = shownX - craft.x
        val y = shownY - craft.y
        val z = shownZ - craft.z
        val placed = craft.copy(x = craft.x + x, y = craft.y + y, z = craft.z + z)
        if (!firstPerson) {
            looks = false
            edges = 0f
            return View(eye.copy(x = eye.x + x, y = eye.y + y, z = eye.z + z), placed)
        }
        val turns = before != null && craft.yawDeg != before.yawDeg
        look(dt, eye.yawDeg + if (turns) craft.yawRate * lagS else 0f, eye.gimbalDeg)
        return View(eye.copy(x = eye.x + x, y = eye.y + y, z = eye.z + z, yawDeg = yaw, gimbalDeg = tilt.coerceIn(-90f, 90f)), placed)
    }

    private fun look(dt: Float, toYaw: Float, toTilt: Float) {
        if (!looks) {
            looks = true
            yaw = toYaw
            tilt = toTilt
            turnRate = 0f
            tiltRate = 0f
            edges = 0f
            return
        }
        if (dt <= 0f) return
        val turn = ease(wrapped(yaw - toYaw), turnRate, 2f / TURN_S, dt)
        yaw = toYaw + turn.first
        turnRate = turn.second
        val swing = ease(tilt - toTilt, tiltRate, 2f / TILT_S, dt)
        tilt = toTilt + swing.first
        tiltRate = swing.second

        val fast = ((abs(turnRate) - CALM_RATE) / (FAST_RATE - CALM_RATE)).coerceIn(0f, 1f)
        val goal = fast * fast * (3f - 2f * fast)
        edges += (goal - edges) * (1f - exp(-dt / if (goal > edges) EDGES_IN_S else EDGES_OUT_S))
        if (goal == 0f && edges < 0.01f) edges = 0f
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
        /** How long the view takes to ease into a turn. More than this feels like it swims. */
        const val TURN_S = 0.08f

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
