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

/** The drone without its propellers. It looks north, and its feet are at height 0. */
internal fun droneFaces(): List<WorldFace> {
    val b = WorldBuilder()
    val faces = b.solid
    val shell = Color(0xFFC3C8CC)
    val dark = Color(0xFF3A4046)
    b.addBox(faces, -0.045f, 0.045f, -0.10f, 0.045f, 0.105f, 0.10f, shell, Finish.PAINT)
    b.addBox(faces, -0.035f, 0.105f, -0.085f, 0.035f, 0.118f, 0.05f, dark, Finish.PAINT)
    // The camera under the nose.
    b.addBox(faces, -0.025f, 0.035f, 0.10f, 0.025f, 0.08f, 0.135f, dark, Finish.PAINT)
    b.addBox(faces, -0.012f, 0.046f, 0.135f, 0.012f, 0.07f, 0.14f, Color(0xFF101418), Finish.GLOSS)
    for ((x, z) in MOTOR_SPOTS) {
        val front = z > 0f
        for (part in 0 until ARM_PARTS) {
            val from = 0.2f + 0.8f * part / ARM_PARTS
            val to = 0.2f + 0.8f * (part + 1) / ARM_PARTS
            b.addBox(
                faces,
                minOf(x * from, x * to) - 0.008f, 0.072f, minOf(z * from, z * to) - 0.008f,
                maxOf(x * from, x * to) + 0.008f, 0.09f, maxOf(z * from, z * to) + 0.008f,
                shell, Finish.PAINT,
            )
        }
        b.addBox(faces, x - 0.014f, 0.06f, z - 0.014f, x + 0.014f, PROP_HEIGHT - 0.004f, z + 0.014f, dark, Finish.PAINT)
        b.addBox(faces, x - 0.007f, 0f, z - 0.007f, x + 0.007f, 0.06f, z + 0.007f, shell, Finish.PAINT)
        val light = if (front) Color(0xFFFF3B30) else Color(0xFF35D65B)
        b.addBox(faces, x - 0.01f, 0.05f, z - 0.018f, x + 0.01f, 0.06f, z + 0.018f, light, Finish.PAINT)
    }
    return faces
}

/** The pilot's best race, larger than life so that it can be seen from far behind. */
internal fun ghostFaces(): List<WorldFace> {
    val still = MOTOR_SPOTS.flatMap { (x, z) ->
        propFaces().map { face -> face.copy(pts = face.pts.map { Vec3(it.x + x, it.y + PROP_HEIGHT, it.z + z) }) }
    }
    return (droneFaces() + still).map { face ->
        face.copy(pts = face.pts.map { Vec3(it.x * GHOST_SIZE, it.y * GHOST_SIZE, it.z * GHOST_SIZE) }, color = GhostBlue, finish = Finish.MATTE, colors = null)
    }
}

private const val GHOST_SIZE = 2.6f
private val GhostBlue = Color(0xFF35C8FF)

/** One propeller around the origin. */
internal fun propFaces(): List<WorldFace> {
    val b = WorldBuilder()
    b.addBox(b.solid, -0.118f, 0f, -0.009f, 0.118f, 0.003f, 0.009f, Color(0xFF22272C), Finish.PAINT)
    for (end in listOf(-1f, 1f)) {
        val x0 = minOf(end * 0.1f, end * 0.118f)
        b.addBox(b.solid, x0, 0.0005f, -0.0095f, x0 + 0.018f, 0.0035f, 0.0095f, GoalOrange, Finish.PAINT)
    }
    return b.solid
}

/** Where the motors are: east and north of the middle while the drone looks north. */
internal val MOTOR_SPOTS = listOf(-0.135f to 0.115f, 0.135f to 0.115f, -0.135f to -0.115f, 0.135f to -0.115f)
internal const val PROP_HEIGHT = 0.115f

private const val ARM_PARTS = 5
private const val RING_SIDES = 28
private const val TUBE_SIDES = 6
private const val TARGET_SIDES = 24
private const val PAINT_LIFT = 0.05f
