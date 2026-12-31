package yard.drone.app.ui

import kotlin.math.cos
import kotlin.math.sin

/**
 * The time of day. Brightness is in lux, as outdoors, except that [ambient] is a share of what the picture
 * shows as white. Colors of the sky are as on the screen, and those of light are not.
 */
internal enum class Daylight(
    val label: String,
    /** Where the sun stands: a compass direction and how high, in degrees. */
    sunFrom: Float,
    sunUp: Float,
    val sunColor: FloatArray,
    val sunLux: Float,
    val skyLux: Float,
    /** Light from the sky: from all sides alike, then more from above, from the south and from the east. */
    val ambient: FloatArray,
    val zenith: FloatArray,
    /** Where the sky meets the hills, on the side of the sun and across from it. */
    val horizon: FloatArray,
    val farHorizon: FloatArray,
    val cloud: FloatArray,
    val farCloud: FloatArray,
    /** The shine in the sky around the sun, wide and narrow. */
    val glow: FloatArray,
    /** The share of the windows with light in them. Street lights are off at 0. */
    val lamps: Float,
    /** How strongly the bright parts of the picture bleed into the rest. */
    val bloom: Float,
) {
    DAY(
        "Day", sunFrom = 225f, sunUp = 43f,
        sunColor = floatArrayOf(1f, 0.95f, 0.86f), sunLux = 95_000f, skyLux = 34_000f,
        ambient = floatArrayOf(
            0.53f, 0.585f, 0.585f,
            0.17f, 0.195f, 0.235f,
            0f, 0f, 0f,
            0f, 0f, 0f,
        ),
        zenith = floatArrayOf(0.20f, 0.45f, 0.78f),
        horizon = floatArrayOf(0.78f, 0.87f, 0.94f), farHorizon = floatArrayOf(0.78f, 0.87f, 0.94f),
        cloud = floatArrayOf(1f, 1f, 1f), farCloud = floatArrayOf(1f, 1f, 1f),
        glow = floatArrayOf(0.10f, 0.08f, 0.04f),
        lamps = 0f, bloom = 0.05f,
    ),
    SUNSET(
        "Sunset", sunFrom = 312f, sunUp = 9f,
        sunColor = floatArrayOf(1f, 0.56f, 0.26f), sunLux = 62_000f, skyLux = 30_000f,
        ambient = floatArrayOf(
            0.46f, 0.40f, 0.44f,
            0.07f, 0.08f, 0.12f,
            -0.08f, -0.035f, 0f,
            -0.10f, -0.045f, 0f,
        ),
        zenith = floatArrayOf(0.17f, 0.27f, 0.50f),
        horizon = floatArrayOf(1f, 0.66f, 0.38f), farHorizon = floatArrayOf(0.66f, 0.55f, 0.66f),
        cloud = floatArrayOf(1f, 0.64f, 0.42f), farCloud = floatArrayOf(0.62f, 0.48f, 0.58f),
        glow = floatArrayOf(0.55f, 0.30f, 0.10f),
        lamps = 0.34f, bloom = 0.14f,
    ),

    /** The "sun" of this one is the moon. It is brighter than a real one, or nobody would find the pad. */
    NIGHT(
        "Night", sunFrom = 150f, sunUp = 46f,
        sunColor = floatArrayOf(0.60f, 0.74f, 1f), sunLux = 6_500f, skyLux = 30_000f,
        ambient = floatArrayOf(
            0.115f, 0.14f, 0.21f,
            0.03f, 0.04f, 0.07f,
            0f, 0f, 0f,
            0f, 0f, 0f,
        ),
        zenith = floatArrayOf(0.035f, 0.055f, 0.13f),
        horizon = floatArrayOf(0.17f, 0.19f, 0.29f), farHorizon = floatArrayOf(0.15f, 0.16f, 0.25f),
        cloud = floatArrayOf(0.20f, 0.23f, 0.33f), farCloud = floatArrayOf(0.13f, 0.15f, 0.23f),
        glow = floatArrayOf(0.10f, 0.13f, 0.20f),
        lamps = 0.42f, bloom = 0.20f,
    );

    /** Toward the sun, in the scene's axes: x east, y up, z south. */
    val sun: FloatArray = run {
        val from = Math.toRadians(sunFrom.toDouble())
        val up = Math.toRadians(sunUp.toDouble())
        floatArrayOf((sin(from) * cos(up)).toFloat(), sin(up).toFloat(), (-cos(from) * cos(up)).toFloat())
    }
}
