package yard.drone.app.ui

import androidx.compose.ui.graphics.Color
import yard.drone.app.physics.ObstacleKind
import kotlin.random.Random

internal val CARS = listOf(0xFFB3352E, 0xFFE9EAEA, 0xFF2E5E9E, 0xFF33383D, 0xFFC9A227, 0xFF7F8C95).map { Color(it) }
internal val LEAVES = listOf(0xFF4F8A3C, 0xFF3F7A38, 0xFF6A9A3F, 0xFF2F6B3C, 0xFF86A33F).map { Color(it) }
internal val FIR = Color(0xFF2B5C42)
internal val TRIM = Color(0xFFF7F5F0)
internal val GLASS = Color(0xFF5C7F96)
internal val ASPHALT = Color(0xFF5D5E60)
internal val PAVING = Color(0xFFC2BDB2)
internal val FENCE = Color(0xFFA57C52)
internal val STEEL = Color(0xFF4A5157)
internal val WOOD = Color(0xFF7B5B3E)

/** The heights that ground pieces lie at. Far apart enough not to flicker into each other from the air. */
internal const val LAWN_Y = 0.02f
internal const val PATH_Y = 0.05f
internal const val ROAD_Y = 0.05f
internal const val PAINT_Y = 0.09f
internal const val WALK_Y = 0.12f

/** What more than one map has standing around. The same [seed] always gives the same map. */
internal abstract class Scenery(seed: Int) {
    val b = WorldBuilder()
    val marks = ArrayList<ChartMark>()
    val random = Random(seed)

    fun mark(x0: Float, z0: Float, x1: Float, z1: Float, color: Color) {
        marks += ChartMark.FillRect(x0, z0, x1 - x0, z1 - z0, color)
    }

    fun dashes(from: Float, to: Float, add: (Float, Float) -> Unit) {
        var at = from
        while (at + 2f <= to) {
            add(at, at + 2f)
            at += 5f
        }
    }

    fun crossing(x: Float, z: Float) {
        for (i in 0 until 7) {
            val at = z - 3.45f + i * 1.05f
            b.addSlab(b.ground, x - 1.1f, at, x + 1.1f, at + 0.55f, PAINT_Y, TRIM)
        }
    }

    fun streetLight(x: Float, z: Float) {
        b.lamps += Vec3(x, WALK_Y, z + 1.6f)
        val kind = ObstacleKind.STREET_LIGHT
        b.addSolidBox(kind, x - 0.07f, 0f, z - 0.07f, x + 0.07f, 5.6f, z + 0.07f, STEEL)
        b.addSolidBox(kind, x - 0.05f, 5.5f, z, x + 0.05f, 5.6f, z + 1.7f, STEEL)
        b.addSolidBox(kind, x - 0.14f, 5.4f, z + 1.3f, x + 0.14f, 5.5f, z + 1.9f, Color(0xFFF4E7B0), Finish.LAMP)
    }

    fun car(x: Float, z: Float, eastWest: Boolean) {
        val paint = CARS[random.nextInt(CARS.size)]
        val kind = ObstacleKind.CAR
        // Along the car (a), then across it (c).
        fun box(a0: Float, y0: Float, c0: Float, a1: Float, y1: Float, c1: Float, color: Color, finish: Finish) =
            if (eastWest) b.addSolidBox(kind, x + a0, y0, z + c0, x + a1, y1, z + c1, color, finish)
            else b.addSolidBox(kind, x + c0, y0, z + a0, x + c1, y1, z + a1, color, finish)
        box(-2.15f, 0.32f, -0.88f, 2.15f, 0.9f, 0.88f, paint, Finish.PAINT)
        box(-1.35f, 0.9f, -0.76f, 0.85f, 1.38f, 0.76f, Color(0xFF26323B), Finish.GLOSS)
        box(-1.25f, 1.38f, -0.72f, 0.7f, 1.45f, 0.72f, paint, Finish.PAINT)
        for (a in listOf(-1.35f, 1.35f)) {
            for (c in listOf(-0.9f, 0.68f)) {
                box(a - 0.33f, 0.05f, c, a + 0.33f, 0.66f, c + 0.22f, Color(0xFF1B1D20), Finish.MATTE)
            }
        }
        box(2.13f, 0.6f, -0.75f, 2.17f, 0.75f, 0.75f, Color(0xFFF1EFD9), Finish.LAMP)
        box(-2.17f, 0.6f, -0.75f, -2.13f, 0.75f, 0.75f, Color(0xFF9C2A22), Finish.LAMP)
    }

