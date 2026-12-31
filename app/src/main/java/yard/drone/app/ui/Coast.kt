package yard.drone.app.ui

import androidx.compose.ui.graphics.Color
import yard.drone.app.physics.HeightField
import yard.drone.app.physics.ObstacleKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/*
 * The pad is on top of the cliffs, with the sea to the north. A lighthouse stands on a headland to the
 * east, and a beach lies in a bay to the west. Two rock arches stand in the water.
 */

private const val SEA_Y = -17f
private const val BAY_X = -135f
private const val HEAD_X = 105f
private const val HEAD_Z = 70f

private val TURF = Color(0xFF7FA052)
private val HEATH = Color(0xFF6C8A4B)
private val CLIFF = Color(0xFFB9A88C)
private val BEACH = Color(0xFFE3D2A2)
private val SEA = Color(0xFF1B5C7C)
private val SHALLOWS = Color(0xFF5FB0A8)

internal val coastWorld: BuiltWorld by lazy { Coast().build() }

private class Coast : Scenery(404) {
    private val land = HeightField(-450.0, -300.0, 6.0, 150, 100, SEA_Y.toDouble()) { e, n ->
        heightAt(e.toFloat(), n.toFloat()).toDouble()
    }

    private fun y(x: Float, z: Float) = land.height(x.toDouble(), z.toDouble()).toFloat()

    fun build(): BuiltWorld {
        b.addHills(TURF, Color(0xFF5C7F50)) { angle -> sin(angle) > -0.12f }
        b.addTerrain(land, ::colorAt) { steep -> if (steep > 0.25f) Finish.ROCK else Finish.GRASS }
        // Fine squares where the shore is, then the open sea around them.
        b.addWater(land, -450f, -100f, 450f, 300f, 10f, SHALLOWS, SEA, 4f)
        for ((x0, z0, x1, z1) in listOf(
            listOf(-2400f, -100f, -450f, 2400f), listOf(450f, -100f, 2400f, 2400f), listOf(-450f, 300f, 450f, 2400f),
        )) b.addSlab(b.water, x0, z0, x1, z1, SEA_Y, SEA)
        chart()
        lighthouse()
        arch(-22f, 128f, 13f, 4.2f, alongX = true)
        arch(52f, 158f, 11f, 3.8f, alongX = false)
        stacks()
        beach()
        fishingBoat(-70f, 150f)
        fishingBoat(150f, 165f)
        cliffPath()
        trees()
        b.addPad(b.solid)
        return BuiltWorld(
            ground = b.ground,
            solid = b.solid,
            obstacles = b.obstacles,
            note = "Cliffs above the sea. Two rock arches stand off the coast, wide enough to fly through.",
            chartFill = TURF,
            chartSky = Color(0xFFB7D4EA),
            marks = marks + padMarks(),
            terrain = land,
            water = b.water,
            waterLevel = SEA_Y,
            mirrorHeight = 4f,
            tourRadius = 130f,
            tourHeight = 48f,
        )
    }

    /** Where the cliff ends and the sea begins, north of the pad. */
    private fun shore(x: Float): Float {
        val head = (x - HEAD_X) / 34f
        val bay = (x - BAY_X) / 58f
        return 58f + 9f * sin(x / 31f) + 5f * sin(x / 11f + 1f) + 40f * exp(-head * head) - 26f * exp(-bay * bay)
    }

    private fun bay(x: Float): Float {
        val d = (x - BAY_X) / 48f
        return exp(-d * d * d * d)
    }

