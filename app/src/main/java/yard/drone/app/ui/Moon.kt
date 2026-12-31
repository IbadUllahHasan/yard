package yard.drone.app.ui

import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** How far from the camera the moon hangs, in meters: behind every hill, and still within [ScenePainter.FAR]. */
private const val AWAY = 2_300f

/** How much of the view it takes from its middle to its rim. Twelve times the real one, as a moon near the horizon feels. */
private const val DEGREES = 3.1f
private const val RINGS = 14
private const val SIDES = 64

/** The dark plains that the eye knows: how far right and up on the disc, how large, and how dark. */
private val SEAS = listOf(
    floatArrayOf(-0.38f, 0.42f, 0.30f, 0.9f), floatArrayOf(0.20f, 0.38f, 0.19f, 0.9f), floatArrayOf(0.40f, 0.10f, 0.22f, 0.9f),
    floatArrayOf(0.70f, 0.24f, 0.11f, 0.9f), floatArrayOf(0.62f, -0.16f, 0.15f, 0.6f), floatArrayOf(-0.58f, 0.02f, 0.30f, 0.75f),
    floatArrayOf(-0.22f, -0.32f, 0.20f, 0.6f), floatArrayOf(-0.52f, -0.42f, 0.13f, 0.6f), floatArrayOf(0.06f, 0.74f, 0.12f, 0.45f),
    floatArrayOf(-0.10f, 0.12f, 0.16f, 0.4f),
)

/** The full moon as light, seen from the middle of the scene. [toward] is as in [Air.moon]. */
internal fun moonFaces(toward: FloatArray): List<WorldFace> {
    // Faces are in the map's axes, whose z is the other way around.
    val ahead = Vec3(toward[0], toward[1], -toward[2])
    val flat = hypot(ahead.x, ahead.z)
    val right = Vec3(ahead.z / flat, 0f, -ahead.x / flat)
    val up = Vec3(-ahead.x * ahead.y / flat, flat, -ahead.z * ahead.y / flat)
    val radius = AWAY * sin(DEGREES * PI.toFloat() / 180f)
    fun at(x: Float, y: Float) = Vec3(
        ahead.x * AWAY + (right.x * x + up.x * y) * radius, ahead.y * AWAY + up.y * y * radius, ahead.z * AWAY + (right.z * x + up.z * y) * radius,
    )
    fun shine(x: Float, y: Float): Color {
        val dark = SEAS.sumOf { (sx, sy, size, depth) ->
            val far = ((x - sx) * (x - sx) + (y - sy) * (y - sy)) / (size * size)
            (depth * exp(-far * far)).toDouble()
        }.toFloat().coerceAtMost(1f)
        // The bright crater low on the disc, with its rays.
        val crater = 0.10f * exp(-hypot(x + 0.10f, y + 0.70f) / 0.10f)
        val rim = 1f - 0.10f * (1f - sqrt((1f - x * x - y * y).coerceAtLeast(0f)))
        val light = (0.97f - 0.27f * dark + crater) * rim
        return Color(light.coerceAtMost(1f), (light * 0.985f).coerceAtMost(1f), (light * 0.94f).coerceAtMost(1f))
    }
    val normal = Vec3(-ahead.x, -ahead.y, -ahead.z)
    // The last ring fades out, so that the rim is smooth in every picture.
    fun corner(ring: Int, side: Int): Pair<Vec3, Color> {
        val r = if (ring > RINGS) 1.02f else ring / RINGS.toFloat()
        val a = 2f * PI.toFloat() * (side % SIDES) / SIDES
        val x = r * cos(a)
        val y = r * sin(a)
        return at(x, y) to if (ring > RINGS) Color.Black else shine(x, y)
    }
    return (0..RINGS).flatMap { ring ->
        List(SIDES) { side ->
            val corners = if (ring == 0) listOf(corner(0, 0), corner(1, side), corner(1, side + 1))
            else listOf(corner(ring, side), corner(ring + 1, side), corner(ring + 1, side + 1), corner(ring, side + 1))
            WorldFace(corners.map { it.first }, normal, Color.White, colors = corners.map { it.second })
        }
    }
}
