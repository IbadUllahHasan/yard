package yard.drone.app.ui

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The six inside faces of a box around the scene, as the graphics chip takes them. */
internal object Sky {
    /** Where the light comes from is the other way. South-west and high, in the scene's axes. */
    val SUN_WAY = floatArrayOf(0.52f, -0.68f, -0.52f)

    /** The color where the sky meets the hills, which the haze also fades to. */
    val HORIZON = floatArrayOf(0.78f, 0.87f, 0.94f)
    private val ZENITH = floatArrayOf(0.20f, 0.45f, 0.78f)
    private val EARTH = floatArrayOf(0.36f, 0.42f, 0.28f)

    /**
     * The sky with its clouds. Below eye level it stays haze, because from high up that shows
     * between the hills and the horizon.
     */
    fun picture(size: Int): ByteBuffer = box(size) { x, y, z, out ->
        air(y, out)
        val cover = clouds(x, y, z)
        for (i in 0..2) out[i] += (CLOUD[i] - out[i]) * cover
    }

    /** What glass, water and car paint mirror. */
    fun reflection(size: Int): ByteBuffer = box(size) { _, y, _, out ->
        air(y, out)
        val sky = smooth(-0.08f, 0.08f, y)
        for (i in 0..2) out[i] = EARTH[i] + (out[i] - EARTH[i]) * sky
    }

    private val CLOUD = floatArrayOf(1f, 1f, 1f)

    private fun air(y: Float, out: FloatArray) {
        val up = y.coerceIn(0f, 1f).pow(0.55f)
        for (i in 0..2) out[i] = HORIZON[i] + (ZENITH[i] - HORIZON[i]) * up
    }

    private fun clouds(x: Float, y: Float, z: Float): Float {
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
        return smooth(0.5f, 0.74f, sum) * smooth(0.03f, 0.2f, y) * 0.92f
    }

    private inline fun box(size: Int, color: (Float, Float, Float, FloatArray) -> Unit): ByteBuffer {
        val pixels = ByteBuffer.allocateDirect(size * size * 4 * 6).order(ByteOrder.nativeOrder())
        val out = FloatArray(3)
        for (face in 0 until 6) {
            for (row in 0 until size) {
                val t = 2f * (row + 0.5f) / size - 1f
                for (column in 0 until size) {
                    val s = 2f * (column + 0.5f) / size - 1f
                    val x = when (face) { 0 -> 1f; 1 -> -1f; 5 -> -s; else -> s }
                    val y = when (face) { 2 -> 1f; 3 -> -1f; else -> -t }
                    val z = when (face) { 0 -> -s; 1 -> s; 2 -> t; 3 -> -t; 4 -> 1f; else -> -1f }
                    val len = sqrt(x * x + y * y + z * z)
                    color(x / len, y / len, z / len, out)
                    for (i in 0..2) pixels.put((out[i] * 255f).roundToInt().coerceIn(0, 255).toByte())
                    pixels.put(-1)
                }
            }
        }
        pixels.flip()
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
