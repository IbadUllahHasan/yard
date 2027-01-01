package yard.drone.app.ui

import androidx.compose.ui.graphics.Color
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Where the propellers turn, while the drone looks north. The front ones are higher. Neighbours turn opposite ways. */
internal val Motors = listOf(Vec3(-0.135f, 0.0860f, 0.088f), Vec3(0.135f, 0.0860f, 0.088f), Vec3(-0.135f, 0.0640f, -0.118f), Vec3(0.135f, 0.0640f, -0.118f))

/** From the middle of a propeller to its end, and from which part of that on it has the color [PropTip]. */
internal const val PROP_REACH = 0.0965f
internal const val PROP_TIP_FROM = 0.92f
internal val PropTip = Color(0xFFF26A21)

/** Whether the motor with this number turns to the left. */
internal fun turnsLeft(motor: Int) = motor == 1 || motor == 2

/** The drone as `drone.mesh` has it: all but its propellers, the blades of each kind of propeller around the origin, and what holds them. */
internal class DroneModel(val body: List<WorldFace>, val right: List<WorldFace>, val left: List<WorldFace>, val hub: List<WorldFace>) {
    fun blades(motor: Int) = if (turnsLeft(motor)) left else right

    /** Short numbers instead of [WorldFace]s: hundredths of a millimeter, and a byte for whatever is seen and not measured. */
    fun pack(): ByteArray {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        for (faces in listOf(body, right, left, hub)) {
            out.writeShort(faces.size)
            for (face in faces) {
                out.writeByte(face.pts.size)
                out.writeByte(Finishes.indexOf(face.finish).also { require(it >= 0) { "${face.finish} is not packed" } })
                for (part in listOf(face.color.red, face.color.green, face.color.blue)) out.writeByte((part * 255f).roundToInt())
                for ((i, p) in face.pts.withIndex()) {
                    for (at in listOf(p.x, p.y, p.z)) out.writeShort((at / GRAIN).roundToInt())
                    val n = face.normals?.get(i) ?: face.normal
                    for (way in listOf(n.x, n.y, n.z)) out.writeByte((way * 127f).roundToInt())
                    out.writeByte(((face.shade?.get(i) ?: 1f) * 255f).roundToInt())
                }
            }
        }
        return bytes.toByteArray()
    }

    companion object {
        private const val GRAIN = 0.00001f
        private val Finishes = listOf(Finish.SHELL, Finish.SATIN, Finish.MATTE, Finish.GLOSS, Finish.LAMP)

        fun unpack(from: ByteBuffer): DroneModel {
            val data = from.duplicate().order(ByteOrder.BIG_ENDIAN)
            fun byte() = data.get().toInt() and 0xFF
            fun faces() = List(data.short.toInt() and 0xFFFF) {
                val corners = byte()
                val finish = Finishes[byte()]
                val color = Color(byte(), byte(), byte())
                val pts = ArrayList<Vec3>(corners)
                val normals = ArrayList<Vec3>(corners)
                val shade = ArrayList<Float>(corners)
                repeat(corners) {
                    pts += Vec3(data.short * GRAIN, data.short * GRAIN, data.short * GRAIN)
                    normals += unit(data.get().toFloat(), data.get().toFloat(), data.get().toFloat())
                    shade += byte() / 255f
                }
                val all = normals.fold(Vec3(0f, 0f, 0f)) { a, b -> Vec3(a.x + b.x, a.y + b.y, a.z + b.z) }
                WorldFace(pts, unit(all.x, all.y, all.z), color, finish, shade, normals)
            }
            return DroneModel(faces(), faces(), faces(), faces())
        }
    }
}

/** A turning propeller as the eye sees it: a thin haze, thicker behind each of its two blades. See materials/blur.mat. */
internal fun blurFaces(left: Boolean): List<WorldFace> {
    val sides = 60
    val stops = listOf(0.10f, 0.32f, 0.70f, PROP_TIP_FROM - 0.005f, PROP_TIP_FROM + 0.005f, 0.965f, 1f)
    fun tone(r: Int, i: Int): Color {
        val turn = (i % sides) / sides.toFloat() * 2f
        val behind = (turn - floor(turn)).let { if (left) it else 1f - it }
        val smear = (1f - behind).coerceIn(0f, 1f).pow(3.2f) * smoothEdge(behind)
        val at = stops[r]
        val cover = when (r) {
            0 -> 0.42f
            1 -> 0.30f + 0.40f * smear
            2 -> 0.24f + 0.50f * smear
            3 -> 0.21f + 0.50f * smear
            4 -> 0.10f + 0.26f * smear
            5 -> 0.07f + 0.22f * smear
            else -> 0f
        }
        val tip = if (at > PROP_TIP_FROM) 1f else 0f
        return Color(cover, tip, 0.4f + 0.6f * smear)
    }
    fun at(r: Int, i: Int): Vec3 = (2f * PI.toFloat() * i / sides).let { a -> Vec3(cos(a) * stops[r] * PROP_REACH, 0.003f + 0.004f * stops[r] * stops[r], sin(a) * stops[r] * PROP_REACH) }
    val out = ArrayList<WorldFace>()
    for (r in 0 until stops.lastIndex) for (i in 0 until sides) {
        val spots = listOf(r to i, r to i + 1, r + 1 to i + 1, r + 1 to i)
        out += WorldFace(spots.map { at(it.first, it.second) }, Vec3(0f, 1f, 0f), Color.White, colors = spots.map { tone(it.first, it.second) })
    }
    return out
}

private fun smoothEdge(behind: Float) = (behind / 0.05f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
