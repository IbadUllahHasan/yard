package yard.drone.app.ui

import androidx.compose.ui.graphics.Color
import yard.drone.app.physics.HeightField
import yard.drone.app.physics.Extent
import yard.drone.app.physics.Obstacle
import yard.drone.app.physics.ObstacleKind
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/*
 * A lake north of the pad, between wooded hills. A creek runs out of its east end, under a bridge,
 * and into a pond. The heights are a formula, so the water's edge is wherever they pass WATER_Y.
 */

private const val WATER_Y = -1.2f
private const val BRIDGE_X = 150f
private const val BRIDGE_Z = 35f
private const val DECK_Y = 5.2f
private const val JETTY_X = 18f

private val GRASS_LOW = Color(0xFF7C9E54)
private val GRASS_HIGH = Color(0xFF5F8748)
private val SAND = Color(0xFFD8C79A)
private val STONE = Color(0xFF9B9A92)
private val BED = Color(0xFF5B6B52)
private val DEEP = Color(0xFF1F5468)
private val SHALLOW = Color(0xFF6E9A82)

internal val lakesideWorld: BuiltWorld by lazy { Lakeside().build() }

private class Lakeside : Scenery(77) {
    private val land = HeightField(-300.0, -300.0, 5.0, 120, 120, WATER_Y.toDouble()) { e, n ->
        heightAt(e.toFloat(), n.toFloat()).toDouble()
    }

    private fun y(x: Float, z: Float) = land.height(x.toDouble(), z.toDouble()).toFloat()

    fun build(): BuiltWorld {
        b.addHills(GRASS_LOW, Color(0xFF557B50))
        b.addTerrain(land, ::colorAt) { steep -> if (steep > 0.25f) Finish.ROCK else Finish.GRASS }
        b.addWater(land, -260f, -120f, 260f, 260f, 5f, SHALLOW, DEEP, 3f)
        chart()
        jetty()
        bridge()
        cabin()
        boats()
        woods()
        for ((x, z) in listOf(6f to 26f, -9f to 27f, 40f to 30f)) bench(x, z, y(x, z))
        b.addPad(b.solid)
        return BuiltWorld(
            ground = b.ground,
            solid = b.solid,
            obstacles = b.obstacles,
            note = "A lake between wooded hills. Try flying under the bridge in the east.",
            chartFill = GRASS_LOW,
            chartSky = Color(0xFFB7D4EA),
            marks = marks + padMarks(),
            terrain = land,
            water = b.water,
            waterLevel = WATER_Y,
            tourRadius = 120f,
            tourHeight = 62f,
        )
    }

    private fun bump(x: Float, z: Float, atX: Float, atZ: Float, wide: Float): Float {
        val d = hypot(x - atX, z - atZ) / wide
        return exp(-d * d)
    }

    private fun heightAt(x: Float, z: Float): Float {
        var h = 0.6f * sin(x * 0.045f + 1f) * sin(z * 0.038f) + 0.35f * sin(x * 0.11f) * sin(z * 0.09f + 2f)
        h += 44f * bump(x, z, -185f, 60f, 70f) + 24f * bump(x, z, -120f, -120f, 55f)
        h += 34f * bump(x, z, 215f, 170f, 62f) + 40f * bump(x, z, 20f, 252f, 58f) + 26f * bump(x, z, -90f, 235f, 45f)
        h += 18f * bump(x, z, 110f, -140f, 55f)
        // The banks that carry the bridge.
        for (side in listOf(-1f, 1f)) h += 5.7f * bump(x, z, BRIDGE_X + side * 23f, BRIDGE_Z, 9f)
        h *= smooth(9f, 28f, hypot(x, z))
        val wet = wet(x, z)
        // The shore slopes for ten meters and then the bed drops away.
        val bed = -1.2f - 0.28f * wet.coerceIn(-14f, 10f)
        h = mix(h, bed, smooth(-12f, 0f, wet))
        h += 5.6f * bump(x, z, -30f, 118f, 13f)
        val edge = maxOf(abs(x), abs(z))
        return h * (1f - smooth(262f, 298f, edge))
    }

    /** How far into the lake, the pond or the creek this is, in meters from the shore. Negative on land. */
    private fun wet(x: Float, z: Float): Float {
        val wobble = 7f * sin(x * 0.05f) + 5f * sin(z * 0.07f + x * 0.03f)
        val lake = 66f - hypot((x + 5f) * 0.6f, z - 112f) + wobble * 0.6f
        val pond = 34f - hypot(x - 190f, z + 45f) + wobble * 0.3f
        val creek = 8f - minOf(
            toLine(x, z, 95f, 105f, BRIDGE_X, 75f), toLine(x, z, BRIDGE_X, 75f, BRIDGE_X, 0f),
            toLine(x, z, BRIDGE_X, 0f, 185f, -40f),
        )
        return maxOf(lake, pond, creek)
    }

