package yard.drone.app.ui

import androidx.compose.ui.graphics.Color
import yard.drone.app.physics.ObstacleKind
import kotlin.math.abs

/*
 * Two streets run east to west and two north to south. The block in the middle has back gardens and
 * a green with the pad on it, open from street to street. Everything is square to the streets, so
 * what is drawn and what can be hit are the same boxes.
 */

private const val STREET_Z = 50f
private const val CROSS_X = 80f
private const val ROAD_HALF = 4f

/** How far from the middle of the street the parked cars stand, so that others can pass. */
private const val PARKED = 3.05f
private const val WALK_OUT = 6.2f
private const val EDGE = 150f
private const val GREEN_HALF = 20f
private const val POLE_LINE_Z = STREET_Z + 7f

private val WALLS = listOf(
    0xFFF2EBDD, 0xFFE4CFA9, 0xFFB9C9D3, 0xFFD9DEDB, 0xFFC97F5E, 0xFFEAD9C6, 0xFFA9B99A, 0xFFF4F2EE,
).map { Color(it) }
private val ROOFS = listOf(0xFF9C4A38, 0xFF4E5560, 0xFF6B4A3A, 0xFF7E3B32, 0xFF3F4A4F).map { Color(it) }
private val DOORS = listOf(0xFF7A2E2A, 0xFF2D4F6B, 0xFF33553F, 0xFF4A3428).map { Color(it) }
private val HEDGE = Color(0xFF3C6F35)

internal val neighbourhoodWorld: BuiltWorld by lazy { Neighbourhood().build() }

private class Neighbourhood : Scenery(2026) {
    fun build(): BuiltWorld {
        b.addLand(Color(0xFF6C8F4C), Color(0xFF5E8258))
        streets()
        houses()
        green()
        powerLine()
        woods()
        b.addPad(b.solid)
        return BuiltWorld(
            ground = b.ground,
            solid = b.solid,
            obstacles = b.obstacles,
            lamps = b.lamps,
            note = "Streets of houses around a green. Mind the power line on the north street.",
            chartFill = Color(0xFF7EAF55),
            chartSky = Color(0xFFB7D4EA),
            marks = marks + padMarks(),
        )
    }

    private fun streets() {
        for (z in listOf(-STREET_Z, STREET_Z)) {
            b.addSlab(b.ground, -EDGE, z - ROAD_HALF, EDGE, z + ROAD_HALF, ROAD_Y, ASPHALT, Finish.ASPHALT)
            mark(-EDGE, z - ROAD_HALF, EDGE, z + ROAD_HALF, ASPHALT)
            dashes(-EDGE, EDGE) { a, c -> b.addSlab(b.ground, a, z - 0.07f, c, z + 0.07f, PAINT_Y, TRIM) }
            for (side in listOf(-1f, 1f)) {
                val near = z + side * ROAD_HALF
                val far = z + side * WALK_OUT
                stretches { x0, x1 -> b.addBox(b.ground, x0, 0f, minOf(near, far), x1, WALK_Y, maxOf(near, far), PAVING, Finish.PAVING, foot = 0.8f) }
            }
            for (x in listOf(-CROSS_X, CROSS_X)) {
                for (side in listOf(-1f, 1f)) crossing(x + side * (ROAD_HALF + 1.6f), z)
            }
        }
        for (x in listOf(-CROSS_X, CROSS_X)) {
            for ((z0, z1) in listOf(
                -EDGE to -STREET_Z - ROAD_HALF,
                -STREET_Z + ROAD_HALF to STREET_Z - ROAD_HALF,
                STREET_Z + ROAD_HALF to EDGE,
            )) {
                b.addSlab(b.ground, x - ROAD_HALF, z0, x + ROAD_HALF, z1, ROAD_Y, ASPHALT, Finish.ASPHALT)
                mark(x - ROAD_HALF, z0, x + ROAD_HALF, z1, ASPHALT)
                dashes(z0 + 2f, z1 - 2f) { a, c -> b.addSlab(b.ground, x - 0.07f, a, x + 0.07f, c, PAINT_Y, TRIM) }
                val from = if (z0 > -EDGE) z0 + WALK_OUT - ROAD_HALF else z0
                val to = if (z1 < EDGE) z1 - WALK_OUT + ROAD_HALF else z1
                for (side in listOf(-1f, 1f)) {
                    val near = x + side * ROAD_HALF
                    val far = x + side * WALK_OUT
                    b.addBox(b.ground, minOf(near, far), 0f, from, maxOf(near, far), WALK_Y, to, PAVING, Finish.PAVING, foot = 0.8f)
                }
            }
        }
        for (z in listOf(-STREET_Z - 5.6f, STREET_Z - 5.6f)) {
            for (x in listOf(-125f, -100f, -57f, -24f, 24f, 57f, 100f, 125f)) streetLight(x, z)
        }
        for ((i, x) in listOf(-112f, -63f, -41f, 35f, 58f, 121f).withIndex()) {
            car(x, if (i % 2 == 0) STREET_Z + PARKED else STREET_Z - PARKED, eastWest = true)
            car(-x + 6f, if (i % 2 == 0) -STREET_Z - PARKED else -STREET_Z + PARKED, eastWest = true)
        }
    }

