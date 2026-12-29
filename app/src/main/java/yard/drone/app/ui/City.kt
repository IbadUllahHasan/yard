package yard.drone.app.ui

import androidx.compose.ui.graphics.Color
import yard.drone.app.physics.ObstacleKind
import kotlin.math.abs

/*
 * Five by five blocks between straight streets. The pad is on the square in the middle. Most roofs are
 * flat, with room to land between what stands on them.
 */

private const val BLOCK = 80f
private const val HALF_ROAD = 5f
private const val WALK = 8.5f
private const val CITY_EDGE = 200f
private const val FLOOR = 3.4f

private val FACADES = listOf(
    0xFFD9D2C3, 0xFFB98A6A, 0xFF9C6B55, 0xFFC9CDD0, 0xFFE6DCC8, 0xFFA8A39A, 0xFF8C9AA3,
).map { Color(it) }
private val TOWERS = listOf(0xFFC6CCD1, 0xFF8FA0AB, 0xFFB9B2A4, 0xFF737F88).map { Color(it) }
private val ROOF = Color(0xFF8A8C8A)
private val UNIT = Color(0xFFB9BEC0)

internal val cityWorld: BuiltWorld by lazy { City().build() }

private class City : Scenery(88) {
    fun build(): BuiltWorld {
        b.addLand(Color(0xFF7A9155), Color(0xFF5E8258))
        streets()
        for (i in -2..2) for (j in -2..2) {
            val x = i * BLOCK
            val z = j * BLOCK
            if (i == 0 && j == 0) {
                square()
                continue
            }
            sidewalk(x, z)
            when {
                i == 1 && j == 1 -> buildingSite(x, z)
                (i + 2 * j) % 3 == 0 -> tower(x, z, tall = abs(i) < 2 && abs(j) < 2)
                (i + j) % 2 == 0 -> fourHouses(x, z)
                else -> twoSlabs(x, z, eastWest = i > 0)
            }
        }
        outskirts()
        b.addPad(b.solid)
        return BuiltWorld(
            ground = b.ground,
            solid = b.solid,
            obstacles = b.obstacles,
            note = "Towers, narrow alleys and a crane. Flat roofs are safe to land on.",
            chartFill = Color(0xFF9A9C98),
            chartSky = Color(0xFFC5D0D8),
            marks = marks + padMarks(),
            tourRadius = 175f,
            tourHeight = 118f,
        )
    }

    private fun streets() {
        val lines = List(6) { (it - 2.5f) * BLOCK }
        b.addSlab(b.ground, -CITY_EDGE - WALK, -CITY_EDGE - WALK, CITY_EDGE + WALK, CITY_EDGE + WALK, LAWN_Y, Color(0xFFA3A199), Finish.ASPHALT)
        for (at in lines) {
            b.addSlab(b.ground, -CITY_EDGE - HALF_ROAD, at - HALF_ROAD, CITY_EDGE + HALF_ROAD, at + HALF_ROAD, ROAD_Y, ASPHALT, Finish.ASPHALT)
            mark(-CITY_EDGE, at - HALF_ROAD, CITY_EDGE, at + HALF_ROAD, ASPHALT)
            mark(at - HALF_ROAD, -CITY_EDGE, at + HALF_ROAD, CITY_EDGE, ASPHALT)
            for ((from, to) in lines.zipWithNext()) {
                b.addSlab(b.ground, at - HALF_ROAD, from + HALF_ROAD, at + HALF_ROAD, to - HALF_ROAD, ROAD_Y, ASPHALT, Finish.ASPHALT)
                dashes(from + 12f, to - 12f) { a, c ->
                    b.addSlab(b.ground, a, at - 0.08f, c, at + 0.08f, PAINT_Y, TRIM)
                    b.addSlab(b.ground, at - 0.08f, a, at + 0.08f, c, PAINT_Y, TRIM)
                }
                val middle = (from + to) / 2f
                streetLight(middle - 14f, at - WALK + 0.8f)
                if (abs(at) < 150f) {
                    if (random.nextFloat() < 0.8f) car(middle + 9f + random.nextFloat() * 5f, at + 2.7f, eastWest = true)
                    if (random.nextFloat() < 0.8f) car(at - 2.7f, middle - 9f - random.nextFloat() * 5f, eastWest = false)
                    if (random.nextFloat() < 0.5f) car(middle - 18f, at - 2.7f, eastWest = true)
                }
            }
            for (other in lines) if (abs(at) < 130f && abs(other) < 130f) {
                for (side in listOf(-1f, 1f)) crossing(other + side * (HALF_ROAD + 1.8f), at)
            }
        }
    }

