package yard.drone.app.physics

import kotlin.math.hypot
import kotlin.math.tan

/**
 * The charge of a DJI Mini 2 battery, from 1 down to 0.
 * A calm hover empties it in the 31 minutes DJI publishes. Everything harder than a hover takes more.
 */
class Battery {
    var charge: Double = 1.0
        private set

    fun fill(to: Double = 1.0) {
        charge = to
    }

    fun drain(seconds: Double, state: DroneState, params: PhysicsParams) {
        charge = (charge - seconds * draw(state, params) / HOVER_SECONDS).coerceAtLeast(0.0)
    }

    companion object {
        /** DJI Mini 2: 31 minutes in the air, 249 g, 17.32 Wh. */
        const val HOVER_SECONDS: Double = 31.0 * 60.0
        private const val MASS_KG: Double = 0.249
        private const val HOVER_WATTS: Double = 17.32 * 3600.0 / HOVER_SECONDS

        /** The propellers already move through the oncoming air, so part of the push against drag comes free. */
        private const val DRAG_SHARE: Double = 0.5
        private const val LEAST: Double = 0.6

        const val LOW: Double = 0.2
        private const val RESERVE: Double = 0.1
        private const val LAST: Double = 0.04

        /** Power now, as a multiple of a calm hover. */
        fun draw(state: DroneState, params: PhysicsParams): Double {
            val turning = state.rpm / params.get(ParamId.HOVER_RPM)
            val lift = turning * turning * turning
            // On the ground only the propellers' own drag is left.
            if (state.onGround) return lift
            val against = G * hypot(tan(state.tiltF), tan(state.tiltR)) * state.speedH()
            val work = MASS_KG * (DRAG_SHARE * against + G * state.vz) / HOVER_WATTS
            return (lift + work).coerceAtLeast(LEAST)
        }

        /** The charge at which the drone has to turn back to reach the pad with some to spare. */
        fun neededForReturn(distance: Double, height: Double, params: PhysicsParams): Double {
            val published = params.get(ParamId.VMAX)
            val speed = if (published.isNaN()) ATTI_SPEED else published.coerceIn(1.0, ATTI_SPEED)
            val seconds = distance / speed + height / descent(params) + SETTLE_SECONDS
            return RESERVE + RETURN_DRAW * seconds / HOVER_SECONDS
        }

        /** The charge at which the drone has to come down where it is. */
        fun neededToLand(height: Double, params: PhysicsParams): Double =
            LAST + height / descent(params) / HOVER_SECONDS

        private fun descent(params: PhysicsParams): Double = params.get(ParamId.DESCENT).coerceAtLeast(0.5)

        private const val ATTI_SPEED: Double = 10.0
        private const val SETTLE_SECONDS: Double = 30.0
        private const val RETURN_DRAW: Double = 1.3
    }
}
