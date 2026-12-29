package yard.drone.app.physics

data class ParamSpec(
    val id: ParamId,
    val key: String,
    val label: String,
    val unit: String,
    val min: Double,
    val max: Double,
    val defaults: DoubleArray,
    val provenance: Provenance,
    val integer: Boolean = false,
)

object ParamCatalog {
    val all: List<ParamSpec> = listOf(
        p(ParamId.VMAX, "vmax", "Max horizontal speed", "m/s", 0.0, 30.0, d(16.0, 10.0, 6.0, Double.NaN), Provenance.DJI_SPEC),
        p(ParamId.ASCENT, "ascent", "Max ascent", "m/s", 0.0, 12.0, d(5.0, 3.0, 2.0, 3.0), Provenance.DJI_SPEC),
        p(ParamId.DESCENT, "descent", "Max descent", "m/s", 0.0, 10.0, d(3.5, 3.0, 1.5, 3.0), Provenance.DJI_SPEC),
        p(ParamId.TILT_DEG, "tilt", "Max tilt", "deg", 1.0, 60.0, d(40.0, 25.0, 25.0, 25.0), Provenance.DJI_SPEC),
        p(ParamId.YAW_RATE, "yaw_rate", "Max yaw rate", "deg/s", 0.0, 250.0, d(130.0, 60.0, 30.0, 60.0), Provenance.DJI_SPEC),
        p(ParamId.DEADZONE_PR, "deadzone_pr", "Deadzone pitch/roll", "%", 0.0, 30.0, d(3.0, 3.0, 3.0, 3.0), Provenance.FORUM),
        p(ParamId.DEADZONE_YT, "deadzone_yt", "Deadzone yaw/throttle", "%", 0.0, 30.0, d(4.6, 4.6, 4.6, 4.6), Provenance.FORUM),
        p(ParamId.EXPO, "expo", "Stick expo", "", 0.0, 1.0, d(0.20, 0.30, 0.50, 0.30), Provenance.ASSUMED),
        p(ParamId.INPUT_DELAY, "delay", "Input delay", "s", 0.0, 0.2, d(0.040, 0.040, 0.040, 0.040), Provenance.ASSUMED),
        p(ParamId.TAU_CMD, "tau_cmd", "Command lag", "s", 0.02, 3.0, d(0.10, 0.30, 0.70, 0.15), Provenance.ASSUMED),
        p(ParamId.KV, "kv", "Velocity gain", "1/s", 0.0, 10.0, d(3.0, 1.8, 1.0, Double.NaN), Provenance.ASSUMED),
        p(ParamId.TAU_ATT, "tau_att", "Attitude lag", "s", 0.02, 2.0, d(0.10, 0.15, 0.25, 0.15), Provenance.ASSUMED),
        p(ParamId.TAU_VZ, "tau_vz", "Vertical lag", "s", 0.02, 3.0, d(0.30, 0.45, 0.80, 0.45), Provenance.ASSUMED),
        p(ParamId.TAU_YAW, "tau_yaw", "Yaw lag", "s", 0.02, 2.0, d(0.12, 0.20, 0.35, 0.20), Provenance.ASSUMED),
        p(ParamId.AZ_UP, "az_up", "Climb accel", "m/s²", 0.0, 20.0, d(8.0, 4.0, 2.0, 4.0), Provenance.ASSUMED),
        p(ParamId.AZ_DOWN, "az_down", "Descent accel", "m/s²", 0.0, 20.0, d(6.0, 3.0, 1.5, 3.0), Provenance.ASSUMED),
        p(ParamId.KD, "kd", "Linear drag", "1/s", 0.0, 2.0, same(0.40), Provenance.DERIVED),
        p(ParamId.KQ, "kq", "Quadratic drag", "1/m", 0.0, 0.2, same(0.0), Provenance.ASSUMED),
        p(ParamId.POS_SOURCE, "pos_source", "Position source", "", 0.0, 3.0, same(0.0), Provenance.ASSUMED, integer = true),
        p(ParamId.SURFACE_OK, "surface_ok", "Vision surface", "", 0.0, 1.0, same(1.0), Provenance.ASSUMED, integer = true),
        p(ParamId.GPS_LOCK, "gps_lock", "GPS lock", "", 0.0, 1.0, same(1.0), Provenance.ASSUMED, integer = true),
        p(ParamId.KP_POS, "kp_pos", "Position hold gain", "1/s", 0.0, 5.0, same(1.0), Provenance.ASSUMED),
        p(ParamId.KP_ALT, "kp_alt", "Altitude hold gain", "1/s", 0.0, 5.0, same(1.5), Provenance.ASSUMED),
        p(ParamId.TAU_WIND, "tau_wind", "Wind correction lag", "s", 0.05, 5.0, same(0.5), Provenance.ASSUMED),
        p(ParamId.HOLD_SPEED, "hold_speed", "Hold engages below", "m/s", 0.0, 3.0, same(0.5), Provenance.ASSUMED),
        p(ParamId.HOLD_VMAX, "hold_vmax", "Hold speed clamp", "m/s", 0.1, 5.0, same(1.5), Provenance.ASSUMED),
        p(ParamId.ALT_VMAX, "alt_vmax", "Altitude correction clamp", "m/s", 0.1, 5.0, same(1.0), Provenance.ASSUMED),
        p(ParamId.WIND_SPEED, "wind", "Steady wind", "m/s", 0.0, 20.0, same(0.0), Provenance.ASSUMED),
        p(ParamId.WIND_DIR, "wind_dir", "Wind blows toward", "deg", 0.0, 360.0, same(0.0), Provenance.ASSUMED),
        p(ParamId.GUST_SIGMA, "gust_sigma", "Gust intensity", "m/s", 0.0, 8.0, same(0.0), Provenance.ASSUMED),
        p(ParamId.GUST_TAU, "gust_tau", "Gust time constant", "s", 0.2, 20.0, same(3.0), Provenance.ASSUMED),
        p(ParamId.WIND_TILT_ON, "wind_tilt_on", "Extra tilt from this wind", "m/s", 0.0, 20.0, same(5.0), Provenance.ASSUMED),
        p(ParamId.WIND_TILT_DEG, "wind_tilt", "Tilt cap in that wind", "deg", 1.0, 60.0, same(40.0), Provenance.ASSUMED),
        p(ParamId.DIAGONAL_MM, "diagonal", "Diagonal", "mm", 50.0, 400.0, same(213.0), Provenance.DJI_SPEC),
        p(ParamId.PROP_DIAM_MM, "prop_d", "Prop diameter", "mm", 20.0, 300.0, same(119.4), Provenance.DJI_SPEC),
        p(ParamId.HOVER_RPM, "hover_rpm", "Hover rotor speed", "rpm", 1000.0, 20000.0, same(9640.0), Provenance.DERIVED),
        p(ParamId.MAX_RPM, "max_rpm", "Max rotor speed", "rpm", 1000.0, 30000.0, same(15000.0), Provenance.DERIVED),
        p(ParamId.MAX_TW, "max_tw", "Max thrust / weight", "", 1.0, 4.0, same(2.42), Provenance.DERIVED),
    )