    private fun sidewalk(x: Float, z: Float) {
        val half = BLOCK / 2f - HALF_ROAD
        b.addBox(b.ground, x - half, 0f, z - half, x + half, WALK_Y, z + half, PAVING, Finish.ASPHALT, foot = 0.8f)
        // Trees along the curb, where the inner blocks have people to enjoy them.
        if (abs(x) > 100f || abs(z) > 100f) return
        for (at in listOf(-22f, 0f, 22f)) {
            tree(x + at, z - half + 1.6f, 5.4f, 1.6f)
            tree(x + at, z + half - 1.6f, 5.4f, 1.6f)
        }
    }

    /** The open square: grass, paths, trees, benches and a fountain. */
    private fun square() {
        val half = BLOCK / 2f - HALF_ROAD
        b.addBox(b.ground, -half, 0f, -half, half, WALK_Y * 0.3f, half, PAVING, Finish.ASPHALT)
        for (sx in listOf(-1f, 1f)) for (sz in listOf(-1f, 1f)) {
            val x0 = minOf(sx * 4f, sx * 30f)
            val z0 = minOf(sz * 4f, sz * 30f)
            b.addBox(b.ground, x0, 0f, z0, x0 + 26f, WALK_Y, z0 + 26f, Color(0xFF7C9E54), Finish.GRASS)
            mark(x0, z0, x0 + 26f, z0 + 26f, Color(0xFF7C9E54))
            for ((x, z) in listOf(11f to 24f, 25f to 25f, 25f to 11f)) tree(sx * x, sz * z, 5.5f + random.nextFloat() * 2f, 2f + random.nextFloat() * 0.6f)
            bench(sx * 6.5f, sz * 12f, WALK_Y)
        }
        val water = Color(0xFF3FA3C4)
        b.addPillar(ObstacleKind.BUILDING, 0f, 20f, 0f, 0.6f, 3.4f, 3.4f, PAVING)
        b.addDisc(b.solid, 0f, 0.63f, 20f, 3f, water, 14, Finish.GLOSS)
        b.addPillar(ObstacleKind.BUILDING, 0f, 20f, 0.6f, 2.2f, 0.35f, 0.25f, PAVING, sides = 8)
        marks += ChartMark.Disc(0f, 20f, 3.4f, water)
    }

    private fun building(x0: Float, z0: Float, x1: Float, z1: Float, floors: Int, wall: Color, ribbons: Boolean, base: Float = 0f): Float {
        val kind = ObstacleKind.BUILDING
        val top = base + floors * FLOOR + 0.8f
        b.addSolidBox(kind, x0, base, z0, x1, top, z1, wall, foot = if (base == 0f) 0.75f else 1f)
        b.addSlab(b.solid, x0 + 0.3f, z0 + 0.3f, x1 - 0.3f, z1 - 0.3f, top + 0.02f, ROOF, Finish.ASPHALT)
        for (floor in 0 until floors) {
            val y0 = base + floor * FLOOR + 1.1f
            val y1 = y0 + if (ribbons) 1.9f else 1.6f
            for (way in listOf(-1f, 1f)) {
                val z = if (way > 0f) z1 else z0
                val x = if (way > 0f) x1 else x0
                val glass = tint(GLASS, 0.8f + 0.3f * random.nextFloat())
                if (ribbons) {
                    paneZ(x0 + 0.7f, x1 - 0.7f, y0, y1, z, way, glass)
                    paneX(z0 + 0.7f, z1 - 0.7f, y0, y1, x, way, glass)
                } else {
                    panes(x0, x1) { a, c -> paneZ(a, c, y0, y1, z, way, glass) }
                    panes(z0, z1) { a, c -> paneX(a, c, y0, y1, x, way, glass) }
                }
            }
        }
        mark(x0, z0, x1, z1, tint(wall, 0.9f))
        return top
    }

    private fun panes(from: Float, to: Float, add: (Float, Float) -> Unit) {
        val count = ((to - from - 1.2f) / 3.4f).toInt().coerceAtLeast(1)
        val step = (to - from - 1.2f) / count
        for (i in 0 until count) {
            val middle = from + 0.6f + (i + 0.5f) * step
            add(middle - 0.95f, middle + 0.95f)
        }
    }

    private fun paneZ(x0: Float, x1: Float, y0: Float, y1: Float, wall: Float, way: Float, color: Color) {
        val z = wall + way * 0.04f
        b.push(b.solid, listOf(Vec3(x0, y0, z), Vec3(x1, y0, z), Vec3(x1, y1, z), Vec3(x0, y1, z)), Vec3(0f, 0f, way), color, Finish.GLOSS)
    }

    private fun paneX(z0: Float, z1: Float, y0: Float, y1: Float, wall: Float, way: Float, color: Color) {
        val x = wall + way * 0.04f
        b.push(b.solid, listOf(Vec3(x, y0, z0), Vec3(x, y0, z1), Vec3(x, y1, z1), Vec3(x, y1, z0)), Vec3(way, 0f, 0f), color, Finish.GLOSS)
    }

