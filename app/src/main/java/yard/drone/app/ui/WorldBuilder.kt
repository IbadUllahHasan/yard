package yard.drone.app.ui

import androidx.compose.ui.graphics.Color
import yard.drone.app.physics.Extent
import yard.drone.app.physics.FlatLand
import yard.drone.app.physics.HeightField
import yard.drone.app.physics.Obstacle
import yard.drone.app.physics.ObstacleKind
import yard.drone.app.physics.Terrain
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

internal data class Vec3(val x: Float, val y: Float, val z: Float)

/** What is drawn on a surface up close. The numbers are the ones that materials/world.mat knows. */
internal enum class Pattern(val number: Int) {
    NONE(0), BRICK(1), TILES(2), SIDING(3), PLANKS(4), PANE(5), PAVING(6), PANELS(7), LAMP(8), ROCK(9), LEAVES(10), GRASS(11), FLATS(12),
}

/** How a surface takes the light. [sway] is how far it moves, in meters, in a wind of 10 m/s. */
internal enum class Finish(
    val roughness: Float, val sway: Float, val speckle: Float, val speckleSize: Float,
    val pattern: Pattern = Pattern.NONE,
) {
    MATTE(0.9f, 0f, 0f, 0f),
    GLOSS(0.12f, 0f, 0f, 0f),
    PAINT(0.4f, 0f, 0f, 0f),
    SATIN(0.33f, 0f, 0f, 0f),
    SHELL(0.5f, 0f, 0f, 0f),
    GRASS(1f, 0f, 0.55f, 0.35f, Pattern.GRASS),
    ASPHALT(0.95f, 0f, 0.22f, 0.6f),
    LEAVES(1f, 0.16f, 0.3f, 0.25f, Pattern.LEAVES),
    ROCK(0.95f, 0f, 0.6f, 0.2f, Pattern.ROCK),
    BRICK(0.9f, 0f, 0f, 0f, Pattern.BRICK),
    TILES(0.75f, 0f, 0f, 0f, Pattern.TILES),
    SIDING(0.7f, 0f, 0f, 0f, Pattern.SIDING),
    PLANKS(0.85f, 0f, 0f, 0f, Pattern.PLANKS),
    PAVING(0.9f, 0f, 0.12f, 0.6f, Pattern.PAVING),
    PANELS(0.75f, 0f, 0f, 0f, Pattern.PANELS),

    /** A window, with a room behind it. */
    PANE(0.06f, 0f, 0f, 0f, Pattern.PANE),

    /** A wall with its windows drawn on, one every 3.6 m across and 3.4 m up. See [WorldBuilder.addFlats]. */
    FLATS(0.88f, 0f, 0f, 0f, Pattern.FLATS),

    /** Shines when it gets dark. */
    LAMP(0.4f, 0f, 0f, 0f, Pattern.LAMP),
}

/**
 * A flat, convex piece of a map. [shade] darkens single corners, [normals] rounds the light off, and
 * [colors] blends from corner to corner.
 */
internal data class WorldFace(
    val pts: List<Vec3>,
    val normal: Vec3,
    val color: Color,
    val finish: Finish = Finish.MATTE,
    val shade: List<Float>? = null,
    val normals: List<Vec3>? = null,
    val colors: List<Color>? = null,
)

internal data class BuiltWorld(
    val ground: List<WorldFace>,
    val solid: List<WorldFace>,
    /** The same houses, trees and poles as [solid] and [small], for the simulator. The pad is not one of them. */
    val obstacles: List<Obstacle>,
    val note: String,
    val chartFill: Color,
    val terrain: Terrain = FlatLand,
    /** The circle that the camera flies behind the start screens. */
    val tourRadius: Float = 80f,
    val tourHeight: Float = 30f,
    /** Lakes and the sea, all at the height [waterLevel]. They have a material of their own. */
    val water: List<WorldFace> = emptyList(),
    val waterLevel: Float = 0f,
    /** How high above the pad the picture is taken that glass mirrors. */
    val mirrorHeight: Float = 10f,
    /** What is too small to see from far away, such as benches and balconies. It is only drawn close by. */
    val small: List<WorldFace> = emptyList(),
    /** Where the street lights shine on the ground. */
    val lamps: List<Vec3> = emptyList(),
    /** Whatever is further from the pad than this is only a backdrop. */
    val hillsFrom: Float = 270f,
)

