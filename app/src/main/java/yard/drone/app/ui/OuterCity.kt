package yard.drone.app.ui

import androidx.compose.ui.graphics.Color
import yard.drone.app.physics.ObstacleKind
import yard.drone.app.physics.Terrain
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random

/*
 * What lies around the five by five blocks in the middle: thirteen by thirteen in all, a kilometer from end to
 * end. North of the middle a river runs through it, and the tallest towers stand on its far side.
 *
 * Most of it is only ever seen from some way off, so a house is one box with its windows drawn on.
 */

internal const val BLOCK = 80f
internal const val HALF_ROAD = 5f
internal const val WALK = 8.5f

/** The last street of the middle, and of the whole city, in meters from the pad. */
internal const val INNER_EDGE = 200f
internal const val CITY_EDGE = 520f

internal const val RIVER_SOUTH = 210f
internal const val RIVER_NORTH = 270f
internal const val RIVER_END = 600f
internal const val RIVER_LEVEL = -4f
private const val RIVER_BED = -7f
private const val RIVER_ROW = 3
private const val LAND_EDGE = 660f

/** The streets that cross the river, by how far east they are. */
internal val BRIDGES = listOf(-440f, -200f, -40f, 120f, 360f)

private val DOWNTOWN = listOf(0xFF8FA0AB, 0xFFB9B2A4, 0xFF737F88, 0xFFC6CCD1, 0xFF9C8F7C).map { Color(it) }
private val HOMES = listOf(0xFFD9D2C3, 0xFFB98A6A, 0xFF9C6B55, 0xFFC9CDD0, 0xFFE6DCC8, 0xFFA8A39A, 0xFFC78F6B).map { Color(it) }
private val TILE_ROOFS = listOf(0xFF9A4B36, 0xFF7E4436, 0xFF5B5F66, 0xFFA65B3E).map { Color(it) }
private val QUAY = Color(0xFFA9A498)
private val TURF = Color(0xFF6F9450)

/** Level, but for the river. */
internal object CityLand : Terrain {
    override val water: Double = RIVER_LEVEL.toDouble()

    override fun height(east: Double, north: Double): Double =
        if (north > RIVER_SOUTH && north < RIVER_NORTH && abs(east) < RIVER_END) RIVER_BED.toDouble() else 0.0
}

internal abstract class OuterCity(seed: Int) : Scenery(seed) {
    /** Everything past the last street of the middle. */
    protected fun outerCity() {
        countryside()
        river()
        roads()
        for (i in -6..6) for (j in -6..6) {
            if (max(abs(i), abs(j)) <= 2 || j == RIVER_ROW) continue
            val x = i * BLOCK
            val z = j * BLOCK
            val half = BLOCK / 2f - HALF_ROAD
            b.addBox(b.ground, x - half, 0f, z - half, x + half, WALK_Y, z + half, PAVING, Finish.PAVING, foot = 0.8f)
            when {
                j in 4..5 && abs(i) <= 2 -> downtown(x, z, floors = 40 - 7 * abs(i) - 9 * (j - 4))
                i in 4..5 && j in -1..0 -> park(x, z)
                i == -4 && j == -1 -> pitch(x, z)
                max(abs(i), abs(j)) == 6 -> rowHouses(x, z)
                (i * 5 + j * 3).mod(7) == 0 -> park(x, z)
                (i + j).mod(3) == 0 -> slabs(x, z)
                else -> courtyard(x, z)
            }
        }
    }

    private fun countryside() {
        val grass = Color(0xFF7A9155)
        val town = CITY_EDGE + WALK
        fun lawn(x0: Float, z0: Float, x1: Float, z1: Float) = b.addSlab(b.ground, x0, z0, x1, z1, 0f, grass, Finish.GRASS)
        lawn(-LAND_EDGE, -LAND_EDGE, LAND_EDGE, -town)
        lawn(-LAND_EDGE, town, LAND_EDGE, LAND_EDGE)
        for (way in listOf(-1f, 1f)) {
            fun side(near: Float, far: Float, z0: Float, z1: Float) = lawn(minOf(way * near, way * far), z0, maxOf(way * near, way * far), z1)
            side(town, LAND_EDGE, -town, RIVER_SOUTH)
            side(town, LAND_EDGE, RIVER_NORTH, town)
            side(RIVER_END, LAND_EDGE, RIVER_SOUTH, RIVER_NORTH)
        }
        b.addHills(grass, Color(0xFF5E8258), outward = 1.7f, inner = LAND_EDGE - 30f)
        // Loose woods between the last houses and the hills.
        repeat(260) {
            val x = random.nextFloat() * 1300f - 650f
            val z = random.nextFloat() * 1300f - 650f
            val h = 5f + random.nextFloat() * 5f
            val away = maxOf(abs(x), abs(z))
            if (away < town + 8f || (z > RIVER_SOUTH - 6f && z < RIVER_NORTH + 6f && abs(x) < RIVER_END + 8f)) return@repeat
            fir(x, z, h)
        }
    }

