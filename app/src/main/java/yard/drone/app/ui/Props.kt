package yard.drone.app.ui

import androidx.compose.ui.graphics.Color
import yard.drone.app.sim.Gate
import yard.drone.app.sim.LandingRun
import yard.drone.app.sim.Lost
import yard.drone.app.sim.Spot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * The things that are drawn on top of a map: gates, landing targets and the drone itself.
 * None of them can be hit.
 */

/** The color of whatever comes next, in the picture, on the small map and on the arrow that points to it. */
internal val GoalOrange = Color(0xFFFF7A1A)
private val LaterWhite = Color(0xFFE9ECEE)

/** A ring just outside the opening. The next one is thicker and orange. */
internal fun gateFaces(gate: Gate, next: Boolean): List<WorldFace> {
    val thick = if (next) 0.16f else 0.07f
    val yaw = Math.toRadians(gate.yawDeg.toDouble())
    val sideX = cos(yaw).toFloat()
    val sideZ = -sin(yaw).toFloat()
    val aheadX = sin(yaw).toFloat()
    val aheadZ = cos(yaw).toFloat()
    val color = if (next) GoalOrange else LaterWhite
    fun way(around: Int, across: Int): Vec3 {
        val a = 2.0 * PI * around / RING_SIDES
        val c = 2.0 * PI * across / TUBE_SIDES
        val out = cos(c).toFloat()
        val along = sin(c).toFloat()
        val level = cos(a).toFloat() * out
        return Vec3(sideX * level + aheadX * along, sin(a).toFloat() * out, sideZ * level + aheadZ * along)
    }
    fun at(around: Int, across: Int): Vec3 {
        val a = 2.0 * PI * around / RING_SIDES
        val n = way(around, across)
        val reach = Gate.RADIUS + 0.16f
        val level = cos(a).toFloat() * reach
        return Vec3(
            gate.at.x + sideX * level + n.x * thick,
            gate.at.y + sin(a).toFloat() * reach + n.y * thick,
            gate.at.z + sideZ * level + n.z * thick,
        )
    }
    return List(RING_SIDES * TUBE_SIDES) { i ->
        val a = i / TUBE_SIDES
        val c = i % TUBE_SIDES
        val corners = listOf(a to c, a + 1 to c, a + 1 to c + 1, a to c + 1)
        val normals = corners.map { way(it.first, it.second) }
        val n = unit(normals.sumOf { it.x }, normals.sumOf { it.y }, normals.sumOf { it.z })
        WorldFace(corners.map { at(it.first, it.second) }, n, color, Finish.PAINT, normals = normals)
    }
}

private fun List<Vec3>.sumOf(of: (Vec3) -> Float): Float = fold(0f) { sum, v -> sum + of(v) }

/** Rings of paint that follow the ground. */
internal fun targetFaces(target: Spot, next: Boolean, floorAt: (Float, Float) -> Float): List<WorldFace> {
    val faces = ArrayList<WorldFace>()
    val edges = listOf(0f, LandingRun.BULLSEYE * 2f, 0.8f, 1.3f, LandingRun.RADIUS)
    val up = Vec3(0f, 1f, 0f)
    fun at(r: Float, i: Int): Vec3 {
        val a = 2.0 * PI * i / TARGET_SIDES
        val x = target.x + r * cos(a).toFloat()
        val z = target.z + r * sin(a).toFloat()
        val floor = floorAt(x, z)
        // At the edge of a roof or a jetty the paint stays level.
        val y = if (kotlin.math.abs(floor - target.y) < 0.8f) floor else target.y
        return Vec3(x, y + PAINT_LIFT, z)
    }
    for ((ring, edge) in edges.zipWithNext().withIndex()) {
        val color = if (ring % 2 == 1) Color(0xFFF4F1EA) else if (next) GoalOrange else Color(0xFF8D979E)
        for (i in 0 until TARGET_SIDES) {
            val pts = if (ring == 0) listOf(at(0f, 0), at(edge.second, i), at(edge.second, i + 1))
            else listOf(at(edge.first, i), at(edge.second, i), at(edge.second, i + 1), at(edge.first, i + 1))
            faces += WorldFace(pts, up, color)
        }
    }
    return faces
}

/** Whoever a job searches for, standing at [at]: a hiker with an arm up, or someone on a raft. */
internal fun lostFaces(what: Lost, at: Spot): List<WorldFace> {
    val b = WorldBuilder()
    val skin = Color(0xFFD9A07A)
    val red = Color(0xFFE0281E)
    fun box(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, color: Color) =
        b.addBox(b.solid, at.x + x0, at.y + y0, at.z + z0, at.x + x1, at.y + y1, at.z + z1, color, Finish.PAINT)
    val floor = if (what == Lost.RAFT) 0.35f else 0f
    if (what == Lost.RAFT) {
        box(-1.5f, -0.2f, -1.1f, 1.5f, 0.35f, 1.1f, Color(0xFF3A4046))
        for (side in listOf(-1.3f, 0.9f)) box(-1.7f, -0.2f, side, 1.7f, 0.6f, side + 0.4f, GoalOrange)
        for (end in listOf(-1.7f, 1.3f)) box(end, -0.2f, -1.3f, end + 0.4f, 0.6f, 1.3f, GoalOrange)
    }
    val trousers = Color(0xFF2B3A55)
    for (leg in listOf(-0.2f, 0.03f)) box(leg, floor, -0.1f, leg + 0.17f, floor + 0.85f, 0.1f, trousers)
    box(-0.27f, floor + 0.85f, -0.16f, 0.27f, floor + 1.5f, 0.16f, red)
    box(-0.2f, floor + 0.9f, -0.36f, 0.2f, floor + 1.45f, -0.16f, Color(0xFFE8B02E))
    box(-0.12f, floor + 1.53f, -0.12f, 0.12f, floor + 1.8f, 0.12f, skin)
    box(-0.14f, floor + 1.72f, -0.14f, 0.14f, floor + 1.86f, 0.14f, red)
    // One arm waves, the other hangs down.
    box(0.27f, floor + 1.35f, -0.07f, 0.41f, floor + 2.05f, 0.07f, red)
    box(-0.41f, floor + 0.85f, -0.07f, -0.27f, floor + 1.45f, 0.07f, red)
    return b.solid
}

/** The pilot's best race, larger than life so that it can be seen from far behind. */
internal fun ghostFaces(drone: DroneModel): List<WorldFace> {
    val still = Motors.flatMapIndexed { i, at ->
        (drone.blades(i) + drone.hub).map { face -> face.copy(pts = face.pts.map { Vec3(it.x + at.x, it.y + at.y, it.z + at.z) }) }
    }
    return (drone.body + still).map { face ->
        face.copy(pts = face.pts.map { Vec3(it.x * GHOST_SIZE, it.y * GHOST_SIZE, it.z * GHOST_SIZE) }, color = GhostBlue, finish = Finish.MATTE, colors = null)
    }
}

private const val GHOST_SIZE = 2.6f
private val GhostBlue = Color(0xFF35C8FF)

private const val RING_SIDES = 28
private const val TUBE_SIDES = 6
private const val TARGET_SIDES = 24
private const val PAINT_LIFT = 0.05f