internal fun unit(x: Float, y: Float, z: Float): Vec3 {
    val len = hypot(x, hypot(y, z)).coerceAtLeast(1e-6f)
    return Vec3(x / len, y / len, z / len)
}

/** Collects what is drawn, and beside it what can be hit. */
internal class WorldBuilder {
    private val land = ArrayList<WorldFace>()
    private val large = ArrayList<WorldFace>()
    val small = ArrayList<WorldFace>()
    private var isSmall = false

    /** Where the ground, and whatever stands on it, goes. Inside of [small], that is the list of small things. */
    val ground: MutableList<WorldFace> get() = if (isSmall) small else land
    val solid: MutableList<WorldFace> get() = if (isSmall) small else large
    val water = ArrayList<WorldFace>()
    val obstacles = ArrayList<Obstacle>()
    val lamps = ArrayList<Vec3>()

    fun push(
        list: MutableList<WorldFace>,
        pts: List<Vec3>,
        n: Vec3,
        color: Color,
        finish: Finish = Finish.MATTE,
        shade: List<Float>? = null,
        normals: List<Vec3>? = null,
        colors: List<Color>? = null,
    ) {
        list += WorldFace(pts, unit(n.x, n.y, n.z), color, finish, shade, normals, colors)
    }

    /** What [add] puts up is only drawn close by. */
    inline fun small(add: () -> Unit) {
        val before = isSmall
        isSmall = true
        add()
        isSmall = before
    }

    /**
     * A house as a single box, with its windows drawn on. For the windows to end at the corners, [x0], [z0], [x1]
     * and [z1] are moved to the next multiple of [WINDOW_STEP]. Returns the corners as they are then.
     */
    fun addFlats(x0: Float, z0: Float, x1: Float, z1: Float, top: Float, wall: Color): FloatArray {
        val at = floatArrayOf(x0, z0, x1, z1)
        for (i in at.indices) at[i] = Math.round(at[i] / WINDOW_STEP) * WINDOW_STEP
        addSolidBox(ObstacleKind.BUILDING, at[0], 0f, at[1], at[2], top, at[3], wall, Finish.FLATS, foot = 0.75f)
        return at
    }

    /** [foot] darkens the bottom edge of the sides, as the ground next to a wall would. */
    fun addBox(
        list: MutableList<WorldFace>,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        color: Color,
        finish: Finish = Finish.MATTE,
        foot: Float = 1f,
    ) {
        val sides = listOf(
            listOf(Vec3(x0, y0, z1), Vec3(x1, y0, z1), Vec3(x1, y1, z1), Vec3(x0, y1, z1)) to Vec3(0f, 0f, 1f),
            listOf(Vec3(x1, y0, z0), Vec3(x0, y0, z0), Vec3(x0, y1, z0), Vec3(x1, y1, z0)) to Vec3(0f, 0f, -1f),
            listOf(Vec3(x1, y0, z1), Vec3(x1, y0, z0), Vec3(x1, y1, z0), Vec3(x1, y1, z1)) to Vec3(1f, 0f, 0f),
            listOf(Vec3(x0, y0, z0), Vec3(x0, y0, z1), Vec3(x0, y1, z1), Vec3(x0, y1, z0)) to Vec3(-1f, 0f, 0f),
        )
        val shade = if (foot == 1f) null else listOf(foot, foot, 1f, 1f)
        for ((pts, n) in sides) push(list, pts, n, color, finish, shade)
        push(
            list,
            listOf(Vec3(x0, y1, z0), Vec3(x1, y1, z0), Vec3(x1, y1, z1), Vec3(x0, y1, z1)),
            Vec3(0f, 1f, 0f),
            color,
            finish,
        )
        if (y0 > 0.03f) {
            push(
                list,
                listOf(Vec3(x0, y0, z1), Vec3(x0, y0, z0), Vec3(x1, y0, z0), Vec3(x1, y0, z1)),
                Vec3(0f, -1f, 0f),
                color,
                finish,
            )
        }
    }

