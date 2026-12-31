package yard.drone.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yard.drone.app.input.ControllerDesk
import yard.drone.app.input.RemoteButton
import yard.drone.app.sim.SpeedMode
import yard.drone.app.usb.LinkPhase
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sin

private val Backdrop = Color(0xFF0C1013)

/** The lesson about the remote, over everything else. The real flight picture shows through the glass of the phone. */
@Composable
internal fun RemoteGuideScreen(model: YardViewModel, guide: RemoteGuide) {
    val words = rememberTextMeasurer(cacheSize = 32)
    val picture = remember(words) { RemotePicture(words) }
    val taps = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged {
                guide.width = it.width
                guide.height = it.height
            }
            .clickable(taps, indication = null) { }
            .semantics { contentDescription = if (guide.tries) "A drawing of the remote with all its buttons" else "A drawing of the remote" },
    ) {
        if (guide.width == 0) return@Box
        Canvas(Modifier.fillMaxSize()) { backdrop(guide) }
        val laid = Modifier.fillMaxSize().graphicsLayer {
            val view = guide.view
            val at = guide.stageCorner + view.shift * guide.stageScale
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = view.scale * guide.stageScale
            scaleY = scaleX
            translationX = at.x
            translationY = at.y
        }
        Canvas(laid) { onTheGlass(guide, words) }
        Canvas(laid) { with(picture) { phone() } }
        Canvas(laid) {
            val lit = if (guide.tries) guide.lit else guide.step.part.takeIf { guide.glide > 0.7f }
            val color = if (guide.done) GuideRight else StarGold
            with(picture) { remote(RemotePicture.Look(lit, color, guide.wrong, guide.axes, guide.mode, ramp(1f - guide.closeness, 0.6f, 1f))) }
        }
        Canvas(Modifier.fillMaxSize()) {
            translate(guide.stageCorner.x, guide.stageCorner.y) {
                scale(guide.stageScale, guide.stageScale, Offset.Zero) {
                    if (guide.closeness > 0f) spotlight(guide, Rect(-guide.stageCorner / guide.stageScale, size / guide.stageScale))
                    val named = ramp(1f - guide.closeness, 0.75f, 1f)
                    if (named > 0f) names(guide, model.controller, words, named)
                }
            }
        }
        // From here on, one dp is one unit of the stage, so that the words fit the drawing on every phone.
        CompositionLocalProvider(LocalDensity provides Density(guide.stageScale, 1f)) {
            Box(
                Modifier
                    .wrapContentSize(Alignment.TopStart, unbounded = true)
                    .offset { IntOffset(guide.stageCorner.x.roundToInt(), guide.stageCorner.y.roundToInt()) }
                    .requiredSize(RemoteGuide.STAGE_WIDTH.dp, RemoteGuide.STAGE_HEIGHT.dp),
            ) {
                if (guide.tries) AllWords(model, guide) else StepWords(model, guide)
            }
        }
    }
}

private fun ramp(t: Float, from: Float, to: Float) = RemoteGuide.ease((t - from) / (to - from))