    private val byId: Array<ParamSpec> = Array(ParamId.entries.size) { index ->
        all.first { it.id.ordinal == index }
    }

    init {
        check(all.size == ParamId.entries.size)
        check(all.map { it.id }.toSet().size == all.size)
    }

    fun spec(id: ParamId): ParamSpec = byId[id.ordinal]
}

class PhysicsParams(mode: PhysicsMode = PhysicsMode.NORMAL) {
    var mode: PhysicsMode = mode
        private set

    private val values: DoubleArray = DoubleArray(ParamId.entries.size)

    init {
        load(mode)
    }

    fun load(mode: PhysicsMode) {
        this.mode = mode
        for (spec in ParamCatalog.all) {
            values[spec.id.ordinal] = spec.defaults[mode.ordinal]
        }
    }

    fun get(id: ParamId): Double = values[id.ordinal]

    fun set(id: ParamId, raw: Double) {
        if (raw.isNaN()) return
        val spec = ParamCatalog.spec(id)
        var v = raw.coerceIn(spec.min, spec.max)
        if (spec.integer) v = kotlin.math.round(v)
        values[id.ordinal] = v
    }
}

object Presets {
    fun of(mode: PhysicsMode): PhysicsParams = PhysicsParams(mode)
}

private fun p(
    id: ParamId,
    key: String,
    label: String,
    unit: String,
    min: Double,
    max: Double,
    defaults: DoubleArray,
    provenance: Provenance,
    integer: Boolean = false,
) = ParamSpec(id, key, label, unit, min, max, defaults, provenance, integer)

private fun d(sport: Double, normal: Double, cine: Double, atti: Double) =
    doubleArrayOf(sport, normal, cine, atti)

private fun same(value: Double) = doubleArrayOf(value, value, value, value)

const val G: Double = 9.80665