    /** A box that is drawn and can be hit. */
    fun addSolidBox(
        kind: ObstacleKind,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        color: Color,
        finish: Finish = Finish.MATTE,
        foot: Float = 1f,
    ) {
        addBox(solid, x0, y0, z0, x1, y1, z1, color, finish, foot)
        obstacles += Obstacle.Block(kind, extentOf(x0, y0, z0, x1, y1, z1))
    }

    /** Something to hit where the drawing is finer than a box, such as a balcony. */
    fun addBlock(kind: ObstacleKind, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float) {
        obstacles += Obstacle.Block(kind, extentOf(x0, y0, z0, x1, y1, z1))
    }

    /**
     * A leafy clump, or a boulder. Its corners are pushed in at random, so no two look alike and
     * none reach past the ball that can be hit.
     */
    fun addClump(
        kind: ObstacleKind, cx: Float, cy: Float, cz: Float, r: Float, color: Color, random: Random,
        finish: Finish = Finish.LEAVES,
    ) {
        val lats = 6
        val lons = 9
        val turn = random.nextFloat() * PI.toFloat()
        val rough = finish == Finish.ROCK
        val reach = Array(lats + 1) { FloatArray(lons) { if (rough) 0.66f + 0.34f * random.nextFloat() else 0.8f + 0.2f * random.nextFloat() } }
        fun reachAt(lat: Int, lon: Int) = if (lat == 0 || lat == lats) reach[lat][0] else reach[lat][lon % lons]
        fun way(lat: Int, lon: Int): Vec3 {
            val phi = PI.toFloat() * lat / lats
            val theta = turn + 2f * PI.toFloat() * (lon % lons) / lons
            return Vec3(sin(phi) * cos(theta), cos(phi), sin(phi) * sin(theta))
        }
        for (lat in 0 until lats) {
            for (lon in 0 until lons) {
                val corners = when (lat) {
                    0 -> listOf(lat to lon, lat + 1 to lon + 1, lat + 1 to lon)
                    lats - 1 -> listOf(lat to lon, lat to lon + 1, lat + 1 to lon)
                    else -> listOf(lat to lon, lat to lon + 1, lat + 1 to lon + 1, lat + 1 to lon)
                }
                val ways = corners.map { way(it.first, it.second) }
                val middle = unit(
                    ways.sumOf { it.x.toDouble() }.toFloat(),
                    ways.sumOf { it.y.toDouble() }.toFloat(),
                    ways.sumOf { it.z.toDouble() }.toFloat(),
                )
                push(
                    solid,
                    corners.mapIndexed { i, (a, o) ->
                        val out = r * reachAt(a, o)
                        Vec3(cx + ways[i].x * out, cy + ways[i].y * out, cz + ways[i].z * out)
                    },
                    middle,
                    color,
                    finish,
                    // Leaves let less light through further down.
                    shade = ways.map { 0.78f + 0.22f * it.y },
                    // Leaves are halfway between a ball and flat facets. Rock has edges.
                    normals = if (rough) null else ways.map { unit(it.x + middle.x, it.y + middle.y, it.z + middle.z) },
                )
            }
        }
        obstacles += Obstacle.Ball(kind, cx.toDouble(), cz.toDouble(), cy.toDouble(), r.toDouble())
    }

    fun addRoof(list: MutableList<WorldFace>, pts: List<Vec3>, color: Color, finish: Finish = Finish.TILES) {
        val ax = pts[1].x - pts[0].x
        val ay = pts[1].y - pts[0].y
        val az = pts[1].z - pts[0].z
        val bx = pts[2].x - pts[0].x
        val by = pts[2].y - pts[0].y
        val bz = pts[2].z - pts[0].z
        var nx = ay * bz - az * by
        var ny = az * bx - ax * bz
        var nz = ax * by - ay * bx
        if (ny < 0f) {
            nx = -nx
            ny = -ny
            nz = -nz
        }
        push(list, pts, Vec3(nx, ny, nz), color, finish)
        push(list, pts, Vec3(-nx, -ny, -nz), color)
    }

