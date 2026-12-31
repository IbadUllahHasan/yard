package yard.drone.app.ui

import kotlin.math.exp
import kotlin.math.hypot

/**
 * How far the wind has carried the ripples on the water. It adds up a little with every picture, so a gust
 * makes them faster and never moves them all at once. The numbers go to water.mat.
 */
internal class WaterDrift {
    private var east = 0.0
    private var south = 0.0
    private var knows = false
    private val come = DoubleArray(6)

    /** How stirred up the water is. Waves take a moment to rise and to lie down. */
    val blow: Float get() = hypot(east, south).toFloat()

    /** Three sizes of ripples, east and south for each, in ripples. */
    fun offset(i: Int): Float = come[i].toFloat()

    /** [windEast] and [windSouth] are where the wind pushes, 1 for 10 m/s. */
    fun step(seconds: Float, windEast: Float, windSouth: Float) {
        val follow = if (knows) 1.0 - exp(-seconds / LAG_S) else 1.0
        knows = true
        east += (windEast - east) * follow
        south += (windSouth - south) * follow
        for ((i, layer) in LAYERS.withIndex()) {
            val e = (east * 0.6 + layer.east) * layer.speed * layer.perMeter * seconds
            val s = (south * 0.6 + layer.south) * layer.speed * layer.perMeter * seconds
            // Turned the same way as the ripples themselves in water.mat, and back, because the pattern slides under them.
            come[i * 2] = (come[i * 2] - (e * layer.cos + s * layer.sin)).mod(AROUND)
            come[i * 2 + 1] = (come[i * 2 + 1] - (s * layer.cos - e * layer.sin)).mod(AROUND)
        }
    }

    /**
     * [east] and [south] are where these ripples go in calm air. The three cross each other. Longer waves are
     * faster, as on real water: about 1.6 m/s for the longest in calm air and 3 in gusts.
     */
    private class Layer(val perMeter: Double, val speed: Double, val east: Double, val south: Double, val cos: Double, val sin: Double)

    private companion object {
        const val LAG_S = 3.0

        /** After this many ripples the pattern repeats. water.mat knows it too. */
        const val AROUND = 1024.0
        val LAYERS = listOf(
            Layer(0.23, 4.0, 0.35, 0.22, 1.0, 0.0),
            Layer(0.71, 2.4, -0.30, 0.28, 0.8, 0.6),
            Layer(2.3, 1.5, 0.12, -0.40, 0.6, -0.8),
        )
    }
}

/** How far the rain has come. Like the ripples, it adds up, so a gust bends its way and does not move it. */
internal class RainFall(private val box: DoubleArray) {
    private val come = DoubleArray(3)

    fun step(seconds: Float, speed: DoubleArray) {
        for (i in 0..2) come[i] = (come[i] + speed[i] * seconds).mod(box[i])
    }

    /** Where the drops are for a camera at [eye], within one box. */
    fun seenFrom(eye: DoubleArray): FloatArray = FloatArray(3) { (come[it] - eye[it]).mod(box[it]).toFloat() }
}
