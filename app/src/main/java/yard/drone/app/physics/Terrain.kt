package yard.drone.app.physics

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

/** The lie of the land. The pad is at height 0 on every map. */
interface Terrain {
    fun height(east: Double, north: Double): Double

    /** The level of the lake or the sea, or null on a map without one. */
    val water: Double? get() = null

    fun isWater(east: Double, north: Double): Boolean = water?.let { height(east, north) < it } ?: false
}

object FlatLand : Terrain {
    override fun height(east: Double, north: Double): Double = 0.0
}

/**
 * Heights on a square grid, with two flat triangles between each four of them. The picture is drawn
 * from the same triangles. Past the edge, the edge carries on.
 */
class HeightField(
    val west: Double,
    val south: Double,
    val cell: Double,
    val columns: Int,
    val rows: Int,
    override val water: Double?,
    heightAt: (Double, Double) -> Double,
) : Terrain {
    private val heights = FloatArray((columns + 1) * (rows + 1)) { i ->
        heightAt(west + i % (columns + 1) * cell, south + i / (columns + 1) * cell).toFloat()
    }

    /** The height of a grid corner. */
    fun corner(column: Int, row: Int): Float =
        heights[row.coerceIn(0, rows) * (columns + 1) + column.coerceIn(0, columns)]

    override fun height(east: Double, north: Double): Double {
        val x = ((east - west) / cell).coerceIn(0.0, columns.toDouble())
        val y = ((north - south) / cell).coerceIn(0.0, rows.toDouble())
        val column = floor(x).toInt().coerceAtMost(columns - 1)
        val row = floor(y).toInt().coerceAtMost(rows - 1)
        val fx = x - column
        val fy = y - row
        val sw = corner(column, row).toDouble()
        val ne = corner(column + 1, row + 1).toDouble()
        // The cut runs from the south-west corner to the north-east one.
        return if (fx >= fy) {
            val se = corner(column + 1, row).toDouble()
            sw + (se - sw) * fx + (ne - se) * fy
        } else {
            val nw = corner(column, row + 1).toDouble()
            sw + (nw - sw) * fy + (ne - nw) * fx
        }
    }
}

/** The highest ground on the straight way to the pad, leaving out the last [near] meters around it. */
fun Terrain.highestOnTheWay(east: Double, north: Double, homeEast: Double, homeNorth: Double, near: Double): Double {
    if (this === FlatLand) return Double.NEGATIVE_INFINITY
    val length = hypot(homeEast - east, homeNorth - north)
    if (length <= near) return Double.NEGATIVE_INFINITY
    var top = Double.NEGATIVE_INFINITY
    val steps = ceil((length - near) / SAMPLE).toInt()
    for (i in 0..steps) {
        val t = i * (length - near) / steps / length
        top = maxOf(top, height(east + (homeEast - east) * t, north + (homeNorth - north) * t))
    }
    return top
}

private const val SAMPLE = 2.5