    private fun river() {
        val wet = Color(0xFF2C5A62)
        var x = -RIVER_END
        while (x < RIVER_END) {
            b.addSlab(b.water, x, RIVER_SOUTH, x + 100f, RIVER_NORTH, RIVER_LEVEL, wet)
            x += 100f
        }
        mark(-RIVER_END, RIVER_SOUTH, RIVER_END, RIVER_NORTH, Color(0xFF4F8FA8))
        fun wall(x0: Float, z0: Float, x1: Float, z1: Float, n: Vec3) = b.push(
            b.ground,
            listOf(Vec3(x0, RIVER_BED, z0), Vec3(x1, RIVER_BED, z1), Vec3(x1, 0f, z1), Vec3(x0, 0f, z0)),
            n, QUAY, Finish.PANELS, shade = listOf(0.6f, 0.6f, 1f, 1f),
        )
        wall(-RIVER_END, RIVER_SOUTH, RIVER_END, RIVER_SOUTH, Vec3(0f, 0f, 1f))
        wall(-RIVER_END, RIVER_NORTH, RIVER_END, RIVER_NORTH, Vec3(0f, 0f, -1f))
        wall(-RIVER_END, RIVER_SOUTH, -RIVER_END, RIVER_NORTH, Vec3(1f, 0f, 0f))
        wall(RIVER_END, RIVER_SOUTH, RIVER_END, RIVER_NORTH, Vec3(-1f, 0f, 0f))
        val shore = CITY_EDGE + WALK
        for ((z0, z1) in listOf(RIVER_SOUTH - 5f to RIVER_SOUTH, RIVER_NORTH to RIVER_NORTH + 5f)) {
            b.addSlab(b.ground, -shore, z0, shore, z1, WALK_Y, PAVING, Finish.PAVING)
        }
        // Low walls along the water, open where a bridge starts.
        val ends = listOf(-shore) + BRIDGES.flatMap { listOf(it - 6.4f, it + 6.4f) } + shore
        for ((from, to) in ends.chunked(2).map { it[0] to it[1] }) for (z in listOf(RIVER_SOUTH - 0.5f, RIVER_NORTH + 0.1f)) {
            b.addSolidBox(ObstacleKind.BUILDING, from, 0f, z, to, 0.7f, z + 0.4f, QUAY)
        }
        for (at in BRIDGES) bridge(at)
        for (i in -6..6) {
            val at = i * BLOCK
            for (z in listOf(RIVER_SOUTH - 2.6f, RIVER_NORTH + 2.6f)) {
                streetTree(at - 16f, z)
                streetTree(at + 16f, z)
                b.small { bench(at, z) }
            }
        }
    }

    /** Flat enough for the streets, and high enough over the water for a boat, or for a drone. */
    private fun bridge(x: Float) {
        val kind = ObstacleKind.BRIDGE
        val stone = Color(0xFFB3AA98)
        val z0 = RIVER_SOUTH - 0.1f
        val z1 = RIVER_NORTH + 0.1f
        b.addSolidBox(kind, x - 6.4f, -1f, z0, x + 6.4f, 0f, z1, stone)
        b.addSlab(b.solid, x - HALF_ROAD, z0, x + HALF_ROAD, z1, ROAD_Y, ASPHALT, Finish.ASPHALT)
        for (side in listOf(-6.4f, 6.05f)) b.addSolidBox(kind, x + side, 0f, z0, x + side + 0.35f, 1f, z1, tint(stone, 0.93f))
        for (z in listOf(228f, 250f)) {
            b.addSolidBox(kind, x - 5.6f, RIVER_BED, z, x + 5.6f, -1f, z + 2f, tint(stone, 0.85f))
        }
        mark(x - 6.4f, z0, x + 6.4f, z1, stone)
        mark(x - HALF_ROAD, z0, x + HALF_ROAD, z1, ASPHALT)
        b.small {
            dashes(z0 + 3f, z1 - 3f) { a, c -> b.addSlab(b.solid, x - 0.08f, a, x + 0.08f, c, PAINT_Y, TRIM) }
            for (z in listOf(222f, 258f)) for (side in listOf(-5.7f, 5.6f)) {
                b.lamps += Vec3(x + side * 0.7f, WALK_Y, z)
                b.addSolidBox(ObstacleKind.STREET_LIGHT, x + side, 0f, z, x + side + 0.12f, 4.6f, z + 0.12f, STEEL)
                b.addSolidBox(ObstacleKind.STREET_LIGHT, x + side - 0.2f, 4.6f, z - 0.2f, x + side + 0.32f, 4.95f, z + 0.32f, Color(0xFFF4E7B0), Finish.LAMP)
            }
        }
    }