    /**
     * A roof with two slopes over the given eaves. [wall] fills the triangles at both ends, set in by
     * [overhang]. [ridgeNorth] turns the ridge from east-west to north-south.
     */
    fun addGable(
        kind: ObstacleKind,
        x0: Float, z0: Float, x1: Float, z1: Float,
        eaves: Float, ridge: Float,
        roof: Color, wall: Color,
        overhang: Float,
        ridgeNorth: Boolean,
        wallFinish: Finish = Finish.MATTE,
    ) {
        // Drawn along the ridge (a) and across it (c), then turned.
        val a0 = if (ridgeNorth) z0 else x0
        val a1 = if (ridgeNorth) z1 else x1
        val c0 = if (ridgeNorth) x0 else z0
        val c1 = if (ridgeNorth) x1 else z1
        val mid = (c0 + c1) / 2f
        fun at(a: Float, y: Float, c: Float) = if (ridgeNorth) Vec3(c, y, a) else Vec3(a, y, c)
        addRoof(solid, listOf(at(a0, eaves, c0), at(a1, eaves, c0), at(a1, ridge, mid), at(a0, ridge, mid)), roof)
        addRoof(solid, listOf(at(a0, eaves, c1), at(a1, eaves, c1), at(a1, ridge, mid), at(a0, ridge, mid)), roof)
        val lift = (ridge - eaves) * overhang / (mid - c0)
        for ((a, way) in listOf(a0 + overhang to -1f, a1 - overhang to 1f)) {
            push(
                solid,
                listOf(
                    at(a, eaves + lift, c0 + overhang),
                    at(a, eaves + lift, c1 - overhang),
                    at(a, ridge, mid),
                ),
                if (ridgeNorth) Vec3(0f, 0f, way) else Vec3(way, 0f, 0f),
                wall,
                wallFinish,
            )
        }
        obstacles += Obstacle.Gable(kind, extentOf(x0, eaves, z0, x1, ridge, z1), ridgeNorth)
    }

    /** A round, pointed roof, such as one level of a fir tree. */
    fun addCone(
        kind: ObstacleKind, x: Float, z: Float, y0: Float, y1: Float, r: Float, color: Color,
        finish: Finish = Finish.LEAVES,
    ) {
        val sides = 9
        for (i in 0 until sides) {
            val a0 = 2f * PI.toFloat() * i / sides
            val a1 = 2f * PI.toFloat() * (i + 1) / sides
            val mid = (a0 + a1) / 2f
            val slope = r / (y1 - y0)
            push(
                solid,
                listOf(
                    Vec3(x, y1, z),
                    Vec3(x + cos(a0) * r, y0, z + sin(a0) * r),
                    Vec3(x + cos(a1) * r, y0, z + sin(a1) * r),
                ),
                Vec3(cos(mid), slope, sin(mid)),
                color,
                finish,
                shade = listOf(1.08f, 0.72f, 0.72f),
                normals = listOf(unit(cos(mid), slope, sin(mid)), unit(cos(a0), slope, sin(a0)), unit(cos(a1), slope, sin(a1))),
            )
        }
        push(
            solid,
            List(sides) { i ->
                val a = 2f * PI.toFloat() * i / sides
                Vec3(x + cos(a) * r, y0, z + sin(a) * r)
            },
            Vec3(0f, -1f, 0f),
            color,
            finish,
            shade = List(sides) { 0.5f },
        )
        obstacles += Obstacle.Cone(kind, x.toDouble(), z.toDouble(), y0.toDouble(), y1.toDouble(), r.toDouble())
    }

    /** A straight bar between two points that share an x or a z, such as a stretch of cable. */
    fun addBar(kind: ObstacleKind, from: Vec3, to: Vec3, half: Float, color: Color) {
        val alongX = abs(to.x - from.x) > abs(to.z - from.z)
        fun corner(p: Vec3, up: Float, side: Float) =
            if (alongX) Vec3(p.x, p.y + up, p.z + side) else Vec3(p.x + side, p.y + up, p.z)
        fun side(up0: Float, side0: Float, up1: Float, side1: Float, n: Vec3) = push(
            solid,
            listOf(corner(from, up0, side0), corner(to, up0, side0), corner(to, up1, side1), corner(from, up1, side1)),
            n,
            color,
        )
        side(half, -half, half, half, Vec3(0f, 1f, 0f))
        side(-half, -half, -half, half, Vec3(0f, -1f, 0f))
        side(-half, half, half, half, if (alongX) Vec3(0f, 0f, 1f) else Vec3(1f, 0f, 0f))
        side(-half, -half, half, -half, if (alongX) Vec3(0f, 0f, -1f) else Vec3(-1f, 0f, 0f))
        obstacles += Obstacle.Block(
            kind,
            extentOf(
                min(from.x, to.x) - if (alongX) 0f else half,
                min(from.y, to.y) - half,
                min(from.z, to.z) - if (alongX) half else 0f,
                max(from.x, to.x) + if (alongX) 0f else half,
                max(from.y, to.y) + half,
                max(from.z, to.z) + if (alongX) half else 0f,
            ),
        )
    }

