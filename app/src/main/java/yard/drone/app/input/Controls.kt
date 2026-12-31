package yard.drone.app.input

import yard.drone.app.protocol.Axes

enum class Pace { LIVE, SLOW, SILENT }

enum class StickOrigin { REMOTE, PAD, TOUCH }

data class StickChoice(
    val axes: Axes,
    val origin: StickOrigin,
    val pace: Pace,
)

/**
 * Left stick climbs and rotates. Right stick moves forward, back, and sideways.
 * Right on a stick is right for the aircraft, on the remote and on screen, with nothing to configure.
 * A remote sample is used until it is a full second old. A gamepad flies while one of its sticks is pushed.
 */
object Controls {
    const val SLOW_AFTER_MS = 250L
    const val SILENT_AFTER_MS = 1000L

    data class Command(
        val climb: Float,
        val yaw: Float,
        val pitch: Float,
        val roll: Float,
        val wheel: Float,
    )

    fun command(axes: Axes): Command {
        return Command(
            climb = axes.leftY,
            yaw = axes.leftX,
            pitch = axes.rightY,
            roll = axes.rightX,
            wheel = axes.wheel,
        )
    }

    fun choose(remote: Axes?, ageMs: Long?, touch: Axes, pad: Axes = Axes.center()): StickChoice {
        if (remote != null && ageMs != null && ageMs < SILENT_AFTER_MS) {
            val pace = if (ageMs > SLOW_AFTER_MS) Pace.SLOW else Pace.LIVE
            return StickChoice(remote, StickOrigin.REMOTE, pace)
        }
        if (pad != Axes.center()) return StickChoice(pad, StickOrigin.PAD, Pace.SILENT)
        return StickChoice(touch, StickOrigin.TOUCH, Pace.SILENT)
    }
}
