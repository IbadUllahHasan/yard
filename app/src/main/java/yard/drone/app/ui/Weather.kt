package yard.drone.app.ui

/** What falls from the sky or hangs in the air. The wind has a setting of its own. */
internal enum class Weather(val label: String) {
    CLEAR("Clear"),
    RAIN("Rain"),
    FOG("Fog"),
}

/** The light and the air of a time of day in some weather. See [Daylight] for the units. */
internal class Air(
    val sun: FloatArray,
    val sunColor: FloatArray,
    val sunLux: Float,
    /** Degrees across. */
    val sunRadius: Float,
    val skyLux: Float,
    val ambient: FloatArray,
    val zenith: FloatArray,
    val horizon: FloatArray,
    val farHorizon: FloatArray,
    val cloud: FloatArray,
    val farCloud: FloatArray,
    val glow: FloatArray,
    /** How much of the sky is under cloud beyond the few of a clear day, 0 to 1. */
    val overcast: Float,
    val stars: Boolean,
    val lamps: Float,
    val bloom: Float,
    /** How quickly things fade into the haze, how far that goes, and from how many meters on. */
    val haze: Float,
    val hazeMost: Float,
    val hazeFrom: Float,
    val rain: Boolean,
    /** Toward the moon, where there is one to see. */
    val moon: FloatArray? = null,
) {
    /** Toward the brightest spot of the sky. */
    val bright: FloatArray get() = moon ?: sun

    val isDark: Boolean get() = lamps > 0.4f
}

internal fun airOf(light: Daylight, weather: Weather): Air {
    val gray = when (weather) {
        Weather.CLEAR -> 0f
        Weather.RAIN -> 0.85f
        Weather.FOG -> 0.95f
    }
    val dim = when (weather) {
        Weather.CLEAR -> 1f
        Weather.RAIN -> 0.62f
        Weather.FOG -> 0.86f
    }

    /** Clouds take the color out of the light, and some of the light. */
    fun dull(color: FloatArray, share: Float = gray): FloatArray {
        val flat = (color[0] + color[1] + color[2]) / 3f
        return FloatArray(3) { (color[it] + (flat * GRAY[it] - color[it]) * share) * dim }
    }
    val horizon = dull(light.horizon)
    val farHorizon = dull(light.farHorizon)
    val under = FloatArray(3) { (horizon[it] + farHorizon[it]) / 2f }
    return Air(
        sun = light.sun,
        sunColor = light.sunColor,
        sunLux = light.sunLux * when (weather) {
            Weather.CLEAR -> 1f
            Weather.RAIN -> 0.10f
            Weather.FOG -> 0.18f
        },
        sunRadius = when (light) {
            Daylight.DAY -> 0.6f
            Daylight.SUNSET -> 1.1f
            Daylight.NIGHT -> 0.9f
        },
        skyLux = light.skyLux,
        // Without a sun, what light there is comes from the whole sky.
        ambient = if (weather == Weather.CLEAR) light.ambient else FloatArray(12) { i ->
            val band = dull(light.ambient.copyOfRange(i / 3 * 3, i / 3 * 3 + 3), 0.8f)
            when (i / 3) {
                0 -> band[i % 3] * 1.45f
                1 -> band[i % 3] * 1.8f
                else -> 0f
            }
        },
        zenith = if (weather == Weather.CLEAR) light.zenith else FloatArray(3) { under[it] * if (weather == Weather.RAIN) 0.62f else 0.92f },
        horizon = horizon,
        farHorizon = farHorizon,
        cloud = dull(light.cloud),
        farCloud = dull(light.farCloud),
        glow = if (weather == Weather.CLEAR) light.glow else FloatArray(3) { light.glow[it] * 0.25f },
        overcast = if (weather == Weather.RAIN) 0.8f else 0f,
        stars = light == Daylight.NIGHT && weather == Weather.CLEAR,
        // On a dark day the lights go on early.
        lamps = if (weather == Weather.CLEAR) light.lamps else maxOf(light.lamps, 0.22f),
        bloom = light.bloom + if (weather == Weather.CLEAR) 0f else 0.05f,
        haze = when (weather) {
            Weather.CLEAR -> 0.0011f
            Weather.RAIN -> 0.0034f
            Weather.FOG -> 0.0125f
        },
        hazeMost = when (weather) {
            Weather.CLEAR -> 0.85f
            Weather.RAIN -> 0.94f
            Weather.FOG -> 1f
        },
        hazeFrom = if (weather == Weather.FOG) 6f else 60f,
        rain = weather == Weather.RAIN,
        moon = MOON.takeIf { light == Daylight.NIGHT && weather == Weather.CLEAR },
    )
}

/** Rain clouds are a little blue. */
private val GRAY = floatArrayOf(0.97f, 1f, 1.04f)