@Composable
private fun StepWords(model: YardViewModel, guide: RemoteGuide) {
    Box(Modifier.requiredSize(RemoteGuide.STAGE_WIDTH.dp, RemoteGuide.STAGE_HEIGHT.dp)) {
        Row(
            Modifier.padding(start = 28.dp, top = 14.dp).background(Color(0x990C1013), CircleShape).padding(horizontal = 9.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            for (step in RemoteStep.entries) {
                val color = if (step < guide.step || step == guide.step && guide.done) GuideRight else if (step == guide.step) StarGold else Color(0xFF5B666E)
                Box(Modifier.size(if (step == guide.step) 26.dp else 9.dp, 9.dp).background(color, CircleShape))
            }
        }
        Text(
            "Skip", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.align(Alignment.TopEnd).tappable(onClick = model::closeGuide).padding(horizontal = 28.dp, vertical = 14.dp),
        )
        val step = guide.step
        Column(Modifier.offset(578.dp, 92.dp).width(232.dp).graphicsLayer { alpha = ramp(guide.glide, 0.7f, 1f) }) {
            Text(step.where, color = Color(0xFFC8D0D6), fontSize = 13.sp, lineHeight = 16.sp)
            Text(step.part.title, color = Color.White, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 2.dp))
            Text(step.about, color = Color.White, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 8.dp))
            val wrong = guide.wrong
            val (say, color) = when {
                model.phase !is LinkPhase.Connected -> "The remote is gone. Plug it back in to go on." to GuideWrong
                guide.done -> "That's it!" to GuideRight
                wrong != null -> (if (guide.almostBelieves) "Yard takes that for ${spoken(wrong)}. If it is the glowing one, press it once more." else "That's ${spoken(wrong)}. Try the glowing one.") to GuideWrong
                else -> step.asks[guide.ask.coerceAtMost(step.asks.lastIndex)].text to StarGold
            }
            Text(say, color = color, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
        }
    }
}

/** How to call it in the middle of a sentence. */
internal fun spoken(part: RemotePart): String = when (part) {
    RemotePart.FN -> "Fn"
    RemotePart.MODE -> "the photo / video button"
    RemotePart.PAUSE -> "the return button"
    else -> "the ${part.title.lowercase()}"
}