    private fun toLine(x: Float, z: Float, x0: Float, z0: Float, x1: Float, z1: Float): Float {
        val dx = x1 - x0
        val dz = z1 - z0
        val t = (((x - x0) * dx + (z - z0) * dz) / (dx * dx + dz * dz)).coerceIn(0f, 1f)
        return hypot(x - x0 - t * dx, z - z0 - t * dz)
    }

    private fun colorAt(x: Float, z: Float, h: Float, steep: Float): Color {
        val patch = 0.95f + 0.07f * sin(x * 0.13f + 2f * sin(z * 0.05f)) * sin(z * 0.11f)
        val grass = tint(blend(GRASS_LOW, GRASS_HIGH, smooth(4f, 26f, h)), patch)
        val rocky = blend(grass, STONE, smooth(0.16f, 0.32f, steep))
        val shore = blend(rocky, SAND, smooth(-13f, -7f, wet(x, z)) * smooth(WATER_Y + 1.6f, WATER_Y + 0.7f, h))
        return if (h < WATER_Y - 0.4f) BED else shore
    }

    private fun chart() {
        val size = 10f
        for (i in -26 until 26) for (j in -26 until 26) {
            val x = i * size
            val z = j * size
            val h = y(x + size / 2f, z + size / 2f)
            if (h < WATER_Y) mark(x, z, x + size, z + size, DEEP)
            else if (h > 7f) mark(x, z, x + size, z + size, blend(GRASS_LOW, Color(0xFF4A6E3C), smooth(7f, 30f, h)))
        }
    }

    private fun jetty() {
        val kind = ObstacleKind.JETTY
        val top = WATER_Y + 0.75f
        val from = 38f
        val to = 76f
        fun deck(x0: Float, z0: Float, x1: Float, z1: Float) {
            b.addSolidBox(kind, x0, top - 0.14f, z0, x1, top, z1, WOOD, Finish.PLANKS)
            mark(x0, z0, x1, z1, WOOD)
        }
        var z = from
        while (z < to) {
            deck(JETTY_X - 1.2f, z, JETTY_X + 1.2f, z + 1.9f)
            z += 2f
        }
        deck(JETTY_X - 5f, to, JETTY_X + 5f, to + 6f)
        z = from + 2f
        while (z < to + 6f) {
            for (side in listOf(-1.25f, 1.11f)) {
                b.addSolidBox(kind, JETTY_X + side, WATER_Y - 4f, z, JETTY_X + side + 0.14f, top + 0.7f, z + 0.14f, tint(WOOD, 0.75f))
            }
            z += 6f
        }
    }

    private fun bridge() {
        val kind = ObstacleKind.BRIDGE
        val stone = Color(0xFFB3AA98)
        val x0 = BRIDGE_X - 22f
        val x1 = BRIDGE_X + 22f
        b.addSolidBox(kind, x0, DECK_Y - 0.6f, BRIDGE_Z - 2.6f, x1, DECK_Y, BRIDGE_Z + 2.6f, stone)
        b.addSlab(b.solid, x0, BRIDGE_Z - 2.1f, x1, BRIDGE_Z + 2.1f, DECK_Y + 0.03f, ASPHALT, Finish.ASPHALT)
        for (side in listOf(-2.6f, 2.35f)) {
            b.addSolidBox(kind, x0, DECK_Y, BRIDGE_Z + side, x1, DECK_Y + 0.85f, BRIDGE_Z + side + 0.25f, tint(stone, 0.93f))
        }
        for (x in listOf(-10f, 8.6f)) {
            b.addSolidBox(kind, BRIDGE_X + x, WATER_Y - 4f, BRIDGE_Z - 2.2f, BRIDGE_X + x + 1.4f, DECK_Y - 0.6f, BRIDGE_Z + 2.2f, tint(stone, 0.86f))
        }
        mark(x0, BRIDGE_Z - 2.6f, x1, BRIDGE_Z + 2.6f, stone)
    }

    private fun cabin() {
        val x = -34f
        val z = 26f
        val y = y(x, z)
        val house = ObstacleKind.HOUSE
        val wood = Color(0xFF8A5F3C)
        b.addSolidBox(house, x - 4.5f, y - 1.5f, z - 3.5f, x + 4.5f, y + 3f, z + 3.5f, wood, Finish.SIDING, foot = 0.72f)
        b.addGable(house, x - 5.2f, z - 4.2f, x + 5.2f, z + 4.2f, y + 2.85f, y + 5.9f, Color(0xFF4F6B4A), wood, 0.7f, ridgeNorth = false, Finish.SIDING)
        b.addSolidBox(house, x + 2.2f, y + 3f, z - 1.8f, x + 3f, y + 6.6f, z - 1f, STONE)
        b.addSolidBox(house, x - 0.55f, y, z + 3.5f, x + 0.55f, y + 2.1f, z + 3.54f, Color(0xFF3E5B4A), Finish.PAINT)
        for (at in listOf(-2.8f, 2.8f)) {
            window(x + at, y + 1f, z + 3.5f, 1f)
            window(x + at, y + 1f, z - 3.5f, -1f)
        }
        b.addSolidBox(house, x - 4.5f, y - 1f, z + 3.6f, x + 4.5f, y + 0.12f, z + 6f, WOOD, Finish.PLANKS)
        mark(x - 4.5f, z - 3.5f, x + 4.5f, z + 3.5f, wood)
    }

