package yard.drone.app.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import yard.drone.app.protocol.Axes
import yard.drone.app.sim.SpeedMode

/** The colours of the lesson: what glows, what was right, and what was not. */
internal val GuideRight = Color(0xFF5FD38A)
internal val GuideWrong = Color(0xFFFF7A66)

/**
 * A remote with the buttons where an RC-N1 has them, and a phone in its holder. One unit is about a third of a
 * millimetre. It is drawn here from scratch, without anybody's logo on it.
 */
internal class RemotePicture(private val words: TextMeasurer) {
    private fun path(text: String) = PathParser().parsePathString(text).toPath()

    private val shell = path(SHELL)
    private val topLine = path(TOP_LINE)
    private val shoulder = path(SHOULDER)
    private val hump = path(HUMP)
    private val holder = path(HOLDER)
    private val cable = path("M524,-40 h30 q8,0 8,8 v0 q34,20 34,78 q0,82 -84,80")
    private val neck = path("M262,74 h93 l6,52 h-105 z")
    private val topClaw = path("M218,-166 l5,-7 h38 l4,6 v44 h-38 l-9,-8 z")
    private val lowClaw = path("M224,72 h40 v18 h-46 z")
    private val camera = path("M-5,-2.5 h2 l1,-1.7 h4 l1,1.7 h2 v6 h-10 z M-1.6,1.7 a2,2 0 0 0 3.3,-0.6 M1.6,-0.7 a2,2 0 0 0 -3.3,0.6")
    private val home = path("M-9.5,-4 V6 M-3.7,-4 V6 M-9.5,1.2 h5.8")
    private val homeTip = path("M-9,-7.5 h5 l-2.5,2.5 z")
    private val power = path("M-4,-3.5 a6,6 0 1 0 8,0 M0,-7 V0")
    private val brackets = path("M-14,-18.5 h5 v5 M0,-18.5 v5 M14,-18.5 h-5 v5")

    private val shellPaint = Brush.verticalGradient(0f to Color(0xFFC4C6CA), 0.6f to Color(0xFFB9BCC1), 1f to Color(0xFFA3A6AB), startY = 116f, endY = 392f)
    private val sidePaint = Brush.horizontalGradient(
        0f to shade(0.24f), 0.05f to shade(0.06f), 0.1f to shade(0f), 0.9f to shade(0f), 0.95f to shade(0.06f), 1f to shade(0.24f), startX = 97f, endX = 520f,
    )
    private val footPaint = Brush.verticalGradient(0.86f to shade(0f), 1f to shade(0.2f), startY = 116f, endY = 392f)
    private val ringPaint = Brush.verticalGradient(listOf(Color(0xFFA5A7AA), Color(0xFFD2D4D6)), startY = -40f, endY = 40f)
    private val domePaint = Brush.radialGradient(0f to Color(0xFF4A4B4E), 0.55f to Color(0xFF242527), 1f to Color(0xFF141415), center = Offset(0f, -9f), radius = 41f)
    private val dropPaint = Brush.radialGradient(0.78f to shade(0.34f), 1f to shade(0f), center = Offset(0f, 3f), radius = 48f)

    private fun dark(top: Float, bottom: Float) = Brush.verticalGradient(listOf(Color(0xFF2A2B2D), Color(0xFF4B4D50)), startY = top, endY = bottom)
    private fun edge(top: Float, bottom: Float) = Brush.verticalGradient(listOf(Color(0xFF1C1D1F), Color(0xFF303235)), startY = top, endY = bottom)
    private fun key(reach: Float) = Brush.verticalGradient(listOf(Color(0xFF6B6D71), Color(0xFF45474A)), startY = -reach, endY = reach)

    /** What is lit, in which colour, and which other part is wrong now. */
    class Look(val lit: RemotePart?, val color: Color, val wrong: RemotePart?, val axes: Axes, val mode: SpeedMode, val labelled: Float)

    fun DrawScope.phone() {
        drawPath(cable, Color(0xFF17181A), style = Stroke(11f, cap = StrokeCap.Round))
        translate(-2f, -2f) { drawPath(cable, Color(0xFF3A3C3F), style = Stroke(3f, cap = StrokeCap.Round)) }
        box(Color(0xFF232426), 522f, -54f, 44f, 30f, 4f)
        box(Color(0xFF303235), 556f, -58f, 11f, 38f, 3f)
        drawPath(neck, Color(0xFF26282A))
        val glass = RemoteGuide.GLASS
        clipPath(glassPath, ClipOp.Difference) {
            box(Color(0xFF8A7D78), glass.left - 9f, glass.top - 9f, glass.width + 18f, glass.height + 18f, 31f)
            box(Color(0xFF0B0B0C), glass.left - 7f, glass.top - 7f, glass.width + 14f, glass.height + 14f, 29f)
        }
        both { drawPath(topClaw, dark(-173f, -123f)) }
        box(Color(0xFF37393C), 262f, -163f, 93f, 28f, 0f)
        box(Color(0xFF1A1B1C), 290f, -163f, 37f, 4f, 2f)
        both { drawPath(lowClaw, Color(0xFF26282A)) }
    }