    fun addDisc(
        list: MutableList<WorldFace>,
        cx: Float, y: Float, cz: Float, r: Float,
        color: Color,
        steps: Int,
        finish: Finish = Finish.MATTE,
    ) {
        push(
            list,
            List(steps) { i ->
                val a = 2f * PI.toFloat() * i / steps
                Vec3(cx + cos(a) * r, y, cz + sin(a) * r)
            },
            Vec3(0f, 1f, 0f),
            color,
            finish,
        )
    }

    fun addSlab(
        list: MutableList<WorldFace>,
        x0: Float, z0: Float, x1: Float, z1: Float, y: Float,
        color: Color,
        finish: Finish = Finish.MATTE,
    ) {
        push(
            list,
            listOf(Vec3(x0, y, z0), Vec3(x1, y, z0), Vec3(x1, y, z1), Vec3(x0, y, z1)),
            Vec3(0f, 1f, 0f),
            color,
            finish,
        )
    }

    /** The slopes of a map that is not level. [color] gets east, north, height and how steep it is, 0 to 1. */
    fun addTerrain(field: HeightField, color: (Float, Float, Float, Float) -> Color, finish: (Float) -> Finish) {
        val cell = field.cell.toFloat()
        fun at(c: Int, r: Int) = Vec3(field.west.toFloat() + c * cell, field.corner(c, r), field.south.toFloat() + r * cell)
        fun normalAt(c: Int, r: Int) = unit(
            field.corner(c - 1, r) - field.corner(c + 1, r), 2f * cell, field.corner(c, r - 1) - field.corner(c, r + 1),
        )
        fun colorAt(c: Int, r: Int): Color {
            val p = at(c, r)
            return color(p.x, p.z, p.y, 1f - normalAt(c, r).y)
        }
        for (r in 0 until field.rows) for (c in 0 until field.columns) {
            for (corners in listOf(
                listOf(c to r, c + 1 to r, c + 1 to r + 1),
                listOf(c to r, c + 1 to r + 1, c to r + 1),
            )) {
                val pts = corners.map { (i, j) -> at(i, j) }
                val (p, q, s) = pts
                val n = unit(
                    (s.y - p.y) * (q.z - p.z) - (q.y - p.y) * (s.z - p.z),
                    (q.x - p.x) * (s.z - p.z) - (s.x - p.x) * (q.z - p.z),
                    (q.y - p.y) * (s.x - p.x) - (s.y - p.y) * (q.x - p.x),
                )
                push(
                    ground, pts, n, Color.White, finish(1f - n.y),
                    // Cliffs keep a hard edge, slopes are rounded.
                    normals = corners.map { (i, j) ->
                        val soft = normalAt(i, j)
                        if (n.y < 0.75f) unit(soft.x + 2f * n.x, soft.y + 2f * n.y, soft.z + 2f * n.z) else soft
                    },
                    colors = corners.map { (i, j) -> colorAt(i, j) },
                )
            }
        }
    }

    /**
     * Water over [field], in squares of [cell] meters, paler where it is shallow. Squares that lie on dry land are
     * left out.
     */
    fun addWater(field: HeightField, x0: Float, z0: Float, x1: Float, z1: Float, cell: Float, shallow: Color, deep: Color, drop: Float) {
        val level = field.water!!.toFloat()
        fun depth(x: Float, z: Float) = level - field.height(x.toDouble(), z.toDouble()).toFloat()
        val columns = ((x1 - x0) / cell).toInt()
        val rows = ((z1 - z0) / cell).toInt()
        for (r in 0 until rows) for (c in 0 until columns) {
            val west = x0 + c * cell
            val south = z0 + r * cell
            val corners = listOf(west to south, west + cell to south, west + cell to south + cell, west to south + cell)
            val depths = corners.map { (x, z) -> depth(x, z) }
            // The land can dip between the corners, so a square right at the shore stays.
            if (depths.all { it < -3f }) continue
            push(
                water, corners.map { (x, z) -> Vec3(x, level, z) }, Vec3(0f, 1f, 0f), deep,
                colors = depths.map { blend(shallow, deep, smooth(0f, drop, it)) },
            )
        }
    }