    private fun heightAt(x: Float, z: Float): Float {
        val roll = 1.6f * sin(x * 0.03f + 0.6f) * sin(z * 0.035f) + 0.8f * sin(x * 0.08f) * sin(z * 0.07f + 1f)
        val inland = 13f * smooth(60f, 270f, -z) * (0.75f + 0.25f * sin(x * 0.015f))
        var top = (roll + inland) * smooth(12f, 34f, hypot(x, z))
        top = mix(top, 3f, smooth(26f, 12f, hypot(x - HEAD_X, z - HEAD_Z)))
        val out = z - shore(x)
        val bed = SEA_Y - 2f - 0.05f * out.coerceIn(0f, 120f)
        val cliff = mix(top, bed, smooth(-7f, 5f, out))
        val sand = SEA_Y - 0.17f * out.coerceIn(-34f, 60f) + 0.004f * (-34f - out).coerceIn(0f, 60f) * (-34f - out).coerceIn(0f, 60f)
        val beach = minOf(sand, max(top, SEA_Y + 1f))
        val h = mix(cliff, beach, bay(x))
        // Past the south edge the hills take over at this height.
        return mix(h, max(h, 0f), smooth(-262f, -296f, z))
    }

    private fun colorAt(x: Float, z: Float, h: Float, steep: Float): Color {
        val patch = 0.95f + 0.07f * sin(x * 0.12f + 2f * sin(z * 0.06f)) * sin(z * 0.1f)
        val grass = tint(blend(TURF, HEATH, smooth(2f, 14f, h)), patch)
        val rock = tint(CLIFF, 0.9f + 0.1f * sin(h * 1.3f + x * 0.05f))
        val sandy = blend(grass, BEACH, bay(x) * smooth(-7f, -11f, h))
        val dry = blend(sandy, rock, smooth(0.1f, 0.24f, steep))
        val wet = blend(dry, tint(CLIFF, 0.62f), (1f - bay(x)) * smooth(SEA_Y + 2.5f, SEA_Y + 0.5f, h))
        return blend(wet, tint(BEACH, 0.82f), bay(x) * smooth(SEA_Y + 0.9f, SEA_Y + 0.2f, h))
    }

    private fun chart() {
        val size = 12f
        for (i in -30 until 30) for (j in -4 until 30) {
            val x = i * size
            val z = j * size
            val h = y(x + size / 2f, z + size / 2f)
            if (h < SEA_Y) mark(x, z, x + size, z + size, SEA)
            else if (h < -6f) mark(x, z, x + size, z + size, BEACH)
        }
    }

    private fun lighthouse() {
        val kind = ObstacleKind.LIGHTHOUSE
        val y = y(HEAD_X, HEAD_Z)
        val red = Color(0xFFC23B2E)
        b.addPillar(kind, HEAD_X, HEAD_Z, y - 1f, y + 0.5f, 4.6f, 4.6f, PAVING, sides = 18)
        for (i in 0 until 5) {
            val y0 = y + 0.5f + i * 3.6f
            b.addPillar(kind, HEAD_X, HEAD_Z, y0, y0 + 3.6f, 3f - i * 0.2f, 2.8f - i * 0.2f, if (i % 2 == 0) TRIM else red, sides = 18)
        }
        val gallery = y + 18.5f
        b.addPillar(kind, HEAD_X, HEAD_Z, gallery, gallery + 0.3f, 2.9f, 2.9f, STEEL, sides = 18)
        b.addPillar(kind, HEAD_X, HEAD_Z, gallery + 0.3f, gallery + 2.5f, 1.4f, 1.4f, Color(0xFFF3E39A), Finish.LAMP)
        b.addPillar(kind, HEAD_X, HEAD_Z, gallery + 2.5f, gallery + 3.9f, 1.8f, 0.2f, red)
        marks += ChartMark.Disc(HEAD_X, HEAD_Z, 4f, red)

        val x = HEAD_X - 13f
        val z = HEAD_Z - 9f
        val g = y(x, z)
        val house = ObstacleKind.HOUSE
        b.addSolidBox(house, x - 4f, g - 1.5f, z - 3f, x + 4f, g + 2.8f, z + 3f, TRIM, foot = 0.72f)
        b.addGable(house, x - 4.4f, z - 3.4f, x + 4.4f, z + 3.4f, g + 2.7f, g + 4.9f, Color(0xFF4E5560), TRIM, 0.4f, ridgeNorth = false)
        b.addSolidBox(house, x - 0.5f, g, z - 3.04f, x + 0.5f, g + 2.1f, z - 3f, red, Finish.PAINT)
        for (at in listOf(-2.5f, 2.5f)) {
            window(x + at, g + 0.9f, z - 3f, -1f)
            window(x + at, g + 0.9f, z + 3f, 1f)
        }
        mark(x - 4f, z - 3f, x + 4f, z + 3f, Color(0xFF4E5560))
    }