    fun DrawScope.remote(look: Look) {
        scale(1f, 22f / 215f, Offset(MIDDLE, 388f)) {
            drawCircle(Brush.radialGradient(0.4f to shade(0.55f), 1f to shade(0f), center = Offset(MIDDLE, 388f), radius = 215f), 215f, Offset(MIDDLE, 388f))
        }
        drawRect(dark(110f, 126f), Offset(262f, 110f), Size(93f, 16f))
        box(Color(0xFF111111), 287f, 113.5f, 43f, 3f, 1.5f)
        for (x in listOf(264.5f, 352.5f)) drawLine(Color(0xFF111111), Offset(x, 109.5f), Offset(x, 125f), 1.5f)
        both { drawPath(holder, dark(103.5f, 125f)) }
        top(RemotePart.DIAL, look) { it() }
        top(RemotePart.SHUTTER, look) { mirrored(it) }
        drawPath(shell, shellPaint)
        drawPath(shell, sidePaint)
        drawPath(shell, footPaint)
        both { drawPath(topLine, Color.White.copy(alpha = 0.6f), style = Stroke(1f)) }

        stick(RemotePart.LEFT, look, look.axes.leftX, look.axes.leftY)
        stick(RemotePart.RIGHT, look, look.axes.rightX, look.axes.rightY)
        button(RemotePart.FN.at, 9.5f, look, RemotePart.FN) { ink, _ -> label("Fn", Offset(0f, 0f), 8f, ink, FontWeight.Medium) }
        button(RemotePart.MODE.at, 9.5f, look, RemotePart.MODE) { ink, _ -> drawPath(camera, ink, style = Stroke(1.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        button(RemotePart.PAUSE.at, 15.5f, look, RemotePart.PAUSE) { ink, second ->
            drawPath(home, ink, style = Stroke(2.1f))
            drawPath(homeTip, ink)
            drawLine(ink, Offset(0f, -8f), Offset(0f, 8f), 1.4f)
            for (x in listOf(4.3f, 8.6f)) drawLine(second, Offset(x, -4.5f), Offset(x, 5f), 2.5f)
        }
        button(POWER, 15.5f, look, null) { ink, _ -> drawPath(power, ink, style = Stroke(1.7f, cap = StrokeCap.Round)) }
        if (look.labelled > 0f) label("Power", POWER + Offset(0f, 28f), 15f, Color(0xFF3A3D41).copy(alpha = look.labelled), FontWeight.Bold)
        switch(look)
        for (i in 0..3) drawCircle(if (i < 3) Color.White else Color(0xFF4D4F52), 2.6f, Offset(MIDDLE - 25.5f + 17f * i, 320f))
    }

    /** The dial or the shutter, which look over the top edge. */
    private fun DrawScope.top(part: RemotePart, look: Look, side: DrawScope.(DrawScope.() -> Unit) -> Unit) {
        side { drawPath(shoulder, edge(101.5f, 126.5f)) }
        val color = look.colorOf(part) ?: return
        halo(part.at + Offset(0f, 2f), 40f, color)
        side { drawPath(hump, color) }
    }

    private fun Look.colorOf(part: RemotePart?): Color? = when (part) {
        null -> null
        wrong -> GuideWrong
        lit -> color
        else -> null
    }

    private fun DrawScope.stick(part: RemotePart, look: Look, x: Float, y: Float) = translate(part.at.x, part.at.y) {
        val color = look.colorOf(part)
        if (color != null) halo(Offset.Zero, 66f, color)
        drawCircle(dropPaint, 48f, Offset(0f, 3f))
        drawCircle(ringPaint, 40f, Offset.Zero)
        drawCircle(Color.White.copy(alpha = 0.6f), 36.5f, Offset.Zero, style = Stroke(0.8f))
        drawCircle(Color(0xFF0F1011), 30.5f, Offset.Zero)
        val dx = x * STICK_REACH
        val dy = -y * STICK_REACH
        translate(dx * 0.5f, dy * 0.5f) { drawCircle(domePaint, 29.5f, Offset.Zero) }
        translate(dx, dy - 1f) {
            val ink = if (color == null) Color(0xFFF4F4F4) else Ink
            drawCircle(Color(0xFF1D1E20), 13.5f, Offset.Zero)
            drawCircle(color ?: Color(0xFF6D6F72), 12f, Offset.Zero)
            for (i in 0 until 18) rotate(i * 20f, Offset.Zero) { drawLine(ink, Offset(0f, -3.2f), Offset(0f, -9.5f), 1.1f, StrokeCap.Round) }
            drawCircle(ink, 2.6f, Offset.Zero)
        }
    }

    private fun DrawScope.button(at: Offset, reach: Float, look: Look, part: RemotePart?, icon: DrawScope.(Color, Color) -> Unit) = translate(at.x, at.y) {
        val color = look.colorOf(part)
        if (color != null) halo(Offset.Zero, reach * 2.5f, color)
        drawCircle(Color(0xFF8F9296), reach + 2.5f, Offset.Zero)
        drawCircle(Color(0xFF26282A), reach + 1f, Offset.Zero)
        if (color == null) drawCircle(key(reach), reach, Offset.Zero) else drawCircle(color, reach, Offset.Zero)
        icon(if (color == null) Color(0xFFF2F3F4) else Ink, if (color == null) Orange else Ink)
    }

    private fun DrawScope.switch(look: Look) = translate(RemotePart.SWITCH.at.x, RemotePart.SWITCH.at.y) {
        val color = look.colorOf(RemotePart.SWITCH)
        if (color != null) scale(1f, 0.63f, Offset.Zero) { halo(Offset.Zero, 48f, color) }
        box(color ?: Color(0xFF55575A), -24f, -10.5f, 48f, 21f, 10.5f)
        box(Color(0xFF1C1D1F), -19f, -8f, 38f, 16f, 8f)
        for (i in 0 until 12) drawLine(Color(0xFF4D4F52), Offset(-15f + i * 2.7f, -5.5f), Offset(-15f + i * 2.7f, 5.5f), 1f)
        val now = look.mode.ordinal - 1
        box(Orange, now * 11f - 2.5f, -7f, 5f, 8f, 1f)
        for ((i, letter) in listOf("C", "N", "S").withIndex()) label(letter, Offset((i - 1) * 12.5f, -26f), 12f, if (i - 1 == now) Orange else Color.White, FontWeight.Medium)
        drawPath(brackets, Color.White, style = Stroke(1f))
    }

    private fun DrawScope.halo(at: Offset, reach: Float, color: Color) = drawCircle(
        Brush.radialGradient(0.3f to color.copy(alpha = 0.9f), 0.6f to color.copy(alpha = 0.35f), 1f to color.copy(alpha = 0f), center = at, radius = reach), reach, at,
    )

    private fun DrawScope.box(color: Color, x: Float, y: Float, width: Float, height: Float, round: Float) =
        drawRoundRect(color, Offset(x, y), Size(width, height), CornerRadius(round))

    /** Around [at], in the middle. */
    private fun DrawScope.label(text: String, at: Offset, size: Float, color: Color, weight: FontWeight) {
        val laid = words.measure(text, TextStyle(fontSize = size.sp, fontWeight = weight), density = Density(1f))
        drawText(laid, color, at - Offset(laid.size.width / 2f, laid.size.height / 2f))
    }

    /** The left half of something, and the same on the right. */
    private fun DrawScope.both(draw: DrawScope.() -> Unit) {
        draw()
        mirrored(draw)
    }

    private fun DrawScope.mirrored(draw: DrawScope.() -> Unit) = scale(-1f, 1f, Offset(MIDDLE, 0f)) { draw() }

    companion object {
        private const val MIDDLE = 308.5f
        private const val STICK_REACH = 11f
        private val POWER = Offset(381f, 258f)
        private val Orange = Color(0xFFF08A4B)
        val glassPath = Path().apply { addRoundRect(RoundRect(RemoteGuide.GLASS, CornerRadius(22f))) }

        private fun shade(alpha: Float) = Color.Black.copy(alpha = alpha)

        private const val TOP_LINE = "M104.5,133 Q104.5,128.5 109,127 L166,117.3 Q170,116 176,116 L214,116 Q220,116 224,119.5 Q229,124 236,124 L308.5,124"
        private const val SHELL = "M308.5,124 L236,124 Q229,124 224,119.5 Q220,116 214,116 L176,116 Q170,116 166,117.3 L109,127 Q104.5,128.5 104.2,133 " +
            "L97.5,300 Q96.5,342 104,356 Q109,365 122,371 L158,388 Q166,392 176,392 L441,392 Q451,392 459,388 L495,371 Q508,365 513,356 Q520.5,342 519.5,300 " +
            "L512.8,133 Q512.5,128.5 508,127 L451,117.3 Q447,116 441,116 L403,116 Q397,116 393,119.5 Q388,124 381,124 Z"
        private const val SHOULDER = "M115,126.5 L167,108.8 L177,107 L181.5,102.5 Q182.5,101.5 184,101.5 L203,101.5 Q205,101.5 206,103 L211,112 L211,117 L172,117.5 Z"
        private const val HUMP = "M177,107 L181.5,102.5 Q182.5,101.5 184,101.5 L203,101.5 Q205,101.5 206,103 L211,112 L211,117.5 L177,117.5 Z"
        private const val HOLDER = "M216,113 L220,105 Q221,103.5 223,103.5 L256,103.5 Q258,103.5 259,105 L262.5,110.5 L262.5,125 L234,125 Q226,121 222,117 Z"
    }
}
