package yard.drone.app.sim

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/** What happens after a hit: the drone drops, bounces, and comes to lie on its side. */
class CrashFall {
    var up = 0.0
        private set
    var rollDeg = 0.0
        private set
    var pitchDeg = 0.0
        private set
    var seconds = 0.0
        private set
    private var low = 0.0
    private var speed = 0.0

    val settled: Boolean get() = seconds > SHOWN_S && up <= low + 0.01

    /** A flash over the picture that fades, from 1 to 0. */
    val flash: Float get() = exp(-seconds * 4.0).toFloat()

    /** [low] is the height of what the drone falls onto. */
    fun start(up: Double, low: Double) {
        this.up = up
        this.low = minOf(low, up)
        rollDeg = 0.0
        pitchDeg = 0.0
        seconds = 0.0
        speed = 0.0
    }

    fun step(dt: Double) {
        seconds += dt
        speed -= GRAVITY * dt
        up += speed * dt
        if (up <= low) {
            up = low
            speed = if (speed < -1.5) -speed * BOUNCE else 0.0
        }
        val turn = 1.0 - exp(-dt / TURN_S)
        rollDeg += (LIES_AT_DEG - rollDeg) * turn
        pitchDeg = 14.0 * sin(seconds * 17.0) * exp(-seconds * 3.0)
        if (abs(pitchDeg) < 0.05) pitchDeg = 0.0
    }

    private companion object {
        const val GRAVITY = 9.80665
        const val BOUNCE = 0.3
        const val TURN_S = 0.35
        const val LIES_AT_DEG = 68.0

        /** Long enough to see what happened before the summary covers it. */
        const val SHOWN_S = 1.5
    }
}
