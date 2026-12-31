package yard.drone.app.ui

import yard.drone.app.physics.Obstacle
import yard.drone.app.sim.Gate
import yard.drone.app.sim.Spot

/** The gates and the landing targets of a map, in the order they are flown. */
internal class Course(val gates: List<Gate>, val targets: List<Spot>) {
    /** All of them in a row, for the daily challenge. */
    val stops: List<Spot> = gates.map { it.at } + targets
}

/** Each on its own, because a course needs its map to be built. */
private val courses = FlightMap.entries.associateWith { map ->
    lazy {
        val world = builtWorld(map)
        Course(
            Gate.through(gateSpots(map)),
            targetSpots(map).map { (x, z) -> Spot(x, world.floorAt(x, z), z) },
        )
    }
}

internal fun courseOf(map: FlightMap): Course = courses.getValue(map).value

/** The top of the highest roof or deck at a spot, or else the land. */
internal fun BuiltWorld.floorAt(x: Float, z: Float): Float {
    val east = x.toDouble()
    val north = z.toDouble()
    val deck = obstacles.filter { it is Obstacle.Block && it.landable && it.isUnder(east, north) }.maxOfOrNull { it.extent.maxUp }
    return maxOf(deck ?: Double.NEGATIVE_INFINITY, terrain.height(east, north)).toFloat()
}

/** A straight flight from each gate to the next meets nothing, so a beginner can finish every race. */
private fun gateSpots(map: FlightMap): List<Spot> = when (map) {
    // Around the green, down the street, and back over the roofs.
    FlightMap.NEIGHBOURHOOD -> listOf(
        Spot(0f, 6f, 18f),
        Spot(-4f, 5f, 50f),
        Spot(-60f, 4f, 50f),
        Spot(-90f, 12f, 20f),
        Spot(-60f, 13f, -30f),
        Spot(0f, 12f, -50f),
        Spot(60f, 13f, -30f),
        Spot(90f, 12f, 20f),
        Spot(62f, 10f, 48f),
        Spot(14f, 9f, 26f),
    )
    // Over the lake, around the island, along the creek and under the bridge.
    FlightMap.LAKESIDE -> listOf(
        Spot(0f, 4f, 30f),
        Spot(-45f, 4f, 85f),
        Spot(-55f, 5f, 125f),
        Spot(-10f, 5f, 145f),
        Spot(45f, 3f, 110f),
        Spot(110f, 4f, 85f),
        Spot(150f, 1.6f, 35f),
        Spot(150f, 6f, -10f),
        Spot(80f, 14f, -40f),
        Spot(20f, 5f, -20f),
    )
    // Through an alley, along the avenue, and over the roofs next to the crane.
    FlightMap.CITY -> listOf(
        Spot(0f, 9f, 34f),
        Spot(0f, 9f, 80f),
        Spot(0f, 10f, 120f),
        Spot(40f, 14f, 120f),
        Spot(40f, 8f, 60f),
        Spot(40f, 6f, 0f),
        Spot(40f, 20f, -40f),
        Spot(0f, 30f, -40f),
        Spot(-40f, 16f, -40f),
        Spot(-40f, 8f, 20f),
        Spot(-20f, 9f, 40f),
    )
    // Down over the cliff, through both rock arches, and around the lighthouse.
    FlightMap.COAST -> listOf(
        Spot(-10f, 5f, 34f),
        Spot(-22f, -2f, 92f),
        Spot(-22f, -11.5f, 128f),
        Spot(10f, -11f, 158f),
        Spot(52f, -12f, 158f),
        Spot(95f, -6f, 165f),
        Spot(132f, 10f, 110f),
        Spot(125f, 12f, 50f),
        Spot(80f, 10f, 35f),
        Spot(25f, 5f, 10f),
    )
}

/** East and north. The height is whatever is there. */
private fun targetSpots(map: FlightMap): List<Pair<Float, Float>> = when (map) {
    // The green, the middle of the street, and a back garden.
    FlightMap.NEIGHBOURHOOD -> listOf(-10f to 14f, 20f to 50f, -50f to 50f)
    // The jetty, the island and the bridge.
    FlightMap.LAKESIDE -> listOf(18f to 79f, -30f to 118f, 150f to 35f)
    // Three roofs, each higher than the last.
    FlightMap.CITY -> listOf(-60f to 65f, 71f to 75f, 95f to -65f)
    // The headland, the beach, and a hill inland.
    FlightMap.COAST -> listOf(88f to 48f, -135f to 14f, 20f to -120f)
}
