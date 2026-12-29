package yard.drone.app.physics

/** How strong the wind is. Calm air never moves the drone. */
enum class Wind(val label: String, private val speed: Double, private val gust: Double) {
    CALM("Calm", 0.0, 0.0),
    BREEZE("Breeze", 4.0, 0.8),
    GUSTY("Gusty", 7.0, 1.6);

    fun applyTo(params: PhysicsParams) {
        params.set(ParamId.WIND_SPEED, speed)
        params.set(ParamId.GUST_SIGMA, gust)
        params.set(ParamId.WIND_DIR, TOWARD_DEG)
    }

    private companion object {
        const val TOWARD_DEG = 60.0
    }
}

/** How quickly the drone follows the sticks. Top speeds do not change. */
enum class StickFeel(val label: String, private val expoShift: Double, private val lagScale: Double) {
    SOFT("Soft", 0.2, 1.5),
    STANDARD("Standard", 0.0, 1.0),
    QUICK("Quick", -0.15, 0.6);

    /** Adjusts a freshly loaded preset. */
    fun applyTo(params: PhysicsParams) {
        params.set(ParamId.EXPO, params.get(ParamId.EXPO) + expoShift)
        params.set(ParamId.TAU_CMD, params.get(ParamId.TAU_CMD) * lagScale)
        params.set(ParamId.TAU_YAW, params.get(ParamId.TAU_YAW) * lagScale)
    }
}
