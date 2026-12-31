package yard.drone.app.physics

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** What was hit. [label] finishes "You hit ...". */
enum class ObstacleKind(val label: String) {
    HOUSE("a house"),
    BUILDING("a building"),
    TREE("a tree"),
    POLE("a pole"),
    FENCE("a fence"),
    STREET_LIGHT("a street light"),
    BENCH("a bench"),
    CAR("a car"),
    BUS("a bus"),
    HEDGE("a hedge"),
    POWER_LINE("a power line"),
    PLAYGROUND("the playground"),
    ROCK("a rock"),
    BRIDGE("the bridge"),
    JETTY("the jetty"),
    BOAT("a boat"),
    CRANE("the crane"),
    LIGHTHOUSE("the lighthouse"),
    WATER("the water"),
    GROUND("the ground"),
}

/** The footprint and height an obstacle fits inside. East, north, up, in meters. */
data class Extent(
    val minEast: Double,
    val maxEast: Double,
    val minNorth: Double,
    val maxNorth: Double,
    val minUp: Double,
    val maxUp: Double,
) {
    /** Level distance from a point to the footprint. Zero when the point is above or below it. */
    fun levelDistance(east: Double, north: Double): Double =
        hypot(gap(east, minEast, maxEast), gap(north, minNorth, maxNorth))
}

/** A solid the drone cannot fly through, in the simulator's east, north, up. */
sealed class Obstacle {
    abstract val kind: ObstacleKind
    abstract val extent: Extent

    /** Distance from a point to the surface. Zero inside. */
    abstract fun distance(east: Double, north: Double, up: Double): Double

    data class Block(override val kind: ObstacleKind, override val extent: Extent) : Obstacle() {
        /** The drone can stand on the top of it. A fence or a cable is too thin for that. */
        val landable: Boolean = extent.maxEast - extent.minEast >= STANDING_ROOM &&
            extent.maxNorth - extent.minNorth >= STANDING_ROOM

        fun isUnder(east: Double, north: Double): Boolean =
            east in extent.minEast..extent.maxEast && north in extent.minNorth..extent.maxNorth

        override fun distance(east: Double, north: Double, up: Double): Double =
            hypot(extent.levelDistance(east, north), gap(up, extent.minUp, extent.maxUp))
    }

    data class Ball(
        override val kind: ObstacleKind,
        val east: Double,
        val north: Double,
        val up: Double,
        val radius: Double,
    ) : Obstacle() {
        override val extent = Extent(
            east - radius, east + radius, north - radius, north + radius, up - radius, up + radius,
        )

        override fun distance(east: Double, north: Double, up: Double): Double {
            val de = east - this.east
            val dn = north - this.north
            val du = up - this.up
            return max(0.0, sqrt(de * de + dn * dn + du * du) - radius)
        }
    }

    /**
     * A roof with two slopes. The eaves are two edges of [extent] at its lowest height, and the ridge
     * runs along the middle at its highest: east to west, or north to south with [ridgeNorth].
     */
    data class Gable(
        override val kind: ObstacleKind,
        override val extent: Extent,
        val ridgeNorth: Boolean = false,
    ) : Obstacle() {
        override fun distance(east: Double, north: Double, up: Double): Double {
            val height = up - extent.minUp
            val rise = extent.maxUp - extent.minUp
            // Both slopes are alike, so fold the point onto one side of the ridge.
            return if (ridgeNorth) {
                val half = (extent.maxEast - extent.minEast) / 2.0
                hypot(
                    gap(north, extent.minNorth, extent.maxNorth),
                    slopeDistance(abs(east - (extent.minEast + half)), height, half, rise),
                )
            } else {
                val half = (extent.maxNorth - extent.minNorth) / 2.0
                hypot(
                    gap(east, extent.minEast, extent.maxEast),
                    slopeDistance(abs(north - (extent.minNorth + half)), height, half, rise),
                )
            }
        }
    }

    /** A box that stands on the ground and points somewhere, such as a car on its way. [headingDeg] is a compass direction. */
    data class Turned(
        override val kind: ObstacleKind,
        val east: Double,
        val north: Double,
        val headingDeg: Double,
        val halfLength: Double,
        val halfWidth: Double,
        val base: Double,
        val top: Double,
    ) : Obstacle() {
        private val sin = sin(Math.toRadians(headingDeg))
        private val cos = cos(Math.toRadians(headingDeg))
        override val extent: Extent
            get() {
                val reach = hypot(halfLength, halfWidth)
                return Extent(east - reach, east + reach, north - reach, north + reach, base, top)
            }

        override fun distance(east: Double, north: Double, up: Double): Double {
            val de = east - this.east
            val dn = north - this.north
            val along = max(0.0, abs(de * sin + dn * cos) - halfLength)
            val across = max(0.0, abs(de * cos - dn * sin) - halfWidth)
            return hypot(hypot(along, across), gap(up, base, top))
        }
    }

    /** An upright round tower or post. */
    data class Pillar(
        override val kind: ObstacleKind,
        val east: Double,
        val north: Double,
        val base: Double,
        val top: Double,
        val radius: Double,
    ) : Obstacle() {
        override val extent = Extent(east - radius, east + radius, north - radius, north + radius, base, top)

        override fun distance(east: Double, north: Double, up: Double): Double =
            hypot(max(0.0, hypot(east - this.east, north - this.north) - radius), gap(up, base, top))
    }

    /** Stands on a circle at [base] and comes to a point at [top]. */
    data class Cone(
        override val kind: ObstacleKind,
        val east: Double,
        val north: Double,
        val base: Double,
        val top: Double,
        val radius: Double,
    ) : Obstacle() {
        override val extent = Extent(east - radius, east + radius, north - radius, north + radius, base, top)

        override fun distance(east: Double, north: Double, up: Double): Double =
            slopeDistance(hypot(east - this.east, north - this.north), up - base, radius, top - base)
    }
}

/**
 * Distance to a slope that falls from [rise] in the middle to zero at [half] meters [across],
 * with everything under it solid. Zero inside.
 */
private fun slopeDistance(across: Double, height: Double, half: Double, rise: Double): Double {
    if (height >= 0.0 && across * rise + height * half <= half * rise) return 0.0
    val t = (((half - across) * half + height * rise) / (half * half + rise * rise)).coerceIn(0.0, 1.0)
    val toSlope = hypot(across - half * (1.0 - t), height - rise * t)
    val toFloor = hypot(gap(across, 0.0, half), height)
    return min(toSlope, toFloor)
}

private fun gap(value: Double, low: Double, high: Double): Double = when {
    value < low -> low - value
    value > high -> value - high
    else -> 0.0
}

private const val STANDING_ROOM = 0.8

/** From the middle of the drone to a prop tip. */
fun PhysicsParams.bodyRadius(): Double =
    (get(ParamId.DIAGONAL_MM) + get(ParamId.PROP_DIAM_MM)) / 2.0 / 1000.0
