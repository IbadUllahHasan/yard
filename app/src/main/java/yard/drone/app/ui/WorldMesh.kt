package yard.drone.app.ui

import androidx.compose.ui.graphics.Color
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A stretch of a map, ready for the graphics chip. A map is cut into these so that whatever is
 * outside the picture is skipped.
 *
 * The scene is right-handed: its z is the map's z the other way around, toward the south.
 */
internal class MeshPart(
    val vertices: ByteBuffer,
    val indices: ByteBuffer,
    val vertexCount: Int,
    val indexCount: Int,
    val center: FloatArray,
    val half: FloatArray,
    /** The ground catches shadows but does not throw any. */
    val castsShadow: Boolean,
    /** Only drawn from closer than [ScenePainter.SMALL_METERS]. */
    val isSmall: Boolean = false,
)

/** Position (3 floats), the way it faces (4 shorts), color and pattern (4 bytes), finish (4 bytes). */
internal const val VERTEX_BYTES = 28
private const val POOL_SIDES = 14
private const val POOL_LIFT = 0.05f
private const val PART_METERS = 100f
private const val OUTER_PART_METERS = 330f
private const val MIDDLE_METERS = 270f
private const val FAR_PART_METERS = 1_500f

/** Indices are 16 bits. */
private const val MAX_VERTICES = 65_000

/** Whether a small part is close enough to be drawn. [x] and [z] are the scene's, and [zoom] brings it closer. */
internal fun MeshPart.isNear(x: Float, z: Float, zoom: Float = 1f): Boolean =
    hypot(center[0] - x, center[2] - z) - hypot(half[0], half[2]) < ScenePainter.SMALL_METERS * zoom

internal fun meshParts(world: BuiltWorld): List<MeshPart> =
    partsOf(world.ground, world.hillsFrom, castsShadow = false) + partsOf(world.solid, world.hillsFrom, castsShadow = true) +
        partsOf(world.small, world.hillsFrom, castsShadow = true, isSmall = true)

internal fun waterParts(world: BuiltWorld): List<MeshPart> = partsOf(world.water, world.hillsFrom, castsShadow = false)

/** A pool of light on the ground under each street light. Bright in the middle, and gone at the rim. */
internal fun lampParts(world: BuiltWorld): List<MeshPart> =
    partsOf(world.lamps.flatMap { poolFaces(it, 7.5f, Color(0xFFB0864E)) }, world.hillsFrom, castsShadow = false, isSmall = true)

private fun poolFaces(at: Vec3, r: Float, color: Color): List<WorldFace> = List(POOL_SIDES) { i ->
    fun rim(n: Int): Vec3 {
        val a = 2.0 * Math.PI * n / POOL_SIDES
        return Vec3(at.x + r * kotlin.math.cos(a).toFloat(), at.y + POOL_LIFT, at.z + r * kotlin.math.sin(a).toFloat())
    }
    WorldFace(
        listOf(Vec3(at.x, at.y + POOL_LIFT, at.z), rim(i), rim(i + 1)), Vec3(0f, 1f, 0f), color,
        colors = listOf(color, Color.Black, Color.Black),
    )
}

/** What the headlights of a car that looks north put on the street ahead of it. */
internal fun beamFaces(): List<WorldFace> {
    val near = Color(0xFF9C9684)
    val dim = Color(0xFF47443B)
    fun at(x: Float, z: Float) = Vec3(x, POOL_LIFT, z)
    fun face(a: Vec3, b: Vec3, c: Vec3, d: Vec3, colors: List<Color>) = WorldFace(listOf(a, b, c, d), Vec3(0f, 1f, 0f), near, colors = colors)
    return listOf(
        face(at(-0.8f, 2.3f), at(0.8f, 2.3f), at(1.6f, 8f), at(-1.6f, 8f), listOf(dim, dim, near, near)),
        face(at(-1.6f, 8f), at(1.6f, 8f), at(2.6f, 19f), at(-2.6f, 19f), listOf(near, near, Color.Black, Color.Black)),
        face(at(0.8f, 2.3f), at(1.9f, 2.6f), at(4f, 9f), at(1.6f, 8f), listOf(dim, Color.Black, Color.Black, near)),
        face(at(-0.8f, 2.3f), at(-1.6f, 8f), at(-4f, 9f), at(-1.9f, 2.6f), listOf(dim, near, Color.Black, Color.Black)),
        face(at(1.6f, 8f), at(4f, 9f), at(5f, 17f), at(2.6f, 19f), listOf(near, Color.Black, Color.Black, Color.Black)),
        face(at(-1.6f, 8f), at(-2.6f, 19f), at(-5f, 17f), at(-4f, 9f), listOf(near, Color.Black, Color.Black, Color.Black)),
    )
}

/** Drops to be: where each starts in its box, and which corner of its streak this is. */
internal fun rainPart(drops: Int): MeshPart {
    val vertices = ByteBuffer.allocateDirect(drops * 4 * VERTEX_BYTES).order(ByteOrder.nativeOrder())
    val indices = ByteBuffer.allocateDirect(drops * 6 * 2).order(ByteOrder.nativeOrder())
    val random = kotlin.random.Random(3)
    repeat(drops) { drop ->
        val at = FloatArray(3) { random.nextFloat() }
        for ((x, y) in listOf(0 to 0, 1 to 0, 1 to 1, 0 to 1)) {
            at.forEach(vertices::putFloat)
            repeat(3) { vertices.putShort(0) }
            vertices.putShort(32767)
            vertices.putInt(-1)
            vertices.put((x * 255).toByte()).put((y * 255).toByte()).putShort(0)
        }
        for (corner in listOf(0, 1, 2, 0, 2, 3)) indices.putShort((drop * 4 + corner).toShort())
    }
    vertices.flip()
    indices.flip()
    return MeshPart(vertices, indices, drops * 4, drops * 6, FloatArray(3), FloatArray(3) { 1e4f }, castsShadow = false)
}

