package yard.drone.app.physics

import kotlin.math.cos
import kotlin.math.sin

/**
 * Keeps Return home out of the houses, trees and poles.
 * It looks along the straight line to the pad. When something on that line is as high as the drone,
 * the drone stops and climbs over it first. Landing is not decided here.
 */
class ReturnPath {
    enum class Move {
        /** Nothing in the way at this height. */
        GO,

        /** Stop moving sideways and climb. */
        CLIMB,

        /** Something is overhead and the drone is still moving. Stop first. */
        BRAKE,

        /** Something is overhead, so climbing would hit it. */
        BLOCKED,
    }

    /** What is overhead when the answer is [Move.BLOCKED]. */
    var overhead: ObstacleKind? = null
        private set

    private var climbing = false

    fun reset() {
        climbing = false
        overhead = null
    }

    fun next(
        state: DroneState,
        homeEast: Double,
        homeNorth: Double,
        bodyRadius: Double,
        obstacles: List<Obstacle>,
        ground: Terrain = FlatLand,
    ): Move {
        overhead = null
        var top = ground.highestOnTheWay(state.x, state.y, homeEast, homeNorth, near = PAD_CLEARING)
        for (obstacle in obstacles) {
            if (obstacle.extent.maxUp <= top) continue
            if (onTheWay(obstacle.extent, state.x, state.y, homeEast, homeNorth, bodyRadius + SIDE_ROOM)) {
                top = obstacle.extent.maxUp
            }
        }
        // Climb a little past the height that is enough, so hover wander does not restart the climb.
        climbing = state.z < top + if (climbing) CLIMB_ROOM else PASS_ROOM
        if (!climbing) return Move.GO

        val ceiling = obstacles.firstOrNull { inTheClimb(it, state, top + CLIMB_ROOM, bodyRadius + CLIMB_SIDE_ROOM) }
            ?: return Move.CLIMB
        if (state.speedH() > STOPPED) return Move.BRAKE
        overhead = ceiling.kind
        climbing = false
        return Move.BLOCKED
    }

    /**
     * Whether the line passes within [room] of the footprint.
     * Starting right beside a wall and flying away from it does not count.
     */
    private fun onTheWay(
        extent: Extent,
        east: Double,
        north: Double,
        homeEast: Double,
        homeNorth: Double,
        room: Double,
    ): Boolean {
        if (maxOf(east, homeEast) < extent.minEast - room || minOf(east, homeEast) > extent.maxEast + room) return false
        if (maxOf(north, homeNorth) < extent.minNorth - room || minOf(north, homeNorth) > extent.maxNorth + room) return false
        // Most things in that box are nowhere near the line. The middle of the footprint tells, without the search.
        val toHomeE = homeEast - east
        val toHomeN = homeNorth - north
        val midE = (extent.minEast + extent.maxEast) / 2.0 - east
        val midN = (extent.minNorth + extent.maxNorth) / 2.0 - north
        val length = toHomeE * toHomeE + toHomeN * toHomeN
        val along = if (length == 0.0) 0.0 else ((midE * toHomeE + midN * toHomeN) / length).coerceIn(0.0, 1.0)
        val offE = midE - along * toHomeE
        val offN = midN - along * toHomeN
        val reach = room + ((extent.maxEast - extent.minEast) + (extent.maxNorth - extent.minNorth)) / 2.0
        if (offE * offE + offN * offN > reach * reach) return false

        fun distanceAt(t: Double) =
            extent.levelDistance(east + (homeEast - east) * t, north + (homeNorth - north) * t)
        // Distance to a rectangle along a straight line falls, then rises, so narrow in on the low point.
        var low = 0.0
        var high = 1.0
        repeat(SEARCH_STEPS) {
            val a = low + (high - low) / 3.0
            val b = high - (high - low) / 3.0
            if (distanceAt(a) <= distanceAt(b)) high = b else low = a
        }
        val start = distanceAt(0.0)
        val nearest = minOf(start, distanceAt((low + high) / 2.0))
        return nearest < room && (start == 0.0 || nearest < start - CLOSER)
    }

    /** Whether going straight up to [target] brings the drone closer to the obstacle than [room]. */
    private fun inTheClimb(obstacle: Obstacle, state: DroneState, target: Double, room: Double): Boolean {
        if (obstacle.extent.maxUp < state.z || obstacle.extent.levelDistance(state.x, state.y) >= room) return false
        val start = obstacle.distance(state.x, state.y, state.z)
        var up = state.z
        while (up < target) {
            up += CLIMB_STEP
            val distance = obstacle.distance(state.x, state.y, up)
            if (distance < room && distance < start - CLOSER) return true
        }
        return false
    }

    private companion object {
        /** The ground this close to the pad is level, and the drone comes down there. */
        const val PAD_CLEARING = 4.0

        /** Level gap to leave on each side of the line home. */
        const val SIDE_ROOM = 1.0

        /** Height above the tallest obstacle that is enough to pass over it. */
        const val PASS_ROOM = 1.2
        const val CLIMB_ROOM = 2.0
        const val CLIMB_SIDE_ROOM = 0.15
        const val CLIMB_STEP = 0.1
        const val CLOSER = 0.02
        const val STOPPED = 0.5
        const val SEARCH_STEPS = 40
    }
}

/**
 * Sticks that bring the drone to a stop where it is.
 * Centered sticks already do that, except in ATTI, where the drone coasts until it is tilted back.
 */
fun stopSticks(sticks: Sticks, state: DroneState, atti: Boolean) {
    sticks.clear()
    if (!atti) return
    val s = sin(state.psi)
    val c = cos(state.psi)
    sticks.pitch = (-ATTI_BRAKE * (state.vx * s + state.vy * c)).coerceIn(-1.0, 1.0)
    sticks.roll = (-ATTI_BRAKE * (state.vx * c - state.vy * s)).coerceIn(-1.0, 1.0)
}

/**
 * Climbs, and eases away from any wall right beside the drone.
 * Above 10 m the position hold wanders by a meter or so, which is enough to touch a building.
 */
fun climbSticks(sticks: Sticks, state: DroneState, atti: Boolean, obstacles: List<Obstacle>) {
    stopSticks(sticks, state, atti)
    sticks.throttle = 1.0
    var east = 0.0
    var north = 0.0
    for (obstacle in obstacles) {
        val extent = obstacle.extent
        if (state.z > extent.maxUp + WALL_ROOM) continue
        val away = extent.levelDistance(state.x, state.y)
        if (away == 0.0 || away >= WALL_ROOM) continue
        val push = WALL_STICK * (1.0 - away / WALL_ROOM) / away
        east += push * (state.x - state.x.coerceIn(extent.minEast, extent.maxEast))
        north += push * (state.y - state.y.coerceIn(extent.minNorth, extent.maxNorth))
    }
    val s = sin(state.psi)
    val c = cos(state.psi)
    sticks.pitch = (sticks.pitch + (east * s + north * c).coerceIn(-WALL_STICK, WALL_STICK)).coerceIn(-1.0, 1.0)
    sticks.roll = (sticks.roll + (east * c - north * s).coerceIn(-WALL_STICK, WALL_STICK)).coerceIn(-1.0, 1.0)
}

private const val WALL_ROOM = 1.5
private const val WALL_STICK = 0.3

/** Stick per m/s of speed. */
private const val ATTI_BRAKE = 0.25