    private fun roads() {
        val town = CITY_EDGE + WALK
        val near = INNER_EDGE + WALK
        val sea = RIVER_SOUTH - 5f
        // One sheet of asphalt, on which the sidewalks of the blocks lie. The middle has its own.
        val sheets = listOf(
            listOf(-town, -town, town, -near), listOf(-town, -near, -near, sea), listOf(near, -near, town, sea),
            listOf(-town, RIVER_NORTH + 5f, town, town),
        )
        for ((x0, z0, x1, z1) in sheets) b.addSlab(b.ground, x0, z0, x1, z1, LAWN_Y, ASPHALT, Finish.ASPHALT)
        for (line in LINES) {
            mark(-CITY_EDGE, line - HALF_ROAD, CITY_EDGE, line + HALF_ROAD, ASPHALT)
            mark(line - HALF_ROAD, -CITY_EDGE, line + HALF_ROAD, sea, ASPHALT)
            mark(line - HALF_ROAD, RIVER_NORTH + 5f, line + HALF_ROAD, CITY_EDGE, ASPHALT)
        }
        for (line in LINES) for ((from, to) in LINES.zipWithNext()) {
            val middle = (from + to) / 2f
            val inside = abs(line) <= INNER_EDGE && abs(middle) < INNER_EDGE
            if (!inside) b.small {
                dashes(from + 12f, to - 12f) { a, c -> b.addSlab(b.ground, a, line - 0.08f, c, line + 0.08f, PAINT_Y, TRIM) }
                streetLight(middle - 14f, line - WALK + 0.8f)
                if (random.nextFloat() < 0.35f) car(middle + 9f + random.nextFloat() * 5f, line + PARKED, eastWest = true)
            }
            if (!inside && middle.toInt() != RIVER_ROW * BLOCK.toInt()) b.small {
                dashes(from + 12f, to - 12f) { a, c -> b.addSlab(b.ground, line - 0.08f, a, line + 0.08f, c, PAINT_Y, TRIM) }
                if (random.nextFloat() < 0.35f) car(line - PARKED, middle - 9f - random.nextFloat() * 5f, eastWest = false)
            }
        }
        for (x in LINES) for (z in LINES) if (max(abs(x), abs(z)) in 150f..400f) b.small { crossing(x + HALF_ROAD + 1.8f, z) }
    }

    /** The trees along the streets of the middle all have one size. */
    protected fun curbTree(x: Float, z: Float) {
        val leaf = tint(LEAVES[random.nextInt(LEAVES.size)], 0.92f + random.nextFloat() * 0.16f)
        ballTree(x, z, 1.75f, leaf)
    }

    private fun streetTree(x: Float, z: Float) {
        val leaf = tint(LEAVES[random.nextInt(LEAVES.size)], 0.92f + random.nextFloat() * 0.16f)
        ballTree(x, z, 1.5f + random.nextFloat() * 0.5f, leaf)
    }

    /** One ball of leaves, because a city has many. */
    private fun ballTree(x: Float, z: Float, r: Float, leaf: Color) {
        b.small {
            b.addSolidBox(ObstacleKind.TREE, x - 0.14f, 0f, z - 0.14f, x + 0.14f, 3f, z + 0.14f, Color(0xFF6A4B32), foot = 0.7f)
            b.addClump(ObstacleKind.TREE, x, 2.6f + r, z, r, leaf, Random((x * 73f).toInt() * 31 + (z * 57f).toInt()))
        }
        marks += ChartMark.Disc(x, z, r, tint(leaf, 0.85f))
    }

    private fun curbTrees(x: Float, z: Float) {
        for (at in listOf(-20f, 20f)) for (side in listOf(-1f, 1f)) streetTree(x + at, z + side * 33.4f)
    }