    private fun rock(x: Float, y: Float, z: Float, r: Float) {
        val color = tint(CLIFF, 0.82f + 0.16f * random.nextFloat())
        b.addClump(ObstacleKind.ROCK, x, y, z, r, color, Random((x * 131f + y * 17f + z * 71f).toInt()), Finish.ROCK)
        // As many as the shape of a rock once took, so that everything placed after it stays where it was.
        repeat(49) { random.nextFloat() }
    }

    /** Boulders in a half circle over the water. The way through runs north when the arch stands [alongX]. */
    private fun arch(x: Float, z: Float, radius: Float, thick: Float, alongX: Boolean) {
        // [across] is the way through, [side] the way the arch spans.
        fun put(side: Float, across: Float, up: Float, r: Float) =
            rock(if (alongX) x + side else x + across, up, if (alongX) z + across else z + side, r)
        for (i in 0..16) {
            val a = PI.toFloat() * i / 16f
            // The outside is broken up, and nothing reaches further into the opening.
            val r = thick * (0.82f + 0.4f * random.nextFloat())
            val reach = radius + r - thick
            put(cos(a) * reach, random.nextFloat() * 2f - 1f, SEA_Y - 1f + sin(a) * reach * 1.2f, r)
            if (i % 3 != 1) continue
            val small = thick * (0.45f + 0.25f * random.nextFloat())
            val out = radius + thick * 0.4f
            put(cos(a) * out, thick * (random.nextFloat() - 0.5f) * 1.6f, SEA_Y + sin(a) * out * 1.2f, small)
        }
        for (end in listOf(-1f, 1f)) for (i in 0..2) {
            val a = random.nextFloat() * 6.28f
            val foot = end * (radius + thick * 0.7f)
            val px = (if (alongX) x + foot else x) + cos(a) * 2f
            val pz = (if (alongX) z else z + foot) + sin(a) * 2f
            rock(px, SEA_Y - 0.5f, pz, thick * 0.8f)
            marks += ChartMark.Disc(px, pz, thick, CLIFF)
        }
    }

    private fun stacks() {
        for ((x, z, h) in listOf(Triple(12f, 108f, 13f), Triple(-62f, 104f, 9f), Triple(88f, 142f, 17f), Triple(190f, 100f, 12f))) {
            var up = SEA_Y - 1f
            var r = 4.6f
            while (up < SEA_Y + h) {
                rock(x + random.nextFloat() - 0.5f, up, z + random.nextFloat() - 0.5f, r)
                val a = random.nextFloat() * 6.28f
                rock(x + cos(a) * r * 0.6f, up + r * 0.4f, z + sin(a) * r * 0.6f, r * 0.7f)
                up += r * 0.75f
                r *= 0.88f
            }
            marks += ChartMark.Disc(x, z, 4.6f, CLIFF)
        }
        repeat(46) {
            val x = random.nextFloat() * 520f - 260f
            val z = shore(x) + 3f + random.nextFloat() * 9f
            val r = 0.8f + random.nextFloat() * 1.7f
            if (bay(x) < 0.25f) rock(x, SEA_Y + r * 0.1f, z, r)
        }
    }