    /** Level ground out to [FIELD] meters each way, then hills. The hills are scenery and cannot be hit. */
    fun addLand(ground: Color, hills: Color, finish: Finish = Finish.GRASS) {
        addSlab(this.ground, -FIELD, -FIELD, FIELD, FIELD, 0f, ground, finish)
        addHills(ground, hills, finish)
    }

    /** The hills alone, [outward] times as far away as usual. Where [open] says so for a direction, in radians from east to north, they drop into the sea. */
    fun addHills(
        ground: Color, hills: Color, finish: Finish = Finish.GRASS, outward: Float = 1f, inner: Float = FIELD * 0.9f,
        open: (Float) -> Boolean = { false },
    ) {
        val rings = floatArrayOf(inner) + listOf(480f, 640f, 820f, 1050f, 1400f).map { it * outward }
        val rise = floatArrayOf(0f, 0f, 26f, 70f, 105f, 40f)
        val sectors = 72
        fun at(ring: Int, sector: Int): Vec3 {
            val a = 2f * PI.toFloat() * (sector % sectors) / sectors
            val roll = 0.55f + 0.25f * sin(3f * a + ring) + 0.2f * sin(7f * a + 2.3f * ring) + 0.12f * sin(13f * a)
            val y = when {
                open(a) -> -60f
                ring < 2 -> -0.25f
                else -> rise[ring] * max(0.12f, roll)
            }
            return Vec3(cos(a) * rings[ring], y, sin(a) * rings[ring])
        }
        fun normalAt(ring: Int, sector: Int): Vec3 {
            val s = (sector + sectors) % sectors
            val inner = at(max(0, ring - 1), s)
            val outer = at(min(rings.size - 1, ring + 1), s)
            val left = at(ring, s + sectors - 1)
            val right = at(ring, s + 1)
            val out = Vec3(outer.x - inner.x, outer.y - inner.y, outer.z - inner.z)
            val along = Vec3(right.x - left.x, right.y - left.y, right.z - left.z)
            val n = unit(
                out.y * along.z - out.z * along.y,
                out.z * along.x - out.x * along.z,
                out.x * along.y - out.y * along.x,
            )
            return if (n.y < 0f) Vec3(-n.x, -n.y, -n.z) else n
        }
        for (ring in 0 until rings.size - 1) {
            for (sector in 0 until sectors) {
                val corners = listOf(ring to sector, ring + 1 to sector, ring + 1 to sector + 1, ring to sector + 1)
                push(
                    this.ground,
                    corners.map { at(it.first, it.second) },
                    normalAt(ring, sector),
                    if (ring < 1) ground else hills,
                    finish,
                    normals = corners.map { normalAt(it.first, it.second) },
                )
            }
        }
    }

    fun addPad(list: MutableList<WorldFace>) {
        val white = Color(0xFFF4F1EA)
        // Dark, because the white readouts have to stand out against it while the drone is parked.
        addBox(list, -1.6f, 0f, -1.6f, 1.6f, 0.045f, 1.6f, Color(0xFFD9772E))
        addBox(list, -1.45f, 0.045f, -1.45f, 1.45f, 0.055f, 1.45f, Color(0xFF2B4257))
        addBox(list, -0.62f, 0.055f, -0.85f, -0.38f, 0.07f, 0.85f, white)
        addBox(list, 0.38f, 0.055f, -0.85f, 0.62f, 0.07f, 0.85f, white)
        addBox(list, -0.38f, 0.055f, -0.14f, 0.38f, 0.07f, 0.14f, white)
    }

