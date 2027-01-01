package yard.drone.app.ui

import androidx.compose.ui.graphics.Color
import kotlin.math.PI

/**
 * The shape of the drone, drawn by us after the proportions of a small folding drone of 249 g, 1.6 times as large.
 * The app does not work this out on the phone. It loads `drone.mesh`, which [DroneMeshTest] writes.
 */
internal fun droneShape(): DroneModel = DroneModel(shaded(Shape(0.42f).apply { drawBody() }.faces), blades(left = false), blades(left = true), hub())

private val Soot = Color(0xFF1B1B1A)
private val DeepGlass = Color(0xFF07090C)

/** From the middle of a motor to the post of each blade. */
private const val POST = 0.0082f

private fun blades(left: Boolean): List<WorldFace> = Shape().apply {
    paddles(PROP_REACH, 0.0245f, POST, left, Color(0xFF3F4244), PropTip, PROP_TIP_FROM)
}.faces

private fun hub(): List<WorldFace> = Shape().apply {
    // Two black posts with a screw in each.
    for (x in listOf(-POST, POST)) {
        turned(Vec3(x, 0f, 0f), Color(0xFF2C2A28), Finish.SATIN, 14, 0.0050f to -0.0020f, 0.0056f to 0.0010f, 0.0056f to 0.0078f, 0.0046f to 0.0088f, 0f to 0.0088f)
        turned(Vec3(x, 0f, 0f), Color(0xFF6E7274), Finish.SATIN, 8, 0.0024f to 0.0088f, 0.0024f to 0.0094f, 0f to 0.0092f)
    }
}.faces

private fun Vec3.mirror(x: Boolean) = if (x) Vec3(-this.x, y, z) else this

/** Yard's own mark: a Y. */
private fun Shape.mark(at: Vec3, size: Float, color: Color) {
    fun stroke(x0: Float, z0: Float, x1: Float, z1: Float) = body(
        listOf(cut(at.x + x0 * size, at.y, at.z + z0 * size, size * 0.13f, 0.0009f, square = 4f), cut(at.x + x1 * size, at.y, at.z + z1 * size, size * 0.13f, 0.0009f, square = 4f)),
        color, Finish.SATIN, 10, 1, 0.0006f,
    )
    stroke(0f, -1f, 0f, 0.02f)
    stroke(0f, 0f, -0.62f, 1f)
    stroke(0f, 0f, 0.62f, 1f)
}