    private fun beach() {
        val colors = listOf(0xFFD1493B, 0xFF2F73B8, 0xFFF0B93A, 0xFF3C9A78).map { Color(it) }
        for (i in 0 until 9) {
            val x = BAY_X - 26f + i * 6.5f
            val z = shore(x) - 13f - (i % 3) * 5f
            val g = y(x, z)
            val color = colors[i % colors.size]
            val kind = ObstacleKind.POLE
            b.addSolidBox(kind, x - 0.04f, g - 0.3f, z - 0.04f, x + 0.04f, g + 2.1f, z + 0.04f, TRIM)
            b.addCone(kind, x, z, g + 1.8f, g + 2.5f, 1.5f, color, Finish.PAINT)
            b.addBox(b.ground, x + 0.6f, g - 0.4f, z - 1.8f, x + 1.4f, g + 0.12f, z + 0.1f, colors[(i + 1) % colors.size])
            marks += ChartMark.Disc(x, z, 1.5f, color)
        }
        for (i in 0 until 5) {
            val x = BAY_X - 14f + i * 5f
            val z = shore(x) - 36f
            val g = y(x, z)
            val hut = ObstacleKind.BUILDING
            b.addSolidBox(hut, x - 1.3f, g - 1f, z - 1.4f, x + 1.3f, g + 2.3f, z + 1.4f, colors[i % colors.size], foot = 0.8f)
            b.addGable(hut, x - 1.6f, z - 1.7f, x + 1.6f, z + 1.7f, g + 2.2f, g + 3.4f, TRIM, colors[i % colors.size], 0.3f, ridgeNorth = true)
            b.addSolidBox(hut, x - 0.4f, g, z + 1.4f, x + 0.4f, g + 1.9f, z + 1.43f, TRIM, Finish.PAINT)
        }
    }

    private fun fishingBoat(x: Float, z: Float) {
        val kind = ObstacleKind.BOAT
        val hull = Color(0xFF2E5E9E)
        b.addSolidBox(kind, x - 4.5f, SEA_Y - 0.5f, z - 1.6f, x + 3.5f, SEA_Y + 1.2f, z + 1.6f, hull, Finish.PAINT)
        b.addSolidBox(kind, x + 3.5f, SEA_Y - 0.2f, z - 1f, x + 5f, SEA_Y + 1.5f, z + 1f, hull, Finish.PAINT)
        b.addSolidBox(kind, x - 4.6f, SEA_Y + 1.2f, z - 1.7f, x + 5.1f, SEA_Y + 1.35f, z + 1.7f, TRIM, Finish.PAINT)
        b.addSolidBox(kind, x + 0.4f, SEA_Y + 1.35f, z - 1.1f, x + 2.8f, SEA_Y + 3.4f, z + 1.1f, TRIM, Finish.PAINT)
        b.addSolidBox(kind, x + 0.3f, SEA_Y + 2.4f, z - 1.12f, x + 2.84f, SEA_Y + 3f, z + 1.12f, GLASS, Finish.PANE)
        b.addSolidBox(kind, x - 2.1f, SEA_Y + 1.35f, z - 0.08f, x - 1.94f, SEA_Y + 6.4f, z + 0.08f, STEEL)
        marks += ChartMark.Disc(x, z, 3f, TRIM)
    }

    /** A low fence along the edge north of the pad, benches with a view, and a small car park behind. */
    private fun cliffPath() {
        var x = -45f
        while (x < 60f) {
            val z = minOf(shore(x), shore(x + 3f)) - 11f
            val g = y(x, z)
            b.addSolidBox(ObstacleKind.FENCE, x - 0.07f, g - 0.4f, z - 0.07f, x + 0.07f, g + 1.1f, z + 0.07f, tint(FENCE, 0.8f))
            x += 3f
        }
        for ((bx, bz) in listOf(-14f to 30f, 16f to 28f)) bench(bx, bz, y(bx, bz))
        for (i in 0 until 4) car(-14f + i * 3.2f, -9f, eastWest = false)
        b.addSlab(b.ground, -17f, -12f, -2f, -6f, ROAD_Y, ASPHALT, Finish.ASPHALT)
        mark(-17f, -12f, -2f, -6f, ASPHALT)
    }

    private fun trees() {
        repeat(420) {
            val x = random.nextFloat() * 640f - 320f
            val z = -30f - random.nextFloat() * 240f
            val size = random.nextFloat()
            val pick = random.nextFloat()
            if (pick > 0.12f + 0.75f * smooth(60f, 220f, -z)) return@repeat
            val h = y(x, z)
            if (h < -3f) return@repeat
            if (size < 0.65f) fir(x, z, 6f + size * 6f, h) else tree(x, z, 4f + size * 3f, 1.8f + size, h)
        }
    }
}
