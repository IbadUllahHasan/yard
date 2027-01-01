package yard.drone.app.ui

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.stream.IntStream
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The six inside faces of a box around the scene, as the graphics chip takes them. */
internal object Sky {
    /** How finely the sky is cut up for the stars. Each is about one dot of the picture. */
    private const val STARS = 230f

    /**
     * The sky with its clouds. Below eye level it stays haze, because from high up that shows
     * between the hills and the horizon.
     */
    fun picture(size: Int, light: Air): ByteBuffer {
        val toSun = AroundSun(light)
        return box(size) { x, y, z, out -> above(light, toSun, x, y, z, out) }
    }

    /** Which way the sun or the moon is, and which way it is along the ground. */
    private class AroundSun(light: Air) {
        val x = light.bright[0]
        val y = light.bright[1]
        val z = light.bright[2]
        private val flat = sqrt(x * x + z * z).coerceAtLeast(1e-4f)
        val alongX = x / flat
        val alongZ = z / flat
    }

    private fun above(light: Air, sun: AroundSun, x: Float, y: Float, z: Float, out: FloatArray) {
        val flat = sqrt(x * x + z * z).coerceAtLeast(1e-4f)
        // 1 on the side of the sun, 0 across from it.
        val side = 0.5f + 0.5f * (x * sun.alongX + z * sun.alongZ) / flat
        val near = side * side
        val up = y.coerceIn(0f, 1f).pow(0.55f)
        val at = (x * sun.x + y * sun.y + z * sun.z).coerceIn(0f, 1f)
        val wide = at * at * at * at * at * at
        val narrow = if (at < 0.8f) 0f else at.pow(60f)
        // The moon outshines what is close to it: few clouds, no stars, and a ring of light around where its disc goes.
        val moonlit = if (light.moon == null || at < 0.9f) 0f else at.pow(320f) * smooth(0.99925f, 0.9986f, at)
        val cover = clouds(x, y, z, light.overcast) * (1f - 0.75f * smooth(0.95f, 0.995f, at) * if (light.moon == null) 0f else 1f)
        val star = if (light.stars) star(x, y, z) * (1f - cover) * (1f - smooth(0.99f, 0.995f, at)) else 0f
        for (i in 0..2) {
            val horizon = light.farHorizon[i] + (light.horizon[i] - light.farHorizon[i]) * near
            val shine = light.glow[i] * (0.55f * wide + 0.9f * narrow + 1.6f * moonlit)
            val air = horizon + (light.zenith[i] - horizon) * up + shine
            // Thin cloud lets the sun through, thick cloud is darker underneath.
            val cloud = light.farCloud[i] + (light.cloud[i] - light.farCloud[i]) * near - 0.10f * cover * (1f - light.sun[1]) + shine * 0.7f
            out[i] = air + (cloud - air) * cover + star
        }
    }

    /** Most spots of the sky have none. Close to the horizon they drown in the haze. */
    private fun star(x: Float, y: Float, z: Float): Float {
        if (y < 0.06f) return 0f
        val a = floor(x * STARS).toInt()
        val b = floor(y * STARS).toInt() * 7919 + floor(z * STARS).toInt()
        val dice = hash(a, b)
        if (dice < 0.9975f) return 0f
        return (0.25f + 0.75f * hash(b, a)) * smooth(0.06f, 0.35f, y)
    }

    private fun clouds(x: Float, y: Float, z: Float, overcast: Float): Float {
        if (y < 0.03f) return 0f
        // A flat layer of cloud overhead, seen from below.
        val u = x / (y + 0.12f) * 1.5f + 11.3f
        val v = z / (y + 0.12f) * 1.5f + 4.7f
        var sum = 0f
        var weight = 0.5f
        var scale = 1f
        repeat(5) {
            sum += weight * noise(u * scale, v * scale)
            weight *= 0.5f
            scale *= 2.07f
        }
        return smooth(0.5f - 0.42f * overcast, 0.74f - 0.2f * overcast, sum) * smooth(0.03f, 0.2f, y) * 0.92f
    }

    /** The six sides are worked out at the same time, because the pilot waits for them. */
    private inline fun box(size: Int, crossinline color: (Float, Float, Float, FloatArray) -> Unit): ByteBuffer {
        val pixels = ByteBuffer.allocateDirect(size * size * 4 * 6).order(ByteOrder.nativeOrder())
        IntStream.range(0, 6).parallel().forEach { face ->
            val out = FloatArray(3)
            var at = face * size * size * 4
            for (row in 0 until size) {
                val t = 2f * (row + 0.5f) / size - 1f
                for (column in 0 until size) {
                    val s = 2f * (column + 0.5f) / size - 1f
                    val x = when (face) { 0 -> 1f; 1 -> -1f; 5 -> -s; else -> s }
                    val y = when (face) { 2 -> 1f; 3 -> -1f; else -> -t }
                    val z = when (face) { 0 -> -s; 1 -> s; 2 -> t; 3 -> -t; 4 -> 1f; else -> -1f }
                    val len = sqrt(x * x + y * y + z * z)
                    color(x / len, y / len, z / len, out)
                    for (i in 0..2) pixels.put(at++, (out[i] * 255f).roundToInt().coerceIn(0, 255).toByte())
                    pixels.put(at++, -1)
                }
            }
        }
        return pixels
    }

    private fun smooth(low: Float, high: Float, value: Float): Float {
        val t = ((value - low) / (high - low)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun noise(x: Float, y: Float): Float {
        val cx = floor(x)
        val cy = floor(y)
        val fx = smooth(0f, 1f, x - cx)
        val fy = smooth(0f, 1f, y - cy)
        val ix = cx.toInt()
        val iy = cy.toInt()
        val low = hash(ix, iy) + (hash(ix + 1, iy) - hash(ix, iy)) * fx
        val high = hash(ix, iy + 1) + (hash(ix + 1, iy + 1) - hash(ix, iy + 1)) * fx
        return low + (high - low) * fy
    }

    private fun hash(x: Int, y: Int): Float {
        var h = x * 374761393 + y * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
    }
}