    fun window(x: Float, sill: Float, wallZ: Float, way: Float) {
        fun pane(half: Float, y0: Float, y1: Float, out: Float, color: Color, finish: Finish) = b.push(
            b.solid,
            listOf(
                Vec3(x - half, y0, wallZ + way * out),
                Vec3(x + half, y0, wallZ + way * out),
                Vec3(x + half, y1, wallZ + way * out),
                Vec3(x - half, y1, wallZ + way * out),
            ),
            Vec3(0f, 0f, way),
            color,
            finish,
        )
        pane(0.72f, sill - 0.09f, sill + 1.29f, 0.02f, TRIM, Finish.MATTE)
        pane(0.62f, sill, sill + 1.2f, 0.04f, GLASS, Finish.PANE)
    }

    fun sideWindow(wallX: Float, sill: Float, z: Float, way: Float) {
        fun pane(half: Float, y0: Float, y1: Float, out: Float, color: Color, finish: Finish) = b.push(
            b.solid,
            listOf(
                Vec3(wallX + way * out, y0, z - half),
                Vec3(wallX + way * out, y0, z + half),
                Vec3(wallX + way * out, y1, z + half),
                Vec3(wallX + way * out, y1, z - half),
            ),
            Vec3(way, 0f, 0f),
            color,
            finish,
        )
        pane(0.72f, sill - 0.09f, sill + 1.29f, 0.02f, TRIM, Finish.MATTE)
        pane(0.62f, sill, sill + 1.2f, 0.04f, GLASS, Finish.PANE)
    }

    /** Boards between posts, along x or along z. */
    fun fence(x0: Float, z0: Float, x1: Float, z1: Float) {
        val kind = ObstacleKind.FENCE
        val alongX = x1 - x0 > z1 - z0
        val length = if (alongX) x1 - x0 else z1 - z0
        val panels = (length / 3f).toInt().coerceAtLeast(1)
        val step = length / panels
        for (i in 0..panels) {
            val px = if (alongX) x0 + i * step else x0
            val pz = if (alongX) z0 else z0 + i * step
            b.addSolidBox(kind, px - 0.07f, 0f, pz - 0.07f, px + 0.07f, 1.75f, pz + 0.07f, tint(FENCE, 0.8f), foot = 0.7f)
            if (i == panels) break
            val shade = tint(FENCE, 0.94f + 0.12f * random.nextFloat())
            if (alongX) b.addSolidBox(kind, px, 0.08f, pz - 0.025f, px + step, 1.6f, pz + 0.025f, shade, Finish.PLANKS, foot = 0.75f)
            else b.addSolidBox(kind, px - 0.025f, 0.08f, pz, px + 0.025f, 1.6f, pz + step, shade, Finish.PLANKS, foot = 0.75f)
        }
    }

    fun tree(x: Float, z: Float, h: Float, r: Float, y: Float = 0f) {
        val leaf = tint(LEAVES[random.nextInt(LEAVES.size)], 0.92f + random.nextFloat() * 0.16f)
        b.addTree(x, z, h, r, leaf, y)
        marks += ChartMark.Disc(x, z, r, tint(leaf, 0.85f))
    }

    fun fir(x: Float, z: Float, h: Float, y: Float = 0f) {
        b.addFir(x, z, h, h * 0.24f, tint(FIR, 0.88f + random.nextFloat() * 0.3f), y)
        marks += ChartMark.Disc(x, z, h * 0.2f, FIR)
    }

    fun bench(x: Float, z: Float, y: Float = 0f) {
        val kind = ObstacleKind.BENCH
        b.addSolidBox(kind, x, y + 0.4f, z - 0.9f, x + 0.5f, y + 0.48f, z + 0.9f, WOOD)
        b.addSolidBox(kind, x + 0.46f, y + 0.48f, z - 0.9f, x + 0.54f, y + 0.95f, z + 0.9f, WOOD)
        for (end in listOf(-0.75f, 0.65f)) b.addSolidBox(kind, x + 0.05f, y, z + end, x + 0.5f, y + 0.4f, z + end + 0.1f, STEEL)
    }
}
