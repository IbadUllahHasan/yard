package yard.drone.app.ui

import kotlin.math.abs

internal enum class FlightMap(val label: String) {
    NEIGHBOURHOOD("Homes"),
    LAKESIDE("Lake"),
    CITY("City"),
    COAST("Coast"),
}

internal fun builtWorld(map: FlightMap): BuiltWorld = when (map) {
    FlightMap.NEIGHBOURHOOD -> neighbourhoodWorld
    FlightMap.LAKESIDE -> lakesideWorld
    FlightMap.CITY -> cityWorld
    FlightMap.COAST -> coastWorld
}

internal fun BuiltWorld.hasHomePad(): Boolean = solid.any { face ->
    face.pts.isNotEmpty() && face.pts.all { p ->
        abs(p.x) <= 1.65f && abs(p.z) <= 1.65f && p.y <= 0.12f
    }
}
