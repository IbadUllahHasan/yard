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
)

/** Position (3 floats), the way it faces (4 shorts), color and pattern (4 bytes), finish (4 bytes). */
internal const val VERTEX_BYTES = 28
private const val PART_METERS = 100f
private const val FAR_PART_METERS = 1_500f

/** Indices are 16 bits. */
private const val MAX_VERTICES = 65_000

internal fun meshParts(world: BuiltWorld): List<MeshPart> =
    partsOf(world.ground, castsShadow = false) + partsOf(world.solid, castsShadow = true)

internal fun waterParts(world: BuiltWorld): List<MeshPart> = partsOf(world.water, castsShadow = false)

private fun partsOf(faces: List<WorldFace>, castsShadow: Boolean): List<MeshPart> =
    faces.groupBy { face ->
        val x = face.pts.sumOf { it.x.toDouble() } / face.pts.size
        val z = face.pts.sumOf { it.z.toDouble() } / face.pts.size
        // The hills are far away and few, so they go in much bigger stretches.
        val cell = if (hypot(x, z) > 270.0) FAR_PART_METERS else PART_METERS
        Triple(cell, floor(x / cell).toInt(), floor(z / cell).toInt())
    }.values.flatMap { split(it) }.map { meshOf(it, castsShadow) }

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

internal fun meshOf(faces: List<WorldFace>, castsShadow: Boolean): MeshPart {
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
