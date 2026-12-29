package yard.drone.app.physics

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Flies the return to the pad by moving the sticks, the way a pilot would.
 * It slows down early enough to stop over the pad, then descends.
 * It assumes the straight line to the pad is clear.
 */
object HomePilot {
    /** Closer than this and slower than [DESCEND_SPEED], the aircraft may come down. */
    const val DESCEND_RADIUS: Double = 0.6
    const val DESCEND_SPEED: Double = 0.6

    private const val GROUND: Double = 0.02

    /** ATTI has no published speed cap and no velocity gain, so the pilot brings its own. */
    private const val ATTI_CRUISE: Double = 10.0
    private const val ATTI_GAIN: Double = 1.5

    /** Share of the available bank the approach plans to brake with. The rest is margin. */
    private const val BRAKE_SHARE: Double = 0.4

    /** Descent slows with height, down to this speed at touchdown. */
    private const val TOUCHDOWN_SPEED: Double = 0.4

    fun steer(state: DroneState, params: PhysicsParams, homeEast: Double, homeNorth: Double, out: Sticks) {
        val atti = params.mode == PhysicsMode.ATTI || state.attiFallback
        val dx = homeEast - state.x
        val dy = homeNorth - state.y
        val gain = if (atti) ATTI_GAIN else params.get(ParamId.KV).coerceAtLeast(0.1)
        val lag = params.get(ParamId.INPUT_DELAY) + params.get(ParamId.TAU_ATT) + 1.0 / gain +
            if (atti) 0.0 else params.get(ParamId.TAU_CMD)

        // Aim from where the aircraft will be once it answers the stick.
        val aheadX = dx - state.vx * lag
        val aheadY = dy - state.vy * lag
        val ahead = hypot(aheadX, aheadY)
        val tiltMax = Math.toRadians(params.get(ParamId.TILT_DEG))
        val brake = BRAKE_SHARE * G * tan(tiltMax)
        val published = params.get(ParamId.VMAX)
        val cruise = if (atti || published.isNaN()) ATTI_CRUISE else published
        val speed = approachSpeed(ahead, brake, 1.0 / (2.0 * lag)).coerceAtMost(cruise)
        val wantX = if (ahead > 1e-6) aheadX / ahead * speed else 0.0
        val wantY = if (ahead > 1e-6) aheadY / ahead * speed else 0.0

        // Positioned modes take a speed on the stick. ATTI takes a bank angle.
        var east = 0.0
        var north = 0.0
        if (atti) {
            val drag = params.get(ParamId.KD)
            val windDir = Math.toRadians(params.get(ParamId.WIND_DIR))
            val wind = params.get(ParamId.WIND_SPEED)
            val ax = gain * (wantX - state.vx) + drag * (state.vx - wind * sin(windDir))
            val ay = gain * (wantY - state.vy) + drag * (state.vy - wind * cos(windDir))
            val a = hypot(ax, ay)
            if (a > 1e-6) {
                val bank = atan(a / G) / tiltMax
                east = ax / a * bank
                north = ay / a * bank
            }
        } else if (cruise > 0.0) {
            east = wantX / cruise
            north = wantY / cruise
        }
        val size = hypot(east, north)
        if (size > 1.0) {
            east /= size
            north /= size
        }

        val s = sin(state.psi)
        val c = cos(state.psi)
        val expo = params.get(ParamId.EXPO)
        val dead = params.get(ParamId.DEADZONE_PR) / 100.0
        val overPad = hypot(dx, dy) < DESCEND_RADIUS && state.speedH() < DESCEND_SPEED
        out.set(
            stickFor(east * s + north * c, dead, expo),
            stickFor(east * c - north * s, dead, expo),
            if (overPad && state.z > GROUND) descendStick(state.z, params, expo) else 0.0,
            0.0,
        )
    }

    /** Fastest speed that can still stop in [distance]. Linear close in, so it settles instead of hunting. */
    private fun approachSpeed(distance: Double, brake: Double, gain: Double): Double {
        val linear = brake / (gain * gain)
        return if (distance <= linear) gain * distance else sqrt(2.0 * brake * (distance - linear / 2.0))
    }

    private fun descendStick(height: Double, params: PhysicsParams, expo: Double): Double {
        val cap = params.get(ParamId.DESCENT)
        if (cap <= 0.0) return 0.0
        val speed = height.coerceIn(TOUCHDOWN_SPEED, maxOf(TOUCHDOWN_SPEED, 0.7 * cap))
        return -stickFor((speed / cap).coerceAtMost(1.0), params.get(ParamId.DEADZONE_YT) / 100.0, expo)
    }

    /** The stick position that the simulator's deadzone and expo turn into [wanted]. */
    internal fun stickFor(wanted: Double, dead: Double, expo: Double): Double {
        val target = abs(wanted).coerceAtMost(1.0)
        if (target < 1e-4) return 0.0
        var low = 0.0
        var high = 1.0
        repeat(24) {
            val mid = (low + high) / 2.0
            if ((1.0 - expo) * mid + expo * mid * mid * mid < target) low = mid else high = mid
        }
        val stick = dead + (1.0 - dead) * high
        return if (wanted < 0.0) -stick else stick
    }
}
