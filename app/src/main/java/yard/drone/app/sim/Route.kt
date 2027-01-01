package yard.drone.app.sim

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Somewhere along a [Route]. */
data class OnRoute(val x: Float, val z: Float, val yawDeg: Float)

/**
 * A closed way that something goes around again and again. Where it is depends on nothing but the time, so two
 * that start apart on the same route never meet, and every flight finds the same traffic.
 */
class Route private constructor(private val x: FloatArray, private val z: FloatArray, private val yaw: FloatArray, val seconds: Float) {
    fun at(time: Float): OnRoute {
        val turn = (time / seconds).let { it - floor(it) } * x.size
        val i = turn.toInt().coerceIn(0, x.size - 1)
        val next = (i + 1) % x.size
        val t = turn - i
        val swing = ((yaw[next] - yaw[i] + 540f).mod(360f)) - 180f
        return OnRoute(x[i] + (x[next] - x[i]) * t, z[i] + (z[next] - z[i]) * t, (yaw[i] + swing * t).mod(360f))
    }

    /** Whether it comes within [meters] of a spot. */
    fun passes(atX: Float, atZ: Float, meters: Float): Boolean = x.indices.any { hypot(x[it] - atX, z[it] - atZ) < meters }

    companion object {
        /** Seconds between two known places. */
        private const val STEP = 0.1f

        /** Meters between two spots while the route is worked out. */
        private const val GRAIN = 0.25f

        /**
         * Through [corners], in order and back to the first, each rounded off with [radius]. It goes at [speed], and
         * slows down to [turnSpeed] for the corners, gaining and losing [pull] meters per second each second.
         */
        fun loop(corners: List<Pair<Float, Float>>, radius: Float, speed: Float, turnSpeed: Float = speed, pull: Float = 2.2f): Route {
            val xs = ArrayList<Float>()
            val zs = ArrayList<Float>()
            val slow = ArrayList<Boolean>()
            fun line(x0: Float, z0: Float, x1: Float, z1: Float) {
                val length = hypot(x1 - x0, z1 - z0)
                val parts = (length / GRAIN).toInt()
                for (i in 0 until parts) {
                    xs += x0 + (x1 - x0) * i / parts
                    zs += z0 + (z1 - z0) * i / parts
                    slow += false
                }
            }
            class Bend(val inX: Float, val inZ: Float, val outX: Float, val outZ: Float, val spots: List<Pair<Float, Float>>)
            val bends = corners.indices.map { i ->
                val (cx, cz) = corners[i]
                val (px, pz) = corners[(i + corners.size - 1) % corners.size]
                val (nx, nz) = corners[(i + 1) % corners.size]
                val back = hypot(px - cx, pz - cz)
                val on = hypot(nx - cx, nz - cz)
                val ax = (px - cx) / back
                val az = (pz - cz) / back
                val bx = (nx - cx) / on
                val bz = (nz - cz) / on
                val half = acos((ax * bx + az * bz).coerceIn(-1f, 1f)) / 2f
                val cut = min(radius / tan(half), min(back, on) * 0.49f)
                val r = cut * tan(half)
                val toMiddle = r / sin(half)
                val mx = ax + bx
                val mz = az + bz
                val m = hypot(mx, mz).coerceAtLeast(1e-4f)
                val ox = cx + mx / m * toMiddle
                val oz = cz + mz / m * toMiddle
                val from = atan2(cz + az * cut - oz, cx + ax * cut - ox)
                val to = atan2(cz + bz * cut - oz, cx + bx * cut - ox)
                val sweep = (to - from + 3f * PI.toFloat()).mod(2f * PI.toFloat()) - PI.toFloat()
                val parts = (r * kotlin.math.abs(sweep) / GRAIN).toInt().coerceAtLeast(1)
                Bend(
                    cx + ax * cut, cz + az * cut, cx + bx * cut, cz + bz * cut,
                    List(parts) { k -> (ox + r * cos(from + sweep * k / parts)) to (oz + r * sin(from + sweep * k / parts)) },
                )
            }
            for ((i, bend) in bends.withIndex()) {
                for ((x, z) in bend.spots) {
                    xs += x
                    zs += z
                    slow += true
                }
                val next = bends[(i + 1) % bends.size]
                line(bend.outX, bend.outZ, next.inX, next.inZ)
            }
            return timed(xs, zs, slow, speed, turnSpeed, pull)
        }

        private fun timed(xs: List<Float>, zs: List<Float>, slow: List<Boolean>, speed: Float, turnSpeed: Float, pull: Float): Route {
            val n = xs.size
            val gap = FloatArray(n) { hypot(xs[(it + 1) % n] - xs[it], zs[(it + 1) % n] - zs[it]) }
            val v = FloatArray(n) { if (slow[it]) turnSpeed else speed }
            // Twice around each way, because the start has to fit the end.
            for (k in 0 until 2 * n) {
                val i = k % n
                val next = (i + 1) % n
                v[next] = min(v[next], sqrt(v[i] * v[i] + 2f * pull * gap[i]))
            }
            for (k in 2 * n - 1 downTo 0) {
                val i = k % n
                val next = (i + 1) % n
                v[i] = min(v[i], sqrt(v[next] * v[next] + 2f * pull * gap[i]))
            }
            val at = FloatArray(n + 1)
            for (i in 0 until n) at[i + 1] = at[i] + 2f * gap[i] / (v[i] + v[(i + 1) % n])
            val total = at[n]
            val steps = (total / STEP).roundToInt().coerceAtLeast(2)
            val x = FloatArray(steps)
            val z = FloatArray(steps)
            val yaw = FloatArray(steps)
            var i = 0
            for (s in 0 until steps) {
                val time = total * s / steps
                while (at[i + 1] <= time) i++
                val next = (i + 1) % n
                val t = (time - at[i]) / (at[i + 1] - at[i]).coerceAtLeast(1e-6f)
                x[s] = xs[i] + (xs[next] - xs[i]) * t
                z[s] = zs[i] + (zs[next] - zs[i]) * t
                yaw[s] = Math.toDegrees(atan2((xs[next] - xs[i]).toDouble(), (zs[next] - zs[i]).toDouble())).toFloat()
            }
            return Route(x, z, yaw, total)
        }

        /**
         * The corners around a stretch of blocks as the traffic on its side of the street drives, which is to the
         * right. [clockwise] seen from above, or the other way.
         */
        fun around(x0: Float, z0: Float, x1: Float, z1: Float, clockwise: Boolean = true): List<Pair<Float, Float>> {
            val corners = listOf(x0 to z0, x0 to z1, x1 to z1, x1 to z0)
            return if (clockwise) corners else corners.reversed()
        }
    }
}