    /** What stands on a roof, kept to the north side, so the south half stays open. */
    private fun roofThings(x0: Float, z0: Float, x1: Float, z1: Float, top: Float, rail: Color) {
        val kind = ObstacleKind.BUILDING
        for ((a, c, d, e) in listOf(
            listOf(x0, z0, x1, z0 + 0.3f), listOf(x0, z1 - 0.3f, x1, z1),
            listOf(x0, z0 + 0.3f, x0 + 0.3f, z1 - 0.3f), listOf(x1 - 0.3f, z0 + 0.3f, x1, z1 - 0.3f),
        )) b.addSolidBox(kind, a, top, c, d, top + 0.7f, e, rail)
        val z = z1 - 3.6f
        b.addSolidBox(kind, x0 + 2f, top, z - 1.6f, x0 + 5.5f, top + 2.6f, z + 1.6f, tint(rail, 0.9f))
        repeat(((x1 - x0 - 9f) / 3.4f).toInt().coerceIn(1, 4)) { i ->
            val x = x0 + 8f + i * 3.4f
            b.addSolidBox(kind, x, top + 0.2f, z - 0.9f, x + 2.2f, top + 1.4f, z + 0.9f, UNIT, Finish.PAINT)
        }
    }

    private fun tower(x: Float, z: Float, tall: Boolean) {
        val wall = TOWERS[random.nextInt(TOWERS.size)]
        val podium = building(x - 28f, z - 28f, x + 28f, z + 28f, 2, tint(wall, 0.92f), ribbons = true)
        val floors = (if (tall) 17 else 11) + random.nextInt(10)
        val half = 13f + random.nextFloat() * 3f
        val top = building(x - half, z - half, x + half, z + half, floors, wall, ribbons = true, base = podium)
        roofThings(x - half, z - half, x + half, z + half, top, wall)
        if (tall) {
            b.addSolidBox(ObstacleKind.BUILDING, x + 5f, top, z + 5f, x + 5.3f, top + 9f, z + 5.3f, STEEL)
        } else {
            helipad(x, z - 5f, top + 0.035f)
        }
    }

    private fun helipad(x: Float, z: Float, y: Float) {
        b.addDisc(b.solid, x, y, z, 5f, Color(0xFF3B5B4C), 20)
        b.addDisc(b.solid, x, y + 0.02f, z, 4.4f, Color(0xFF4A6E5D), 20)
        for ((x0, z0, x1, z1) in listOf(
            listOf(-1.3f, -1.6f, -0.8f, 1.6f), listOf(0.8f, -1.6f, 1.3f, 1.6f), listOf(-0.8f, -0.25f, 0.8f, 0.25f),
        )) b.addSlab(b.solid, x + x0, z + z0, x + x1, z + z1, y + 0.045f, TRIM)
    }

    /** Four blocks of flats with two alleys between them, crossing in the middle. */
    private fun fourHouses(x: Float, z: Float) {
        for (sx in listOf(-1f, 1f)) for (sz in listOf(-1f, 1f)) {
            val x0 = if (sx < 0f) x - 28f else x + 2.6f
            val z0 = if (sz < 0f) z - 28f else z + 2.6f
            val wall = FACADES[random.nextInt(FACADES.size)]
            val top = building(x0, z0, x0 + 25.4f, z0 + 25.4f, 3 + random.nextInt(6), wall, ribbons = false)
            roofThings(x0, z0, x0 + 25.4f, z0 + 25.4f, top, tint(wall, 0.88f))
        }
    }

    private fun twoSlabs(x: Float, z: Float, eastWest: Boolean) {
        for (side in listOf(-1f, 1f)) {
            val near = if (side < 0f) -28f else 4f
            val wall = FACADES[random.nextInt(FACADES.size)]
            val floors = 5 + random.nextInt(8)
            val (x0, z0) = if (eastWest) x - 28f to z + near else x + near to z - 28f
            val (x1, z1) = if (eastWest) x + 28f to z0 + 24f else x0 + 24f to z + 28f
            val top = building(x0, z0, x1, z1, floors, wall, ribbons = random.nextBoolean())
            roofThings(x0, z0, x1, z1, top, tint(wall, 0.88f))
        }
    }

