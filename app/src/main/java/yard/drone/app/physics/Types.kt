package yard.drone.app.physics

/** Physics preset. Independent of the remote Sport/Normal/Cine switch. */
enum class PhysicsMode { SPORT, NORMAL, CINE, ATTI }

enum class Provenance { DJI_SPEC, DERIVED, FORUM, ASSUMED }

enum class ParamId {
    VMAX,
    ASCENT,
    DESCENT,
    TILT_DEG,
    YAW_RATE,
    DEADZONE_PR,
    DEADZONE_YT,
    EXPO,
    INPUT_DELAY,
    TAU_CMD,
    KV,
    TAU_ATT,
    TAU_VZ,
    TAU_YAW,
    AZ_UP,
    AZ_DOWN,
    KD,
    KQ,
    POS_SOURCE,
    SURFACE_OK,
    GPS_LOCK,
    KP_POS,
    KP_ALT,
    TAU_WIND,
    HOLD_SPEED,
    HOLD_VMAX,
    ALT_VMAX,
    WIND_SPEED,
    WIND_DIR,
    GUST_SIGMA,
    GUST_TAU,
    WIND_TILT_ON,
    WIND_TILT_DEG,
    DIAGONAL_MM,
    PROP_DIAM_MM,
    HOVER_RPM,
    MAX_RPM,
    MAX_TW,
}

/** Already blended sticks, each in −1..1. Pitch is forward, roll is right. */
class Sticks {
    var pitch: Double = 0.0
    var roll: Double = 0.0
    var throttle: Double = 0.0
    var yaw: Double = 0.0

    fun set(pitch: Double, roll: Double, throttle: Double, yaw: Double) {
        this.pitch = pitch
        this.roll = roll
        this.throttle = throttle
        this.yaw = yaw
    }

    fun clear() {
        pitch = 0.0
        roll = 0.0
        throttle = 0.0
        yaw = 0.0
    }
}

/**
 * East, north, up. [psi] is heading, radians clockwise from north.
 * [tiltF] is nose-down, [tiltR] is right-wing-down, both radians.
 */
class DroneState {
    var x: Double = 0.0
    var y: Double = 0.0
    var z: Double = 1.5
    var vx: Double = 0.0
    var vy: Double = 0.0
    var vz: Double = 0.0
    var psi: Double = 0.0
    var tiltF: Double = 0.0
    var tiltR: Double = 0.0
    var yawRate: Double = 0.0
    var rpm: Double = 9640.0
    var thrustLimited: Boolean = false
    var attiFallback: Boolean = false
    var tiltDeg: Double = 0.0
    var holdX: Double = 0.0
    var holdY: Double = 0.0
    var holdZ: Double = 1.5
    var holding: Boolean = false
    var altHolding: Boolean = false

    /** The height of the ground, roof or deck right below. */
    var floor: Double = 0.0

    val onGround: Boolean get() = z <= floor + TOUCHING

    /** Height above whatever is right below. */
    val clearance: Double get() = z - floor

    fun speedH(): Double = kotlin.math.hypot(vx, vy)

    private companion object {
        /** A descent that levels off at the ground would otherwise never quite get there. */
        const val TOUCHING = 1e-5
    }
}

/** Picture axes: x east, y up, z north. */
data class CameraPose(
    val x: Float,
    val y: Float,
    val z: Float,
    val vx: Float,
    val vy: Float,
    val vz: Float,
    val yawDeg: Float,
    val yawRateDeg: Float,
    val pitchDeg: Float,
    val rollDeg: Float,
    val floor: Float,
)