    /** The sidewalk along a street, broken where the cross streets come in. */
    private fun stretches(add: (Float, Float) -> Unit) {
        add(-EDGE, -CROSS_X - ROAD_HALF)
        add(-CROSS_X + ROAD_HALF, CROSS_X - ROAD_HALF)
        add(CROSS_X + ROAD_HALF, EDGE)
    }

    private fun houses() {
        val inner = listOf(-134f, -116f, -98f, -66f, -48f, -30f, 30f, 48f, 66f, 98f, 116f, 134f)
        val outer = (inner + listOf(-10f, 10f)).sorted()
        for ((row, front) in listOf(inner to 1f, outer to -1f)) {
            for ((i, x) in row.withIndex()) {
                val first = i == 0 || x - row[i - 1] > 25f
                // The two rows of a street look at each other, so the south street is the north one turned.
                lot(x, STREET_Z, front, first)
                lot(x, -STREET_Z, -front, first)
            }
        }
        // The fence between the back gardens in the middle of each block.
        for ((x0, x1) in listOf(-143f to -89f, -75f to -21f, 21f to 75f, 89f to 143f)) fence(x0, 0f, x1, 0f)
    }

    /**
     * A house, its front path, driveway and back garden. [streetZ] is the street that it faces, and
     * [first] says that there is no garden next to it on the west.
     */
    private fun lot(x: Float, streetZ: Float, front: Float, first: Boolean) {
        // Distances from the middle of the street, going back through the house.
        fun z(back: Float) = streetZ - front * back
        val half = 8.8f
        val wide = 4.2f + random.nextFloat() * 0.9f
        val near = 16.5f + random.nextFloat() * 2f
        val far = near + 7.5f + random.nextFloat() * 1.5f
        val floors = if (random.nextFloat() < 0.55f) 2 else 1
        val wall = WALLS[random.nextInt(WALLS.size)]
        val roof = ROOFS[random.nextInt(ROOFS.size)]
        val garageSide = if (random.nextBoolean()) 1f else -1f
        val houseX = x - garageSide * 1.9f
        val eaves = 2.75f * floors + 0.25f
        val cladding = when {
            wall.red > wall.blue + 0.3f -> Finish.BRICK
            (x * 7f + streetZ).toInt() % 3 != 0 -> Finish.SIDING
            else -> Finish.MATTE
        }

        fun slab(x0: Float, b0: Float, x1: Float, b1: Float, y: Float, color: Color, finish: Finish = Finish.MATTE) =
            b.addSlab(b.ground, minOf(x0, x1), minOf(z(b0), z(b1)), maxOf(x0, x1), maxOf(z(b0), z(b1)), y, color, finish)

        fun solid(
            kind: ObstacleKind, x0: Float, y0: Float, b0: Float, x1: Float, y1: Float, b1: Float,
            color: Color, finish: Finish = Finish.MATTE, foot: Float = 1f,
        ) = b.addSolidBox(kind, minOf(x0, x1), y0, minOf(z(b0), z(b1)), maxOf(x0, x1), y1, maxOf(z(b0), z(b1)), color, finish, foot)

        slab(x - half, WALK_OUT, x + half, STREET_Z, LAWN_Y, tint(Color(0xFF78994F), 0.92f + random.nextFloat() * 0.16f), Finish.GRASS)

        val house = ObstacleKind.HOUSE
        solid(house, houseX - wide, 0f, near, houseX + wide, eaves, far, wall, cladding, foot = 0.72f)
        val over = 0.45f
        val ridgeNorth = random.nextFloat() < 0.4f
        val span = if (ridgeNorth) wide + over else (far - near) / 2f + over
        b.addGable(
            house,
            houseX - wide - over, minOf(z(near - over), z(far + over)),
            houseX + wide + over, maxOf(z(near - over), z(far + over)),
            eaves - 0.12f, eaves + span * (0.55f + random.nextFloat() * 0.15f),
            roof, wall, over, ridgeNorth, cladding,
        )
        if (!ridgeNorth) {
            solid(house, houseX - wide * 0.6f, eaves, far - 2.6f, houseX - wide * 0.6f + 0.8f, eaves + span * 0.75f + 0.7f, far - 1.9f, Color(0xFF9A5B48), Finish.BRICK)
        }
        mark(houseX - wide, minOf(z(near), z(far)), houseX + wide, maxOf(z(near), z(far)), roof)

        // Door, step and windows. They stand a few centimeters out of the wall, inside its reach.
        solid(house, houseX - 0.55f, 0f, near - 0.04f, houseX + 0.55f, 2.15f, near, DOORS[random.nextInt(DOORS.size)], Finish.PAINT)
        solid(house, houseX - 1.1f, 0f, near - 1.1f, houseX + 1.1f, 0.16f, near, PAVING)
        solid(house, houseX - 1.2f, 2.4f, near - 1.2f, houseX + 1.2f, 2.52f, near, TRIM)
        for (post in listOf(-1.05f, 0.95f)) {
            solid(house, houseX + post, 0.16f, near - 1.1f, houseX + post + 0.1f, 2.4f, near - 1f, TRIM)
        }
        solid(house, houseX - 0.12f, 2.28f, near - 0.62f, houseX + 0.12f, 2.4f, near - 0.38f, Color(0xFFFFE2A8), Finish.LAMP)
        for (floor in 0 until floors) {
            val sill = 0.95f + 2.75f * floor
            for (at in listOf(-wide + 1.35f, 0f, wide - 1.35f)) {
                if (at != 0f || floor > 0) window(houseX + at, sill, z(near), front)
                window(houseX + at, sill, z(far), -front)
            }
            for (way in listOf(-1f, 1f)) {
                if (way == garageSide && floor == 0) continue
                sideWindow(houseX + way * wide, sill, z((near + far) / 2f), way)
            }
        }

        val garage0 = houseX + garageSide * wide
        val garage1 = garage0 + garageSide * 3.3f
        solid(house, garage0, 0f, near + 1.2f, garage1, 2.5f, near + 6.8f, wall, cladding, foot = 0.72f)
        solid(house, garage0, 2.5f, near + 0.95f, garage1 + garageSide * 0.25f, 2.68f, near + 7.05f, roof)
        solid(house, garage0 + garageSide * 0.35f, 0f, near + 1.16f, garage1 - garageSide * 0.35f, 2.1f, near + 1.2f, TRIM, Finish.SIDING)
        mark(minOf(garage0, garage1), minOf(z(near + 1.2f), z(near + 6.8f)), maxOf(garage0, garage1), maxOf(z(near + 1.2f), z(near + 6.8f)), roof)
        slab(garage0 + garageSide * 0.2f, ROAD_HALF, garage1 - garageSide * 0.1f, near + 1.2f, WALK_Y + 0.03f, Color(0xFFABA79E), Finish.ASPHALT)
        slab(houseX - 0.6f, WALK_OUT, houseX + 0.6f, near - 1.1f, PATH_Y, PAVING, Finish.PAVING)
        if (random.nextFloat() < 0.55f) car((garage0 + garage1) / 2f, z(near - 3.4f), eastWest = false)

        // Hedge or low flower bed at the front, on the side away from the driveway.
        val bed = houseX - garageSide * 0.9f
        val bedEnd = x - garageSide * half
        if (random.nextFloat() < 0.5f) {
            solid(ObstacleKind.HEDGE, bed, 0f, WALK_OUT + 0.7f, bedEnd, 0.95f, WALK_OUT + 1.5f, HEDGE, Finish.GRASS, foot = 0.6f)
        } else {
            tree((bed + bedEnd) / 2f, z(10.5f), 3.6f + random.nextFloat() * 1.6f, 1.5f + random.nextFloat() * 0.5f)
        }

        backGarden(x, half, far, first, ::z)
    }