    /** A round-topped tree of height about [h] whose main clump has radius [r]. */
    fun addTree(x: Float, z: Float, h: Float, r: Float, leaf: Color, y: Float = 0f) {
        val random = Random((x * 73f).toInt() * 31 + (z * 57f).toInt())
        val trunk = h * 0.5f
        val w = 0.06f * r + 0.05f
        val leafY = y + trunk + r * 0.62f
        addSolidBox(ObstacleKind.TREE, x - w, sunk(y), z - w, x + w, y + trunk, z + w, Color(0xFF6A4B32), foot = 0.7f)
        addClump(ObstacleKind.TREE, x, leafY, z, r, leaf, random)
        val turn = random.nextFloat() * 6.28f
        for (i in 0..1) {
            val a = turn + i * 2.6f
            addClump(
                ObstacleKind.TREE,
                x + cos(a) * r * 0.62f,
                leafY - r * (0.1f + 0.25f * i),
                z + sin(a) * r * 0.62f,
                r * 0.62f,
                tint(leaf, 0.93f + 0.13f * i),
                random,
            )
        }
    }

    fun addFir(x: Float, z: Float, h: Float, r: Float, leaf: Color, y: Float = 0f) {
        val trunk = h * 0.16f
        addSolidBox(ObstacleKind.TREE, x - 0.12f, sunk(y), z - 0.12f, x + 0.12f, y + trunk + 0.1f, z + 0.12f, Color(0xFF5A4030), foot = 0.7f)
        addCone(ObstacleKind.TREE, x, z, y + trunk, y + h * 0.55f, r, leaf)
        addCone(ObstacleKind.TREE, x, z, y + h * 0.36f, y + h * 0.78f, r * 0.76f, leaf)
        addCone(ObstacleKind.TREE, x, z, y + h * 0.6f, y + h, r * 0.5f, leaf)
    }

    /** A trunk on a slope starts a little under the ground, or its downhill side would hang in the air. */
    private fun sunk(y: Float): Float = if (y == 0f) 0f else y - 0.6f

    /** A round tower, [r0] wide at the bottom and [r1] at the top. */
    fun addPillar(
        kind: ObstacleKind, x: Float, z: Float, y0: Float, y1: Float, r0: Float, r1: Float,
        color: Color, finish: Finish = Finish.MATTE, sides: Int = 14,
    ) {
        fun way(i: Int): Vec3 {
            val a = 2f * PI.toFloat() * (i % sides) / sides
            return Vec3(cos(a), 0f, sin(a))
        }
        for (i in 0 until sides) {
            val a = way(i)
            val c = way(i + 1)
            push(
                solid,
                listOf(
                    Vec3(x + a.x * r0, y0, z + a.z * r0), Vec3(x + c.x * r0, y0, z + c.z * r0),
                    Vec3(x + c.x * r1, y1, z + c.z * r1), Vec3(x + a.x * r1, y1, z + a.z * r1),
                ),
                Vec3(a.x + c.x, 0f, a.z + c.z),
                color,
                finish,
                normals = listOf(a, c, c, a),
            )
        }
        for ((y, r, up) in listOf(Triple(y1, r1, 1f), Triple(y0, r0, -1f))) {
            push(solid, List(sides) { val a = way(it); Vec3(x + a.x * r, y, z + a.z * r) }, Vec3(0f, up, 0f), color, finish)
        }
        obstacles += Obstacle.Pillar(kind, x.toDouble(), z.toDouble(), y0.toDouble(), y1.toDouble(), max(r0, r1).toDouble())
    }

    private companion object {
        const val FIELD = 300f

        /** The windows of [Finish.FLATS] repeat this often. The material knows it too. */
        const val WINDOW_STEP = 3.6f
    }
}

internal fun tint(color: Color, by: Float): Color = Color(
    (color.red * by).coerceIn(0f, 1f),
    (color.green * by).coerceIn(0f, 1f),
    (color.blue * by).coerceIn(0f, 1f),
)

/** Picture axes to the simulator's: x is east, y is up, z is north. */
private fun extentOf(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float) = Extent(
    minEast = x0.toDouble(),
    maxEast = x1.toDouble(),
    minNorth = z0.toDouble(),
    maxNorth = z1.toDouble(),
    minUp = y0.toDouble(),
    maxUp = y1.toDouble(),
)