private fun partsOf(faces: List<WorldFace>, hillsFrom: Float, castsShadow: Boolean, isSmall: Boolean = false): List<MeshPart> =
    faces.groupBy { face ->
        val x = face.pts.sumOf { it.x.toDouble() } / face.pts.size
        val z = face.pts.sumOf { it.z.toDouble() } / face.pts.size
        // The hills are far away and few, so they go in much bigger stretches.
        val away = hypot(x, z)
        val cell = when {
            away > hillsFrom -> FAR_PART_METERS
            // Past the middle of a large map each stretch has less in it.
            away > MIDDLE_METERS && !isSmall -> OUTER_PART_METERS
            else -> PART_METERS
        }
        Triple(cell, floor(x / cell).toInt(), floor(z / cell).toInt())
    }.values.flatMap { split(it) }.map { meshOf(it, castsShadow, isSmall) }

private fun split(faces: List<WorldFace>): List<List<WorldFace>> {
    val out = ArrayList<List<WorldFace>>()
    var part = ArrayList<WorldFace>()
    var vertices = 0
    for (face in faces) {
        if (vertices + face.pts.size > MAX_VERTICES) {
            out += part
            part = ArrayList()
            vertices = 0
        }
        part += face
        vertices += face.pts.size
    }
    out += part
    return out
}

internal fun meshOf(faces: List<WorldFace>, castsShadow: Boolean, isSmall: Boolean = false): MeshPart {
    val vertexCount = faces.sumOf { it.pts.size }
    val indexCount = faces.sumOf { (it.pts.size - 2) * 3 }
    val vertices = ByteBuffer.allocateDirect(vertexCount * VERTEX_BYTES).order(ByteOrder.nativeOrder())
    val indices = ByteBuffer.allocateDirect(indexCount * 2).order(ByteOrder.nativeOrder())
    val low = FloatArray(3) { Float.POSITIVE_INFINITY }
    val high = FloatArray(3) { Float.NEGATIVE_INFINITY }
    var first = 0
    for (face in faces) {
        for ((i, p) in face.pts.withIndex()) {
            val at = floatArrayOf(p.x, p.y, -p.z)
            for (axis in 0..2) {
                vertices.putFloat(at[axis])
                low[axis] = min(low[axis], at[axis])
                high[axis] = max(high[axis], at[axis])
            }
            val n = face.normals?.get(i) ?: face.normal
            for (part in facing(n.x, n.y, -n.z)) vertices.putShort((part * 32767f).roundToInt().toShort())
            putColor(vertices, face.colors?.get(i) ?: face.color, face.shade?.get(i) ?: 1f, face.finish.pattern)
            putFinish(vertices, face.finish)
        }
        val flipped = windsAwayFrom(face)
        for (i in 1 until face.pts.size - 1) {
            indices.putShort(first.toShort())
            indices.putShort((first + if (flipped) i + 1 else i).toShort())
            indices.putShort((first + if (flipped) i else i + 1).toShort())
        }
        first += face.pts.size
    }
    vertices.flip()
    indices.flip()
    return MeshPart(
        vertices, indices, vertexCount, indexCount,
        center = FloatArray(3) { (low[it] + high[it]) / 2f },
        // Room for trees that lean in the wind.
        half = FloatArray(3) { (high[it] - low[it]) / 2f + 0.3f },
        castsShadow,
        isSmall,
    )
}

/** The turn that takes straight ahead (0, 0, 1) to this direction, as x, y, z, w with w above zero. */
internal fun facing(nx: Float, ny: Float, nz: Float): FloatArray {
    if (nz < -0.9999f) return floatArrayOf(1f, 0f, 0f, 1f / 32767f)
    val w = sqrt((1f + nz) / 2f)
    return floatArrayOf(-ny / (2f * w), nx / (2f * w), 0f, w)
}

/** Whether the corners run clockwise when the face is looked at from its front, in the scene's axes. */
private fun windsAwayFrom(face: WorldFace): Boolean {
    // Newell's sum, which copes with corners that lie on one line.
    var x = 0f
    var y = 0f
    var z = 0f
    for (i in face.pts.indices) {
        val a = face.pts[i]
        val b = face.pts[(i + 1) % face.pts.size]
        x += (a.y - b.y) * (-a.z - b.z)
        y += (-a.z + b.z) * (a.x + b.x)
        z += (a.x - b.x) * (a.y + b.y)
    }
    return x * face.normal.x + y * face.normal.y - z * face.normal.z < 0f
}

private fun putColor(into: ByteBuffer, color: Color, shade: Float, pattern: Pattern) {
    fun byte(value: Float) = (value * shade * 255f).roundToInt().coerceIn(0, 255).toByte()
    into.put(byte(color.red)).put(byte(color.green)).put(byte(color.blue))
    // The middle of the sixteenth that stands for the pattern, so that rounding cannot turn it into its neighbor.
    into.put((pattern.number * 16 + 8).toByte())
}

private fun putFinish(into: ByteBuffer, finish: Finish) {
    fun byte(value: Float) = (value * 255f).roundToInt().coerceIn(0, 255).toByte()
    into.put(byte(finish.roughness)).put(byte(finish.sway)).put(byte(finish.speckle)).put(byte(finish.speckleSize))
}