    private fun backGarden(x: Float, half: Float, far: Float, first: Boolean, z: (Float) -> Float) {
        // Neighbours share a fence, so each lot puts up its east side and only the first its west side.
        for (at in if (first) listOf(x - half - 0.1f, x + half + 0.1f) else listOf(x + half + 0.1f)) {
            fence(at, minOf(z(far), z(50f)), at, maxOf(z(far), z(50f)))
        }
        val deep = far + 4.5f
        when (random.nextInt(4)) {
            0 -> {
                val x0 = x - 3.6f
                val x1 = x + 2.6f
                val z0 = minOf(z(deep + 2f), z(deep + 6.4f))
                b.addSlab(b.ground, x0 - 0.7f, z0 - 0.7f, x1 + 0.7f, z0 + 5.1f, PATH_Y, PAVING, Finish.PAVING)
                b.addSlab(b.ground, x0, z0, x1, z0 + 4.4f, PAINT_Y, Color(0xFF3FA3C4), Finish.GLOSS)
                mark(x0, z0, x1, z0 + 4.4f, Color(0xFF3FA3C4))
            }
            1 -> {
                val zc = z(44f)
                b.addSolidBox(ObstacleKind.BUILDING, x + 3.2f, 0f, zc - 1.4f, x + 6.6f, 2.1f, zc + 1.4f, WOOD, Finish.PLANKS, foot = 0.7f)
                b.addGable(ObstacleKind.BUILDING, x + 2.9f, zc - 1.7f, x + 6.9f, zc + 1.7f, 2f, 3f, Color(0xFF4E5560), WOOD, 0.3f, ridgeNorth = false, Finish.PLANKS)
            }
            else -> tree(x + 4.6f, z(43f), 4f + random.nextFloat() * 2.4f, 1.8f + random.nextFloat() * 0.7f)
        }
        if (random.nextFloat() < 0.75f) tree(x - 5.6f, z(43.5f), 4.2f + random.nextFloat() * 3f, 1.7f + random.nextFloat() * 0.8f)
        b.addSlab(b.ground, x - 4f, minOf(z(far), z(far + 3f)), x + 2.5f, maxOf(z(far), z(far + 3f)), PATH_Y, Color(0xFFB59A7A), Finish.PLANKS)
    }

