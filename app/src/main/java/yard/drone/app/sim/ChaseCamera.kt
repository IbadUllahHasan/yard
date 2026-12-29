package yard.drone.app.sim

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/** Looks at the drone from behind. It swings around a little late, and moves in when something is in the way. */
class ChaseCamera {
    private var yaw = 0.0
    private var reach = FAR

    fun reset(yawDeg: Float) {
        yaw = Math.toRadians(yawDeg.toDouble())
        reach = FAR
    }

    /**
     * The camera's place as an [AircraftState]. Tilting the drone's camera down lifts this one above
     * the drone. [isClear] says whether the camera fits at a point: x east, y up, z north.
     */
    fun follow(dt: Double, craft: AircraftState, isClear: (Double, Double, Double) -> Boolean): AircraftState {
        val target = Math.toRadians(craft.yawDeg.toDouble())
        val behind = target - yaw
        yaw += atan2(sin(behind), cos(behind)) * (1.0 - exp(-dt / SWING_S))
        val lift = Math.toRadians(LIFT_DEG - craft.gimbalDeg * LIFT_PER_TILT)
        val x = craft.x.toDouble()
        val y = craft.y + ABOVE
        val z = craft.z.toDouble()
        val backX = -sin(yaw) * cos(lift)
        val backY = sin(lift)
        val backZ = -cos(yaw) * cos(lift)
        var room = NEAR
        while (room < FAR && isClear(x + backX * (room + STEP), y + backY * (room + STEP), z + backZ * (room + STEP))) room += STEP
        room = room.coerceAtMost(FAR)
        // In at once, so nothing ever covers the picture, and out again slowly.
        reach = if (room < reach) room else reach + (room - reach) * (1.0 - exp(-dt / OUT_S))
        return craft.copy(
            x = (x + backX * reach).toFloat(),
            y = (y + backY * reach).toFloat(),
            z = (z + backZ * reach).toFloat(),
            yawDeg = Math.toDegrees(yaw).toFloat(),
            gimbalDeg = -Math.toDegrees(atan2(backY, hypot(backX, backZ))).toFloat() + LOOK_UP_DEG,
        )
    }

    private companion object {
        const val FAR = 1.8
        const val NEAR = 0.5
        const val STEP = 0.1
        const val ABOVE = 0.12
        const val SWING_S = 0.22
        const val OUT_S = 0.5
        const val LIFT_DEG = 20.0
        const val LIFT_PER_TILT = 0.74

        /** Puts the drone a little below the middle, where it does not cover the way ahead. */
        const val LOOK_UP_DEG = 7f
    }
}