    /** Bare floors on columns, with a tower crane beside them. */
    private fun buildingSite(x: Float, z: Float) {
        val kind = ObstacleKind.BUILDING
        val concrete = Color(0xFFB4B1AA)
        b.addSlab(b.ground, x - 29f, z - 29f, x + 29f, z + 29f, WALK_Y + 0.03f, Color(0xFFB59A7A), Finish.ASPHALT)
        for (floor in 1..5) {
            val y = floor * 4f
            b.addSolidBox(kind, x - 24f, y - 0.35f, z - 20f, x + 6f, y, z + 10f, concrete)
            for (cx in listOf(-23f, -9.5f, 4f)) for (cz in listOf(-19f, -5.5f, 8f)) {
                b.addSolidBox(kind, x + cx, y - 4f, z + cz, x + cx + 0.7f, y - 0.35f, z + cz + 0.7f, tint(concrete, 0.9f))
            }
        }
        mark(x - 24f, z - 20f, x + 6f, z + 10f, concrete)
        crane(x + 16f, z + 16f, 52f)
    }

    private fun crane(x: Float, z: Float, height: Float) {
        val kind = ObstacleKind.CRANE
        val yellow = Color(0xFFE8B02E)
        b.addSolidBox(kind, x - 2.2f, 0f, z - 2.2f, x + 2.2f, 1f, z + 2.2f, Color(0xFFB4B1AA))
        for (sx in listOf(-0.9f, 0.78f)) for (sz in listOf(-0.9f, 0.78f)) {
            b.addSolidBox(kind, x + sx, 1f, z + sz, x + sx + 0.12f, height, z + sz + 0.12f, yellow, Finish.PAINT)
        }
        var y = 2f
        while (y < height) {
            b.addSolidBox(kind, x - 0.9f, y, z - 0.9f, x + 0.9f, y + 0.1f, z - 0.78f, yellow, Finish.PAINT)
            b.addSolidBox(kind, x - 0.9f, y, z + 0.78f, x + 0.9f, y + 0.1f, z + 0.9f, yellow, Finish.PAINT)
            b.addSolidBox(kind, x - 0.9f, y + 0.9f, z - 0.78f, x - 0.78f, y + 1f, z + 0.78f, yellow, Finish.PAINT)
            b.addSolidBox(kind, x + 0.78f, y + 0.9f, z - 0.78f, x + 0.9f, y + 1f, z + 0.78f, yellow, Finish.PAINT)
            y += 1.8f
        }
        b.addSolidBox(kind, x + 1f, height - 2.4f, z - 0.8f, x + 2.6f, height - 0.4f, z + 0.8f, Color(0xFFE9EAEA), Finish.PAINT)
        // The arm reaches west over the site, and the short end carries the weights.
        val arm0 = x - 40f
        val arm1 = x + 13f
        for (side in listOf(-0.6f, 0.5f)) b.addSolidBox(kind, arm0, height, z + side, arm1, height + 0.12f, z + side + 0.1f, yellow, Finish.PAINT)
        b.addSolidBox(kind, arm0, height + 1.1f, z - 0.05f, arm1 - 8f, height + 1.2f, z + 0.05f, yellow, Finish.PAINT)
        var a = arm0
        while (a < arm1) {
            b.addSolidBox(kind, a, height, z - 0.5f, a + 0.1f, height + 0.1f, z + 0.5f, yellow, Finish.PAINT)
            if (a < arm1 - 8f) b.addSolidBox(kind, a, height + 0.1f, z - 0.05f, a + 0.1f, height + 1.1f, z + 0.05f, yellow, Finish.PAINT)
            a += 2f
        }
        b.addSolidBox(kind, arm1 - 3.5f, height - 1.6f, z - 0.9f, arm1 - 0.5f, height + 0.4f, z + 0.9f, Color(0xFF8A8C8A))
        val hook = x - 26f
        b.addSolidBox(kind, hook, height - 18f, z - 0.03f, hook + 0.06f, height, z + 0.03f, Color(0xFF22262A))
        b.addSolidBox(kind, hook - 1.4f, height - 19.2f, z - 0.5f, hook + 1.4f, height - 18f, z + 0.5f, Color(0xFFB3352E), Finish.PAINT)
        mark(arm0, z - 0.7f, arm1, z + 0.7f, yellow)
    }

    /** Plain houses past the last street, so the city does not stop at a line. */
    private fun outskirts() {
        repeat(130) {
            val x = random.nextFloat() * 560f - 280f
            val z = random.nextFloat() * 560f - 280f
            val w = 7f + random.nextFloat() * 8f
            val d = 7f + random.nextFloat() * 8f
            val h = 4f + random.nextFloat() * 9f
            val wall = FACADES[random.nextInt(FACADES.size)]
            if (maxOf(abs(x), abs(z)) < CITY_EDGE + 26f) return@repeat
            b.addSolidBox(ObstacleKind.BUILDING, x - w, 0f, z - d, x + w, h, z + d, wall, foot = 0.75f)
            mark(x - w, z - d, x + w, z + d, tint(wall, 0.9f))
        }
    }
}