    /** The open middle: the pad, a path from street to street, trees, benches and a playground. */
    private fun green() {
        val end = STREET_Z - WALK_OUT
        val path = Color(0xFFD3C19C)
        b.addSlab(b.ground, -GREEN_HALF, -end, GREEN_HALF, end, LAWN_Y, Color(0xFF7C9E54), Finish.GRASS)
        b.addSlab(b.ground, -1.1f, 1.6f, 1.1f, end, PATH_Y, path, Finish.ASPHALT)
        b.addSlab(b.ground, -1.1f, -end, 1.1f, -1.6f, PATH_Y, path, Finish.ASPHALT)
        b.addSlab(b.ground, 1.6f, -1.1f, 12f, 1.1f, PATH_Y, path, Finish.ASPHALT)
        mark(-1.1f, -end, 1.1f, end, path)
        mark(1.1f, -1.1f, 12f, 1.1f, path)
        for ((x, z) in listOf(
            -16f to 9f, -12.5f to 19f, -17f to 30f, 16f to 21f, 12f to 33f, 17f to 40f, -11f to 39f,
            -17f to -9f, -14f to -22f, -16.5f to -36f, 16f to -17f, 13f to -29f, 17f to -39f,
        )) tree(x, z, 4.4f + random.nextFloat() * 2.8f, 1.9f + random.nextFloat() * 0.9f)
        for (z in listOf(14f, 28f, -20f, -34f)) bench(2.1f, z)
        playground(15f, 5f)
    }