    /** A house with a flat roof and what stands on it. */
    private fun flats(x0: Float, z0: Float, x1: Float, z1: Float, floors: Int, wall: Color) {
        val kind = ObstacleKind.BUILDING
        val top = floors * STOREY + 0.8f
        val (a, c, d, e) = b.addFlats(x0, z0, x1, z1, top, wall)
        b.addSlab(b.solid, a + 0.3f, c + 0.3f, d - 0.3f, e - 0.3f, top + 0.06f, Color(0xFF8A8C8A), Finish.ASPHALT)
        mark(a, c, d, e, tint(wall, 0.9f))
        val stairs = a + 2f + random.nextFloat() * (d - a - 8f)
        b.addSolidBox(kind, stairs, top, e - 5f, stairs + 3.4f, top + 2.6f, e - 1.8f, tint(wall, 0.85f))
        b.small {
            b.addSolidBox(kind, a - 0.25f, top - 0.5f, c - 0.25f, d + 0.25f, top - 0.2f, e + 0.25f, tint(wall, 1.12f))
            repeat(1 + random.nextInt(3)) { i ->
                val u = a + 2f + i * 3.2f
                b.addSolidBox(kind, u, top + 0.2f, c + 2f, u + 2.1f, top + 1.3f, c + 3.8f, Color(0xFFB9BEC0), Finish.PAINT)
            }
        }
    }

    private fun courtyard(x: Float, z: Float) {
        for (sx in listOf(-1f, 1f)) for (sz in listOf(-1f, 1f)) {
            val x0 = if (sx < 0f) x - 28.8f else x + 3.6f
            val z0 = if (sz < 0f) z - 28.8f else z + 3.6f
            flats(x0, z0, x0 + 25.2f, z0 + 25.2f, 3 + random.nextInt(6), HOMES[random.nextInt(HOMES.size)])
        }
        curbTrees(x, z)
    }

    private fun slabs(x: Float, z: Float) {
        val eastWest = random.nextBoolean()
        for (near in listOf(-28.8f, 7.2f)) {
            val floors = 5 + random.nextInt(8)
            val wall = HOMES[random.nextInt(HOMES.size)]
            if (eastWest) flats(x - 28.8f, z + near, x + 28.8f, z + near + 21.6f, floors, wall)
            else flats(x + near, z - 28.8f, x + near + 21.6f, z + 28.8f, floors, wall)
        }
        curbTrees(x, z)
    }

    /** Glass towers that get narrower toward the top. */
    private fun downtown(x: Float, z: Float, floors: Int) {
        val wall = DOWNTOWN[random.nextInt(DOWNTOWN.size)]
        flats(x - 28.8f, z - 28.8f, x + 28.8f, z + 28.8f, 3, tint(wall, 0.92f))
        var half = 18f + random.nextFloat() * 4f
        var base = 3 * STOREY + 0.8f
        val stages = if (floors > 24) 3 else 2
        for (stage in 0 until stages) {
            val top = base + floors * STOREY / stages
            glassTower(x, z, half, base, top, wall)
            base = top
            if (stage < stages - 1) half -= 3f + random.nextFloat() * 2f
        }
        val kind = ObstacleKind.BUILDING
        b.addSlab(b.solid, x - half + 0.4f, z - half + 0.4f, x + half - 0.4f, z + half - 0.4f, base + 0.06f, Color(0xFF8A8C8A), Finish.ASPHALT)
        b.addSolidBox(kind, x - 5f, base, z + half - 7f, x + 5f, base + 3.4f, z + half - 1.5f, tint(wall, 0.85f))
        if (floors > 24) {
            b.addSolidBox(kind, x - 0.25f, base + 3.4f, z + half - 4.5f, x + 0.25f, base + 22f, z + half - 4f, STEEL)
            b.addSolidBox(kind, x - 0.4f, base + 22f, z + half - 4.65f, x + 0.4f, base + 22.7f, z + half - 3.85f, Color(0xFFE0281E), Finish.LAMP)
        }
        mark(x - half, z - half, x + half, z + half, tint(wall, 1.1f))
        curbTrees(x, z)
    }

    private fun glassTower(x: Float, z: Float, half: Float, base: Float, top: Float, wall: Color) {
        b.addSolidBox(ObstacleKind.BUILDING, x - half, base, z - half, x + half, top, z + half, wall, Finish.PANELS)
        val glass = tint(GLASS, 0.75f + 0.35f * random.nextFloat())
        // Bands of glass, five floors high, between ribs of wall.
        val bands = ((top - base) / (5f * STOREY)).toInt().coerceAtLeast(1)
        val step = (top - base) / bands
        for (band in 0 until bands) for (part in 0..1) {
            val y0 = base + band * step + 0.7f
            val y1 = base + (band + 1) * step - 0.5f
            val from = if (part == 0) -half + 0.9f else 0.45f
            val to = if (part == 0) -0.45f else half - 0.9f
            for (way in listOf(-1f, 1f)) {
                val out = way * (half + 0.05f)
                val corners = listOf(from to y0, to to y0, to to y1, from to y1)
                b.push(b.solid, corners.map { (c, y) -> Vec3(x + c, y, z + out) }, Vec3(0f, 0f, way), glass, Finish.PANE)
                b.push(b.solid, corners.map { (c, y) -> Vec3(x + out, y, z + c) }, Vec3(way, 0f, 0f), glass, Finish.PANE)
            }
        }
    }