@Composable
private fun AllWords(model: YardViewModel, guide: RemoteGuide) {
    Box(Modifier.requiredSize(RemoteGuide.STAGE_WIDTH.dp, RemoteGuide.STAGE_HEIGHT.dp).graphicsLayer { alpha = ramp(1f - guide.closeness, 0.75f, 1f) }) {
        Column(Modifier.offset(28.dp, 16.dp).width(210.dp)) {
            Text("You know them all", color = Color.White, fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
            Text(
                if (model.phase is LinkPhase.Connected) "Press any button to see what it does again." else "The remote is gone. Plug it back in to try it.",
                color = Color(0xFFDFE5E9), fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                "Teach me again", color = StarGold, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.tappable(onClick = guide::teach).padding(vertical = 8.dp),
            )
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(top = 18.dp, end = 28.dp).height(36.dp).background(Color.White, CircleShape)
                .tappable(onClick = model::finishGuide).padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (model.screen == Screen.FLIGHT) "Back to the flight" else "Start flying", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Everything behind the remote, with a hole where the phone's glass is. */
private fun DrawScope.backdrop(guide: RemoteGuide) {
    val glass = guide.glass()
    val round = 22f * guide.view.scale * guide.stageScale
    val hole = Path().apply { addRoundRect(RoundRect(glass, CornerRadius(round))) }
    clipPath(hole, ClipOp.Difference) {
        drawRect(Brush.radialGradient(0f to Color(0xFF56626B), 0.78f to Color(0xFF22292F), center = Offset(size.width * 0.42f, size.height * 0.45f), radius = size.width * 0.72f))
    }
}

/** The readouts of the small flight, in the units of the drawing. */
private fun DrawScope.onTheGlass(guide: RemoteGuide, words: TextMeasurer) = clipPath(RemotePicture.glassPath) {
    val glass = RemoteGuide.GLASS
    val flight = guide.flight
    drawRect(Color.Black.copy(alpha = 0.28f), glass.topLeft, Size(glass.width, 20f))
    write(words, "Yard", Offset(glass.left + 26f, glass.top + 4.5f), 9f, Color.White, FontWeight.Bold)
    val mode = when (guide.mode) {
        SpeedMode.CINE -> "C"
        SpeedMode.NORMAL -> "N"
        SpeedMode.SPORT -> "S"
    }
    write(words, "$mode   RC", Offset(glass.right - 58f, glass.top + 4.5f), 9f, Color.White, FontWeight.Bold)
    write(words, "H %.1f m".format(flight.craft.y), Offset(glass.left + 26f, glass.bottom - 25f), 10f, Color.White, FontWeight.Bold)
    val camera = if (flight.filming) "● REC" else if (flight.video) "Video" else "Photo"
    write(words, camera, Offset(glass.right - 62f, glass.bottom - 25f), 10f, if (flight.filming) Color(0xFFFF5B5B) else Color.White, FontWeight.Bold)
    if (flight.flash > 0f) drawRect(Color.White.copy(alpha = 0.9f * flight.flash), glass.topLeft, glass.size)
}

/** Darkens all but the part of this step, and draws the pulsing ring around it. In the units of the stage. */
private fun DrawScope.spotlight(guide: RemoteGuide, all: Rect) {
    val view = guide.view
    val t = RemoteGuide.ease(guide.glide)
    val (a, b) = guide.between
    val near = guide.closeness
    val first = (a ?: b ?: return).part
    val second = (b ?: a ?: return).part
    val at = lerp(view.on(first.at), view.on(second.at), t)
    val reach = (first.glow + (second.glow - first.glow) * t) * view.scale * 0.92f
    val soft = reach + 16f
    val dim = 0.66f * near
    val ring = Path().apply { addOval(Rect(at, soft)) }
    val glass = Rect(view.on(RemoteGuide.GLASS.topLeft), RemoteGuide.GLASS.size * view.scale)
    val phone = Path().apply { addRoundRect(RoundRect(glass, CornerRadius(22f * view.scale))) }
    clipPath(ring, ClipOp.Difference) {
        clipPath(phone, ClipOp.Difference) { drawRect(Backdrop.copy(alpha = dim), all.topLeft, all.size) }
        // The phone stays bright, because it shows what the remote does.
        clipPath(phone) { drawRect(Backdrop.copy(alpha = dim * 0.2f), all.topLeft, all.size) }
    }
    drawCircle(Brush.radialGradient(0.72f to Backdrop.copy(alpha = 0f), 1f to Backdrop.copy(alpha = dim), center = at, radius = soft), soft, at)
    // Room for the words.
    val from = 470f
    drawRect(
        Brush.horizontalGradient(0f to Color(0x00161B1F), 0.3f to Color(0xFF161B1F).copy(alpha = near), startX = from, endX = RemoteGuide.STAGE_WIDTH),
        Offset(from, all.top), Size(all.right - from, all.height),
    )
    val shown = if (guide.tries) 0f else ramp(guide.glide, 0.8f, 1f)
    if (shown == 0f) return
    val color = (if (guide.done) GuideRight else StarGold)
    val pulse = guide.seconds * 1.1f % 1f
    drawCircle(color.copy(alpha = shown), reach + 4f, at, style = Stroke(3.5f))
    drawCircle(color.copy(alpha = shown * 0.8f * (1f - pulse)), reach + 6f + pulse * 30f, at, style = Stroke(2.5f))
    val asks = guide.step.asks
    for ((i, ask) in asks.withIndex()) {
        val arrow = ask.arrow ?: continue
        val way = Offset(arrow.x, -arrow.y)
        if (i < guide.ask) drawCircle(GuideRight.copy(alpha = shown), 6f, at + way * (reach + 4f))
        if (i == guide.ask) pointer(at + way * (reach + 9f + 4f * sin(guide.seconds * 7f)), way, color.copy(alpha = shown))
    }
    if (guide.step == RemoteStep.DIAL && !guide.done) for (side in listOf(-1f, 1f)) {
        pointer(at + Offset(side * (reach + 9f + 4f * sin(guide.seconds * 7f)), 0f), Offset(side, 0f), color.copy(alpha = shown))
    }
    if (guide.done) tick(at + Offset(reach, -reach) * 0.72f, ramp(guide.doneFor, 0f, 0.2f))
}

private fun DrawScope.pointer(at: Offset, way: Offset, color: Color) = translate(at.x, at.y) {
    rotate(Math.toDegrees(atan2(way.x, -way.y).toDouble()).toFloat(), Offset.Zero) {
        drawPath(Path().apply { moveTo(0f, -13f); lineTo(13f, 3f); lineTo(-13f, 3f); close() }, color)
    }
}

private fun DrawScope.tick(at: Offset, grown: Float) = translate(at.x, at.y) {
    scale(grown, grown, Offset.Zero) {
        drawCircle(GuideRight, 17f, Offset.Zero)
        drawPath(
            Path().apply { moveTo(-7f, 0f); lineTo(-2f, 5.5f); lineTo(7f, -4.5f) }, Color(0xFF0F2417),
            style = Stroke(3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

private val OnTheLeft = listOf(RemotePart.DIAL, RemotePart.FN, RemotePart.LEFT, RemotePart.PAUSE)
private val OnTheRight = listOf(RemotePart.SHUTTER, RemotePart.MODE, RemotePart.RIGHT, RemotePart.SWITCH)
private val Rows = listOf(176f, 224f, 272f, 350f)

/** The names of all parts beside the remote, each with a line to its part. In the units of the stage. */
private fun DrawScope.names(guide: RemoteGuide, desk: ControllerDesk, words: TextMeasurer, shown: Float) {
    val view = guide.view
    for ((parts, left) in listOf(OnTheLeft to true, OnTheRight to false)) for ((i, part) in parts.withIndex()) {
        val lit = part == guide.lit
        val at = view.on(part.at)
        val row = Rows[i]
        val inner = if (left) 226f else 606f
        val side = if (left) 1f else -1f
        val line = Path().apply {
            moveTo(inner, row)
            if (part == RemotePart.PAUSE || part == RemotePart.SWITCH) {
                lineTo(at.x - side * 8f, row)
                quadraticTo(at.x, row, at.x, row - 8f)
                lineTo(at.x, at.y + if (part == RemotePart.PAUSE) 12.5f else 8f)
            } else {
                val off = if (part == RemotePart.LEFT || part == RemotePart.RIGHT) 27f else 8.5f
                lineTo(inner + side * 12f, row)
                lineTo(at.x - side * off, at.y)
            }
        }
        drawPath(line, Ink.copy(alpha = 0.6f * shown), style = Stroke(3.6f))
        drawPath(line, (if (lit) StarGold else Color.White).copy(alpha = shown), style = Stroke(1.6f))
        val corner = Offset(if (left) inner - CARD.width else inner, row - CARD.height / 2f)
        drawRoundRect((if (lit) StarGold else Color(0xF5161B20)).let { it.copy(alpha = it.alpha * shown) }, corner, CARD, CornerRadius(9f))
        write(words, part.title, corner + Offset(12f, 4f), 14f, (if (lit) Ink else Color.White).copy(alpha = shown), FontWeight.Bold)
        write(words, workOf(part, desk), corner + Offset(12f, 21f), 11.5f, (if (lit) Color(0xFF3A2D05) else Color(0xFFC8D0D6)).copy(alpha = shown), FontWeight.Normal)
    }
}

private val CARD = Size(198f, 40f)

/** What a part does, also when the pilot has given it another job. */
internal fun workOf(part: RemotePart, desk: ControllerDesk): String {
    val codes = if (part == RemotePart.FN) listOf(RemoteButton.FN, RemoteButton.FN_TWICE) else listOfNotNull(part.code)
    if (codes.all { desk.remoteButtons[it] == RemoteButton.standard[it] }) return part.short
    return desk.remoteButtons[codes.first()]?.label ?: "Nothing yet"
}

/** One line of text, where a unit of the canvas is a pixel of the font. */
private fun DrawScope.write(words: TextMeasurer, text: String, at: Offset, size: Float, color: Color, weight: FontWeight) {
    val laid = words.measure(
        text, TextStyle(fontSize = size.sp, fontWeight = weight), TextOverflow.Ellipsis, softWrap = false, maxLines = 1,
        constraints = Constraints(maxWidth = (CARD.width - 24f).toInt()), density = Density(1f),
    )
    drawText(laid, color, at)
}

private fun lerp(a: Offset, b: Offset, t: Float) = a + (b - a) * t