    private fun playground(x: Float, z: Float) {
        val kind = ObstacleKind.PLAYGROUND
        val red = Color(0xFFD1493B)
        val blue = Color(0xFF2F73B8)
        val yellow = Color(0xFFF0B93A)
        b.addSlab(b.ground, x - 4.6f, z - 3.2f, x + 4.4f, z + 4.4f, PATH_Y, Color(0xFFE0C98F), Finish.ASPHALT)
        mark(x - 4.6f, z - 3.2f, x + 4.4f, z + 4.4f, Color(0xFFE0C98F))
        for (px in listOf(1.2f, 2.9f)) for (pz in listOf(-0.9f, 0.8f)) {
            b.addSolidBox(kind, x + px, 0f, z + pz, x + px + 0.1f, 2.7f, z + pz + 0.1f, blue, Finish.PAINT)
        }
        b.addSolidBox(kind, x + 1.2f, 1.3f, z - 0.9f, x + 3f, 1.4f, z + 0.9f, yellow, Finish.PAINT)
        b.addGable(kind, x + 0.9f, z - 1.2f, x + 3.3f, z + 1.2f, 2.65f, 3.5f, red, yellow, 0.2f, ridgeNorth = false)
        // The slide runs down in short stretches, so that what can be hit follows its slope.
        for (i in 0 until 6) {
            val from = Vec3(x + 1.2f - 0.5f * i, 1.34f - 0.2f * i, z)
            val to = Vec3(x + 0.7f - 0.5f * i, 1.14f - 0.2f * i, z)
            b.addBar(kind, from, to, 0.05f, yellow)
            for (side in listOf(-0.3f, 0.3f)) {
                b.addBar(kind, from.copy(z = z + side), to.copy(z = z + side), 0.07f, red)
            }
        }
        // A swing: two pairs of legs, a bar, and two seats.
        for (px in listOf(-3.6f, 0.6f)) {
            b.addSolidBox(kind, x + px, 0f, z + 2.6f, x + px + 0.1f, 2.3f, z + 2.7f, blue, Finish.PAINT)
        }
        b.addSolidBox(kind, x - 3.6f, 2.3f, z + 2.6f, x + 0.7f, 2.4f, z + 2.7f, blue, Finish.PAINT)
        for (seat in listOf(-2.5f, -0.7f)) {
            b.addSolidBox(kind, x + seat, 0.5f, z + 2.5f, x + seat + 0.5f, 0.55f, z + 2.8f, red, Finish.PAINT)
            for (rope in listOf(0.02f, 0.46f)) {
                b.addSolidBox(kind, x + seat + rope, 0.55f, z + 2.64f, x + seat + rope + 0.02f, 2.3f, z + 2.66f, STEEL)
            }
        }
    }

    private fun powerLine() {
        val top = 8.6f
        val stops = listOf(-145f, -116.7f, -88.3f, -60f, -30f, 0f, 30f, 60f, 88.3f, 116.7f, 145f)
        for (x in stops) {
            b.addSolidBox(ObstacleKind.POLE, x - 0.14f, 0f, POLE_LINE_Z - 0.14f, x + 0.14f, top + 0.5f, POLE_LINE_Z + 0.14f, WOOD, foot = 0.7f)
            b.addSolidBox(ObstacleKind.POLE, x - 0.07f, top - 0.2f, POLE_LINE_Z - 1.1f, x + 0.07f, top - 0.04f, POLE_LINE_Z + 1.1f, WOOD)
            marks += ChartMark.Disc(x, POLE_LINE_Z, 0.6f, Color(0xFF3A2C20))
        }
        for ((x0, x1) in stops.zipWithNext()) {
            for (across in listOf(-0.95f, 0f, 0.95f)) {
                val height = if (across == 0f) top + 0.4f else top
                fun at(i: Int): Vec3 {
                    val t = i / 8f
                    return Vec3(x0 + (x1 - x0) * t, height - 4f * 0.8f * t * (1f - t), POLE_LINE_Z + across)
                }
                for (i in 0 until 8) b.addBar(ObstacleKind.POWER_LINE, at(i), at(i + 1), 0.03f, Color(0xFF22262A))
            }
        }
    }

    /** Trees past the last gardens, thinner toward the houses. */
    private fun woods() {
        repeat(150) {
            val north = if (random.nextBoolean()) 1f else -1f
            val x = random.nextFloat() * 330f - 165f
            val z = north * (104f + random.nextFloat() * random.nextFloat() * 70f + random.nextFloat() * 12f)
            if (abs(abs(x) - CROSS_X) < WALK_OUT + 3f) return@repeat
            if (random.nextFloat() < 0.55f) fir(x, z, 6.5f + random.nextFloat() * 5.5f)
            else tree(x, z, 5.5f + random.nextFloat() * 3.5f, 2.3f + random.nextFloat())
        }
    }
}
