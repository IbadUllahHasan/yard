package yard.drone.app.sim

import yard.drone.app.physics.DroneState
import yard.drone.app.physics.ObstacleKind

/** What one flight came to. [crash] is what ended it, or null after a landing. */
data class FlightSummary(
    val seconds: Float,
    val meters: Float,
    val highest: Float,
    val topSpeed: Float,
    val batteryUsed: Float,
    val crash: ObstacleKind?,
    /** The longest landed flight so far, this one included. */
    val longestSeconds: Float,
    val isLongest: Boolean,
    /** Set when the flight finished a race or a landing run. */
    val challenge: ChallengeResult? = null,
    /** Set after a flight of the flight school, finished or not. */
    val lesson: LessonResult? = null,
)

/** Adds up a flight from the moment the drone leaves the ground. */
class FlightLog {
    private var seconds = 0.0
    private var meters = 0.0
    private var highest = 0.0
    private var topSpeed = 0.0

    fun clear() {
        seconds = 0.0
        meters = 0.0
        highest = 0.0
        topSpeed = 0.0
    }

    fun add(dt: Double, state: DroneState) {
        if (state.onGround) return
        val speed = state.speedH()
        seconds += dt
        meters += speed * dt
        highest = maxOf(highest, state.z)
        topSpeed = maxOf(topSpeed, speed)
    }

    fun summary(batteryUsed: Double, crash: ObstacleKind?, longestBefore: Float): FlightSummary {
        val time = seconds.toFloat()
        val longest = crash == null && time > longestBefore
        return FlightSummary(
            seconds = time,
            meters = meters.toFloat(),
            highest = highest.toFloat(),
            topSpeed = topSpeed.toFloat(),
            batteryUsed = batteryUsed.toFloat(),
            crash = crash,
            longestSeconds = if (longest) time else longestBefore,
            isLongest = longest,
        )
    }
}
