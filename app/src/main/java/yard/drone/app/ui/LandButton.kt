package yard.drone.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Long enough that nobody lands by accident. */
private const val HOLD_MS = 800
private val Touched = LandMenuPlace()

/** Where the button and its two ways down are, so that a touch beside them can close them. */
private class LandMenuPlace {
    var bounds = Rect.Zero
    var screen = Offset.Zero
}

/**
 * One button for up and down, as on a real drone. On the ground it takes off. In the air it offers to land here
 * or to fly home, and whatever the drone then does by itself, it stops.
 */
@Composable
internal fun LandButton(model: YardViewModel, modifier: Modifier) {
    Column(
        modifier.onGloballyPositioned { Touched.bounds = it.boundsInRoot() },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val lands = model.stage == Stage.LANDING
        when {
            model.stage == Stage.PARKED || model.stage == Stage.CRASHED ->
                RoundAction("Take off", up = true, filled = false, enabled = model.stage == Stage.PARKED && model.summary == null, model::takeOff)
            model.returnHome -> RoundAction("Stop return", up = false, filled = true, enabled = true, model::toggleReturnHome)
            lands -> RoundAction(if (model.landsHere) "Stop landing" else "Landing", up = false, filled = true, enabled = model.landsHere, model::stopLanding)
            else -> RoundAction("Land", up = false, filled = model.landMenu, enabled = true, model::toggleLandMenu)
        }
        if (model.landMenu) {
            Column(
                Modifier.background(Panel, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    HoldButton("Land here", model::landHere) { drawLanding(it) }
                    HoldButton("Return home", model::toggleReturnHome) { drawHouse(it) }
                }
                Text("Hold one of them", color = Color(0xFFC5D0D8), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** A touch anywhere else closes the two ways down. It still does what it was meant to do there. */
internal fun Modifier.closesLandMenu(model: YardViewModel): Modifier = this
    .onGloballyPositioned { Touched.screen = it.positionInRoot() }
    .pointerInput(model) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (model.landMenu && !Touched.bounds.contains(down.position + Touched.screen)) model.closeLandMenu()
        }
    }

@Composable
private fun RoundAction(label: String, up: Boolean, filled: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(Modifier.tappable(enabled = enabled, role = Role.Button, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(28.dp)
                .background(if (filled) Color.White else Color.Black.copy(alpha = 0.2f), CircleShape)
                .border(1.5.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(14.dp)) {
                val ink = if (filled) Ink else Color.White
                val line = 1.6.dp.toPx()
                rotate(if (up) 0f else 180f) {
                    drawLine(ink, Offset(size.width / 2f, size.height * 0.82f), Offset(size.width / 2f, size.height * 0.22f), line)
                    drawLine(ink, Offset(size.width * 0.22f, size.height * 0.48f), Offset(size.width / 2f, size.height * 0.18f), line)
                    drawLine(ink, Offset(size.width * 0.78f, size.height * 0.48f), Offset(size.width / 2f, size.height * 0.18f), line)
                }
            }
        }
        Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
    }
}

/** Does it once the ring around it is full. Letting go before that does nothing. */
@Composable
private fun HoldButton(label: String, onHeld: () -> Unit, icon: DrawScope.(Color) -> Unit) {
    val scope = rememberCoroutineScope()
    val full = remember { Animatable(0f) }
    val tick = LocalTick.current
    val act by rememberUpdatedState(onHeld)
    Column(
        Modifier
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick { act(); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    tick()
                    val filling = scope.launch {
                        full.animateTo(1f, tween(HOLD_MS, easing = LinearEasing))
                        tick()
                        act()
                    }
                    waitForUpOrCancellation()
                    if (full.value < 1f) {
                        filling.cancel()
                        scope.launch { full.animateTo(0f, tween(150)) }
                    }
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Canvas(Modifier.size(50.dp)) {
            val line = 3.5.dp.toPx()
            val inset = Offset(line / 2f, line / 2f)
            val ring = Size(size.width - line, size.height - line)
            drawCircle(Color(0xFF2A2A2E))
            drawArc(Color.White.copy(alpha = 0.35f), 0f, 360f, false, inset, ring, style = Stroke(line))
            drawArc(StarGold, -90f, 360f * full.value, false, inset, ring, style = Stroke(line, cap = StrokeCap.Round))
            icon(Color.White)
        }
        Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
    }
}

private fun DrawScope.drawLanding(ink: Color) {
    val line = 2.dp.toPx()
    val w = size.width
    drawLine(ink, Offset(w * 0.5f, w * 0.28f), Offset(w * 0.5f, w * 0.58f), line, StrokeCap.Round)
    drawLine(ink, Offset(w * 0.38f, w * 0.47f), Offset(w * 0.5f, w * 0.59f), line, StrokeCap.Round)
    drawLine(ink, Offset(w * 0.62f, w * 0.47f), Offset(w * 0.5f, w * 0.59f), line, StrokeCap.Round)
    drawLine(ink, Offset(w * 0.32f, w * 0.71f), Offset(w * 0.68f, w * 0.71f), line, StrokeCap.Round)
}

private fun DrawScope.drawHouse(ink: Color) {
    val w = size.width
    val path = Path().apply {
        moveTo(w * 0.29f, w * 0.49f)
        lineTo(w * 0.5f, w * 0.29f)
        lineTo(w * 0.71f, w * 0.49f)
        moveTo(w * 0.35f, w * 0.45f)
        lineTo(w * 0.35f, w * 0.69f)
        lineTo(w * 0.65f, w * 0.69f)
        lineTo(w * 0.65f, w * 0.45f)
    }
    drawPath(path, ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}