    private fun boats() {
        rowBoat(JETTY_X + 2.6f, 62f, Color(0xFFB3352E))
        rowBoat(JETTY_X - 4f, 55f, Color(0xFF2E5E9E))
        for ((x, z) in listOf(52f to 118f, -72f to 104f)) sailBoat(x, z)
    }

    private fun rowBoat(x: Float, z: Float, paint: Color) {
        val kind = ObstacleKind.BOAT
        b.addSolidBox(kind, x - 0.65f, WATER_Y - 0.2f, z - 1.7f, x + 0.65f, WATER_Y + 0.12f, z + 1.7f, WOOD)
        for (side in listOf(-0.72f, 0.62f)) {
            b.addSolidBox(kind, x + side, WATER_Y - 0.1f, z - 1.8f, x + side + 0.1f, WATER_Y + 0.5f, z + 1.8f, paint, Finish.PAINT)
        }
        for (end in listOf(-1.8f, 1.7f)) {
            b.addSolidBox(kind, x - 0.65f, WATER_Y - 0.1f, z + end, x + 0.65f, WATER_Y + 0.5f, z + end + 0.1f, paint, Finish.PAINT)
        }
        b.addSolidBox(kind, x - 0.62f, WATER_Y + 0.32f, z - 0.2f, x + 0.62f, WATER_Y + 0.38f, z + 0.1f, WOOD)
    }

    private fun sailBoat(x: Float, z: Float) {
        val kind = ObstacleKind.BOAT
        b.addSolidBox(kind, x - 3f, WATER_Y - 0.3f, z - 1f, x + 2.4f, WATER_Y + 0.65f, z + 1f, TRIM, Finish.PAINT)
        b.addSolidBox(kind, x + 2.4f, WATER_Y - 0.1f, z - 0.55f, x + 3.4f, WATER_Y + 0.6f, z + 0.55f, TRIM, Finish.PAINT)
        b.addSolidBox(kind, x - 1.6f, WATER_Y + 0.65f, z - 0.7f, x + 0.4f, WATER_Y + 1.25f, z + 0.7f, Color(0xFF2E5E9E), Finish.PAINT)
        b.addSolidBox(kind, x + 0.6f, WATER_Y + 0.6f, z - 0.06f, x + 0.72f, WATER_Y + 8.2f, z + 0.06f, STEEL)
        val mast = x + 0.6f
        val foot = WATER_Y + 1.6f
        for (way in listOf(-1f, 1f)) {
            val cloth = listOf(Vec3(mast - 3.1f, foot, z), Vec3(mast, foot, z), Vec3(mast, foot + 6.5f, z))
            b.push(b.solid, cloth, Vec3(0f, 0f, way), TRIM)
        }
        // What can be hit narrows toward the top in steps.
        for (i in 0 until 6) {
            val low = (foot + i * 1.05f).toDouble()
            val wide = 3.1f * (1f - i / 6.4f)
            b.obstacles += Obstacle.Block(kind, Extent((mast - wide).toDouble(), mast.toDouble(), z - 0.03, z + 0.03, low, low + 1.05))
        }
        marks += ChartMark.Disc(x, z, 2f, TRIM)
    }

    private fun woods() {
        repeat(2000) {
            val x = random.nextFloat() * 540f - 270f
            val z = random.nextFloat() * 540f - 270f
            val h = y(x, z)
            val pick = random.nextFloat()
            val size = random.nextFloat()
            if (h < WATER_Y + 0.9f || hypot(x, z) < 24f) return@repeat
            if (abs(x - BRIDGE_X) < 34f && abs(z - BRIDGE_Z) < 16f) return@repeat
            if (hypot(x + 34f, z - 26f) < 11f || (abs(x - JETTY_X) < 8f && z in 0f..60f)) return@repeat
            // Thick on the hills, a tree here and there on the meadows.
            val thick = 0.1f + 0.75f * smooth(3f, 12f, h)
            if (pick > thick) return@repeat
            if (h > 5f || size < 0.3f) fir(x, z, 7f + size * 6f, h)
            else tree(x, z, 5f + size * 3f, 2.1f + size, h)
        }
    }
}

internal fun smooth(low: Float, high: Float, value: Float): Float {
    val t = ((value - low) / (high - low)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

internal fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t

internal fun blend(a: Color, b: Color, t: Float): Color =
    Color(mix(a.red, b.red, t), mix(a.green, b.green, t), mix(a.blue, b.blue, t))