/** Everything but the propellers. It looks north, and its feet are at height 0. */
private fun Shape.drawBody() {
    val shell = Color(0xFFC6C7C6)
    val silver = Color(0xFFA9ACAE)
    val dark = Color(0xFF5E5D5B)
    fun both(vararg half: Vec3) = half.toList() + half.reversed().map { Vec3(-it.x, it.y, it.z) }
    // The upper shell: a broad flat top, slanting sides, a brow in front, and the battery's lid sloping down behind.
    val top = both(Vec3(0.0210f, 0.0752f, 0.0980f), Vec3(0.0335f, 0.0757f, 0.0810f), Vec3(0.0345f, 0.0785f, 0.0440f), Vec3(0.0300f, 0.0810f, -0.0050f), Vec3(0.0262f, 0.0795f, -0.0680f), Vec3(0.0215f, 0.0785f, -0.0740f))
    val brow = both(Vec3(0.0240f, 0.0700f, 0.1055f), Vec3(0.0425f, 0.0685f, 0.0865f), Vec3(0.0470f, 0.0660f, 0.0460f), Vec3(0.0385f, 0.0665f, -0.0050f), Vec3(0.0335f, 0.0600f, -0.0790f), Vec3(0.0285f, 0.0685f, -0.0955f))
    val rim = both(Vec3(0.0220f, 0.0570f, 0.0995f), Vec3(0.0395f, 0.0550f, 0.0815f), Vec3(0.0480f, 0.0545f, 0.0450f), Vec3(0.0395f, 0.0500f, -0.0050f), Vec3(0.0350f, 0.0320f, -0.0870f), Vec3(0.0310f, 0.0290f, -0.1130f))
    val waist = brow.indices.map { i -> (brow[i] + rim[i]) * 0.5f + if (i == 5 || i == 6) Vec3(0f, 0.0010f, -0.0045f) else Vec3(0f, 0f, 0f) }
    plates(listOf(top, brow, waist, rim), 0.0019f, shell, Finish.SHELL)
    // The seam of the lid.
    inlay(Vec3(0f, 0.0797f, -0.0675f), Vec3(0f, 1f, 0.015f), 0.0500f, 0.0006f, 0.0002f, Color(0xFF8E9191), Finish.MATTE, 1)
    mark(Vec3(0f, 0.0799f, -0.0460f), 0.0075f, Color(0xFFF4F5F5))
    // The hull under it: a box, wide where the front arms are.
    fun hull(y: Float, less: Float, tail: Float) = both(
        Vec3(0.0400f - less, y, 0.0420f), Vec3(0.0445f - less, y, 0.0380f), Vec3(0.0435f - less, y, 0.0150f), Vec3(0.0385f - less, y, -0.0080f), Vec3(0.0355f - less, y + tail, -0.0850f), Vec3(0.0290f - less, y + tail, -0.1110f + less),
    )
    plates(listOf(hull(0.0560f, 0f, -0.0220f), hull(0.0240f, 0f, 0f), hull(0.0145f, 0.0050f, 0.0010f)), 0.0028f, shell, Finish.SHELL)
    // Its walls go on beside the camera.
    for (s in listOf(-1f, 1f)) {
        plates(listOf(0.0580f to 0.0790f, 0.0260f to 0.0690f, 0.0150f to 0.0610f).map { (y, z) ->
            listOf(Vec3(s * 0.0445f, y, 0.0340f), Vec3(s * 0.0430f, y, z), Vec3(s * 0.0385f, y, z), Vec3(s * 0.0385f, y, 0.0340f))
        }, 0.0014f, shell, Finish.SHELL)
        // The vents on the corners of the brow, and the ones on the sides near the back.
        val a = Vec3(s * 0.0240f, 0.0700f, 0.1055f); val b = Vec3(s * 0.0425f, 0.0685f, 0.0865f); val c = Vec3(s * 0.0395f, 0.0550f, 0.0815f); val d = Vec3(s * 0.0220f, 0.0570f, 0.0995f)
        val out = (c - a).cross(d - b).unit().let { if (it.z < 0f) it * -1f else it }
        val mid = (a + b + c + d) * 0.25f
        inlay(mid + out * 0.0008f, out, 0.0185f, 0.0110f, 0.0046f, Color(0xFF9FA2A2), Finish.SHELL, 1)
        inlay(mid + out * 0.0011f, out, 0.0168f, 0.0094f, 0.0040f, Soot, Finish.MATTE, 1)
        val slant = (top[3] - brow[4]).cross(top[4] - brow[3]).unit().let { if (it.x < 0f) it * -1f else it }
        val vent = (top[3] + brow[3]) * 0.14f + (top[4] + brow[4]) * 0.36f + slant * 0.0009f
        inlay(vent.mirror(s < 0f), slant.mirror(s < 0f), 0.0130f, 0.0046f, 0.0014f, Soot, Finish.MATTE, 1)
        // Where the front arms fold in.
        block(Vec3(s * 0.0420f, 0.0545f, 0.0250f), Vec3(0.0050f, 0.0065f, 0.0120f), Soot, Finish.MATTE, 4f, 4f, 12, 4)
        // The corners at the back, which hold the back arms.
        plates(listOf(
            listOf(Vec3(s * 0.0320f, 0.0540f, -0.0360f), Vec3(s * 0.0375f, 0.0510f, -0.0650f), Vec3(s * 0.0380f, 0.0480f, -0.0860f), Vec3(s * 0.0290f, 0.0440f, -0.1030f)),
            listOf(Vec3(s * 0.0365f, 0.0400f, -0.0320f), Vec3(s * 0.0470f, 0.0375f, -0.0660f), Vec3(s * 0.0485f, 0.0355f, -0.0880f), Vec3(s * 0.0330f, 0.0330f, -0.1110f)),
            listOf(Vec3(s * 0.0330f, 0.0155f, -0.0380f), Vec3(s * 0.0440f, 0.0160f, -0.0680f), Vec3(s * 0.0455f, 0.0160f, -0.0870f), Vec3(s * 0.0320f, 0.0170f, -0.1090f)),
        ), 0.0045f, shell, Finish.SHELL)
        // The two prongs it stands on.
        bar(listOf(Vec3(s * 0.0240f, 0.0240f, -0.1040f), Vec3(s * 0.0240f, 0.0120f, -0.1070f), Vec3(s * 0.0240f, 0.0004f, -0.1090f)), { Vec3(1f, 0f, 0f) }, listOf(0.0034f to 0.0080f, 0.0028f to 0.0052f, 0.0022f to 0.0026f), 0.0012f, shell, Finish.SHELL)
    }
    // Under the lid: two slots, and the light that shines down.
    plates(listOf(0.0310f, 0.0175f).map { y -> both(Vec3(0.0265f, y, -0.0900f), Vec3(0.0255f, y, -0.1135f)) }, 0.0016f, shell, Finish.SHELL)
    inlay(Vec3(-0.0095f, 0.0245f, -0.1139f), Vec3(0f, 0f, -1f), 0.0145f, 0.0052f, 0.0025f, Soot, Finish.MATTE)
    inlay(Vec3(0.0105f, 0.0245f, -0.1139f), Vec3(0f, 0f, -1f), 0.0180f, 0.0028f, 0.0008f, Soot, Finish.MATTE)
    block(Vec3(0f, 0.0165f, -0.1060f), Vec3(0.0085f, 0.0022f, 0.0050f), Color(0xFFB8F060), Finish.LAMP, 5f, 4f, 16, 4)
    // The strip of light on the brow.
    val face = Vec3(0f, 0.0600f - 0.0700f, 0.1010f - 0.1055f)
    inlay(Vec3(0f, 0.0650f, 0.1038f), Vec3(0f, face.z, -face.y), 0.0286f, 0.0042f, 0.0021f, Color(0xFF6E7172), Finish.MATTE)
    inlay(Vec3(0f, 0.0650f, 0.1041f), Vec3(0f, face.z, -face.y), 0.0262f, 0.0026f, 0.0013f, Color(0xFFF7FAFC), Finish.LAMP)
    // The camera: a barrel across, in a dark hollow under the brow.
    block(Vec3(0f, 0.0400f, 0.0440f), Vec3(0.0385f, 0.0170f, 0.0060f), Soot, Finish.MATTE, 8f, 8f, 16, 4)
    block(Vec3(0f, 0.0530f, 0.0720f), Vec3(0.0200f, 0.0060f, 0.0200f), Soot, Finish.MATTE, 5f, 5f, 16, 4)
    val eye = Vec3(0f, 0.0375f, 0.0830f)
    val across = Vec3(1f, 0f, 0f)
    turned(eye, dark, Finish.SHELL, 38, 0f to -0.0190f, 0.0140f to -0.0190f, 0.0140f to 0.0190f, 0f to 0.0190f, axis = across)
    for (s in listOf(-1f, 1f)) turned(eye, Color(0xFF6A6967), Finish.SHELL, 38, 0f to 0.0205f, 0.0142f to 0.0205f, 0.0150f to 0.0215f, 0.0150f to 0.0305f, 0.0136f to 0.0320f, 0f to 0.0320f, axis = Vec3(s, 0f, 0f))
    plates(listOf(0.0060f, 0.0150f).map { z -> listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).map { (x, y) -> eye + Vec3(x * 0.0175f, y * 0.0098f, z) } }, 0.0026f, dark, Finish.SHELL)
    inlay(eye + Vec3(0f, 0f, 0.0152f), Vec3(0f, 0f, 1f), 0.0310f, 0.0152f, 0.0036f, Color(0xFFB9BCBC), Finish.SATIN)
    inlay(eye + Vec3(0f, 0f, 0.0154f), Vec3(0f, 0f, 1f), 0.0300f, 0.0142f, 0.0032f, DeepGlass, Finish.GLOSS)
    for ((k, look) in listOf(0.0118f to Color(0xFF4A4D50), 0.0096f to Color(0xFF0C0E11), 0.0060f to Color(0xFF24405C), 0.0030f to Color(0xFF05070A)).withIndex())
        inlay(eye + Vec3(0.0055f, 0f, 0.0156f + k * 0.0002f), Vec3(0f, 0f, 1f), look.first, look.first, look.first / 2f, look.second, if (k == 0) Finish.SATIN else Finish.GLOSS, 5)
    // The belly: slots for air, the battery's lights and button, and what looks down.
    val down = Vec3(0f, -1f, 0f)
    for (i in 0..2) inlay(Vec3(0f, 0.0141f, -0.0060f - i * 0.0185f), down, 0.0440f, 0.0050f, 0.0016f, Soot, Finish.MATTE, 1)
    for (i in 0..3) inlay(Vec3(-0.0200f + i * 0.0065f, 0.0141f, 0.0120f), down, 0.0026f, 0.0026f, 0.0012f, if (i < 3) Color(0xFFF2FFF6) else Color(0xFF6A6D6D), if (i < 3) Finish.LAMP else Finish.MATTE, 2)
    inlay(Vec3(0.0140f, 0.0141f, 0.0120f), down, 0.0165f, 0.0110f, 0.0045f, Color(0xFFB4B6B6), Finish.SHELL)
    for (x in listOf(-0.0110f, 0.0110f)) turned(Vec3(x, 0.0152f, -0.0680f), listOf(0.0052f to 0f, 0.0045f to 0.0012f, 0f to 0.0018f), DeepGlass, Finish.GLOSS, 14, down)
    val flat = { way: Vec3 -> Vec3(0f, 1f, 0f).cross(way).unit() }
    for ((x, _, z) in Motors) {
        val s = if (x < 0f) -1f else 1f
        val front = z > 0f
        val base = if (front) 0.0665f else 0.0445f
        if (front) {
            // Deep straight bars out of the shoulders, with a flat leg under each end.
            bar(listOf(Vec3(s * 0.0390f, 0.0575f, 0.0360f), Vec3(s * 0.0600f, 0.0580f, 0.0480f), Vec3(s * 0.1290f, 0.0580f, 0.0845f)), flat, listOf(0.0072f to 0.0092f, 0.0068f to 0.0090f, 0.0062f to 0.0080f), 0.0022f, shell, Finish.SHELL)
            val out = Vec3(s * 0.83f, 0f, 0.56f)
            val foot = Vec3(x, 0f, z) + out * 0.0105f
            val along = Vec3(-0.56f * s, 0f, 0.83f)
            bar(listOf(foot + Vec3(0f, 0.0620f, 0f), foot + Vec3(0f, 0.0400f, 0f) + out * 0.0010f, foot + Vec3(0f, 0.0004f, 0f) + out * 0.0030f), { along }, listOf(0.0105f to 0.0058f, 0.0082f to 0.0046f, 0.0074f to 0.0040f), 0.0022f, shell, Finish.SHELL)
        } else {
            // Out of the corners at the back, around a bend, and level from there.
            val away = Vec3(s * 0.98f, 0.10f, 0.05f).unit()
            turned(Vec3(s * 0.0450f, 0.0265f, -0.0775f), Soot, Finish.MATTE, 20, 0.0108f to 0f, 0.0108f to 0.0042f, 0f to 0.0042f, axis = away)
            bar(listOf(Vec3(s * 0.0480f, 0.0270f, -0.0770f), Vec3(s * 0.0620f, 0.0300f, -0.0790f), Vec3(s * 0.0750f, 0.0345f, -0.0865f), Vec3(s * 0.1290f, 0.0365f, -0.1145f)), flat, listOf(0.0088f to 0.0098f, 0.0082f to 0.0098f, 0.0068f to 0.0092f, 0.0062f to 0.0072f), 0.0022f, shell, Finish.SHELL)
        }
        val at = Vec3(x, base, z)
        // The cup, a fine dark gap, and the bright can that is open on top.
        turned(at, shell, Finish.SHELL, 38, 0f to -0.0180f, 0.0140f to -0.0180f, 0.0158f to -0.0160f, 0.0162f to -0.0010f, 0.0150f to 0f)
        turned(at, Soot, Finish.MATTE, 38, 0.0149f to -0.0010f, 0.0149f to 0.0030f)
        turned(at, silver, Finish.SATIN, 38, 0.0149f to 0.0020f, 0.0154f to 0.0022f, 0.0152f to 0.0128f, 0.0146f to 0.0136f, 0.0126f to 0.0136f, 0.0122f to 0.0110f)
        turned(at, Color(0xFF1D1C1B), Finish.MATTE, 20, 0.0126f to 0.0112f, 0.0055f to 0.0112f, 0f to 0.0112f)
        turned(at, Color(0xFFB5652E), Finish.SATIN, 16, 0.0112f to 0.0112f, 0.0100f to 0.0124f, 0.0072f to 0.0124f, 0.0062f to 0.0112f)
        for (i in 0..2) block(at + Vec3(0f, 0.0126f, 0f), Vec3(0.0128f, 0.0011f, 0.0016f), silver, Finish.SATIN, 4f, 4f, 8, 4, turn = i * PI.toFloat() / 3f)
    }
}