    /** Two rows of houses back to back, with gardens between them. */
    private fun rowHouses(x: Float, z: Float) {
        val house = ObstacleKind.HOUSE
        b.addSlab(b.ground, x - 30f, z - 14f, x + 30f, z + 14f, WALK_Y + 0.04f, TURF, Finish.GRASS)
        mark(x - 30f, z - 14f, x + 30f, z + 14f, TURF)
        for (side in listOf(-1f, 1f)) {
            val z0 = if (side < 0f) z - 25.2f else z + 14.4f
            for (n in 0 until 5) {
                val x0 = x - 28.8f + n * 11.5f
                val wall = HOMES[random.nextInt(HOMES.size)]
                val top = 2 * STOREY + random.nextFloat()
                val (a, c, d, e) = b.addFlats(x0, z0, x0 + 10.8f, z0 + 10.8f, top, wall)
                b.addGable(house, a - 0.4f, c - 0.5f, d + 0.4f, e + 0.5f, top - 0.1f, top + 3.4f, TILE_ROOFS[random.nextInt(TILE_ROOFS.size)], wall, 0.4f, ridgeNorth = false)
                mark(a, c, d, e, tint(wall, 0.9f))
            }
        }
        for (at in listOf(-18f, 2f, 19f)) streetTree(x + at, z + random.nextFloat() * 10f - 5f)
    }

    private fun park(x: Float, z: Float) {
        b.addSlab(b.ground, x - 32f, z - 32f, x + 32f, z + 32f, WALK_Y + 0.04f, TURF, Finish.GRASS)
        mark(x - 32f, z - 32f, x + 32f, z + 32f, TURF)
        val path = Color(0xFFD3C7A8)
        b.addSlab(b.ground, x - 32f, z - 1.4f, x + 32f, z + 1.4f, WALK_Y + 0.08f, path, Finish.ASPHALT)
        b.addSlab(b.ground, x - 1.4f, z - 32f, x + 1.4f, z + 32f, WALK_Y + 0.08f, path, Finish.ASPHALT)
        repeat(9) {
            val px = x + random.nextFloat() * 56f - 28f
            val pz = z + random.nextFloat() * 56f - 28f
            if (abs(px - x) < 4f || abs(pz - z) < 4f) return@repeat
            streetTree(px, pz)
        }
        b.small { for (side in listOf(-1f, 1f)) bench(x + side * 9f, z + 2.4f, WALK_Y) }
    }

    private fun pitch(x: Float, z: Float) {
        val line = WALK_Y + 0.1f
        for (i in 0 until 8) {
            val at = x - 32f + i * 8f
            b.addSlab(b.ground, at, z - 22f, at + 8f, z + 22f, WALK_Y + 0.05f, tint(TURF, if (i % 2 == 0) 1f else 1.12f), Finish.GRASS)
        }
        mark(x - 32f, z - 22f, x + 32f, z + 22f, TURF)
        for (side in listOf(-1f, 1f)) {
            b.addSlab(b.ground, x - 30f, z + side * 20f - 0.1f, x + 30f, z + side * 20f + 0.1f, line, TRIM)
            b.addSlab(b.ground, x + side * 30f - 0.1f, z - 20f, x + side * 30f + 0.1f, z + 20f, line, TRIM)
            for (post in listOf(-3.7f, 3.6f)) b.addSolidBox(ObstacleKind.POLE, x + side * 30f - 0.06f, 0f, z + post, x + side * 30f + 0.06f, 2.44f, z + post + 0.12f, TRIM, Finish.PAINT)
            b.addSolidBox(ObstacleKind.POLE, x + side * 30f - 0.06f, 2.44f, z - 3.7f, x + side * 30f + 0.06f, 2.56f, z + 3.72f, TRIM, Finish.PAINT)
        }
        b.addSlab(b.ground, x - 0.1f, z - 20f, x + 0.1f, z + 20f, line, TRIM)
    }

    companion object {
        /** The middles of all streets, east and north alike. */
        val LINES = List(14) { (it - 6.5f) * BLOCK }

        /** How far from the middle of the street the parked cars stand. */
        const val PARKED = 4.05f
        private const val STOREY = 3.4f
    }
}
