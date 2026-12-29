package yard.drone.app.physics

/** Takes the drone up to a hover, and brings it down where it is. */
object PadPilot {
    /** The hover an automatic takeoff ends in, the same height as DJI's. */
    const val HOVER_HEIGHT: Double = 1.2
    private const val CLIMB_SPEED: Double = 1.0
    private const val CLOSE: Double = 0.1

    /** False once the drone is at hover height, and [out] is then centered. */
    fun takeOff(state: DroneState, params: PhysicsParams, out: Sticks): Boolean {
        stopSticks(out, state, atti(state, params))
        val left = HOVER_HEIGHT - state.clearance
        if (left < CLOSE) return false
        val speed = (1.5 * left).coerceAtMost(CLIMB_SPEED) / params.get(ParamId.ASCENT)
        out.throttle = HomePilot.stickFor(
            speed,
            params.get(ParamId.DEADZONE_YT) / 100.0,
            params.get(ParamId.EXPO),
        )
        return true
    }

    /** Straight down. The simulator slows the last meters. A pilot who holds the right stick still moves it sideways. */
    fun land(state: DroneState, params: PhysicsParams, sticks: Sticks) {
        if (sticks.pitch == 0.0 && sticks.roll == 0.0) stopSticks(sticks, state, atti(state, params))
        sticks.throttle = -1.0
    }

    private fun atti(state: DroneState, params: PhysicsParams): Boolean =
        params.mode == PhysicsMode.ATTI || state.attiFallback
}
