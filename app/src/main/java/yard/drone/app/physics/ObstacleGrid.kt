package yard.drone.app.physics

import kotlin.math.floor

/**
 * Finds the few obstacles near a spot without looking at all of them.
 * The simulator asks 500 times a second, and a map has well over a thousand.
 */
class ObstacleGrid(obstacles: List<Obstacle>) {
    private val cells = HashMap<Long, MutableList<Obstacle>>()

    init {
        for (obstacle in obstacles) {
            val extent = obstacle.extent
            for (e in cell(extent.minEast - REACH)..cell(extent.maxEast + REACH)) {
                for (n in cell(extent.minNorth - REACH)..cell(extent.maxNorth + REACH)) {
                    cells.getOrPut(key(e, n)) { ArrayList() } += obstacle
                }
            }
        }
    }

    /** Everything whose footprint is within [REACH] of the spot, in map order, and some a little further. */
    fun at(east: Double, north: Double): List<Obstacle> = cells[key(cell(east), cell(north))].orEmpty()

    private fun cell(meters: Double): Int = floor(meters / CELL).toInt()

    private fun key(east: Int, north: Int): Long = (east.toLong() shl 32) or (north.toLong() and 0xFFFFFFFFL)

    companion object {
        /** More than the drone's own radius. */
        const val REACH = 1.0
        private const val CELL = 8.0
    }
}
