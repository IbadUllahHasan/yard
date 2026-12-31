package yard.drone.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yard.drone.app.sim.Activity
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.Spot
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/** How far from the pad each map is worth looking at, in meters. */
private fun reachOf(map: FlightMap): Float = when (map) {
    FlightMap.NEIGHBOURHOOD -> 150f
    FlightMap.LAKESIDE -> 200f
    FlightMap.CITY -> 545f
    FlightMap.COAST -> 215f
}

/**
 * Straight down on the pad with north up, from high enough to see the whole map and the drone. With [marks] it comes
 * as close as they allow, because their numbers would lie on top of each other in a picture of a whole city.
 */
internal fun viewFromAbove(map: FlightMap, craft: AircraftState, width: Float, height: Float, marks: List<Spot> = emptyList()): AircraftState {
    val reach = reachOf(map)
    val wide = tan(CAMERA_FOV_H_RADIANS / 2.0).toFloat()
    val tall = wide * height / width
    // The higher the drone, the closer it is to this camera, and the further out it appears.
    val whole = max(reach / wide, reach / tall)
    val close = marks.maxOfOrNull { it.y + max((abs(it.x) + 30f) / wide, (abs(it.z) + 30f) / tall) } ?: whole
    val up = maxOf(min(whole, close), craft.y + max((abs(craft.x) + 25f) / wide, (abs(craft.z) + 25f) / tall))
    return AircraftState.start().copy(x = 0f, y = up, z = 0f, yawDeg = 0f, gimbalDeg = -90f)
}

/** Where a spot on the map is in that picture. */
internal fun onMap(spot: Spot, eye: AircraftState, width: Float, height: Float): Offset {
    val seen = cameraPoint(spot.x, spot.y, spot.z, eye.x, eye.y, eye.z, eye.yawDeg, eye.gimbalDeg)!!
    val focal = width / 2f / tan(CAMERA_FOV_H_RADIANS / 2.0).toFloat()
    return Offset(width / 2f + seen.x / seen.z * focal, height / 2f - seen.y / seen.z * focal)
}

/** The marks over the map from above. A tap anywhere closes it. */
@Composable
internal fun BigMap(model: YardViewModel, eye: AircraftState) {
    val measurer = rememberTextMeasurer()
    Box(
        Modifier
            .fillMaxSize()
            .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close the map", onClick = model::toggleMap),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val goals = model.goals()
            for ((i, goal) in goals.withIndex()) if (i > model.nextGoal) {
                drawPin(measurer, "${i + 1}", onMap(goal, eye, size.width, size.height), Color.White, Ink)
            }
            drawPin(measurer, "H", onMap(Spot(0f, 0f, 0f), eye, size.width, size.height), Ink, Color.White)
            model.goal()?.let { next ->
                drawPin(measurer, if (goals.isEmpty()) "" else "${model.nextGoal + 1}", onMap(next, eye, size.width, size.height), GoalOrange, Ink)
            }
            drawDrone(onMap(Spot(model.aircraft.x, model.aircraft.y, model.aircraft.z), eye, size.width, size.height), model.aircraft.yawDeg)
        }
        Text(
            "${model.map.label}, north is up. Tap to fly on.",
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp)
                .background(Panel, RoundedCornerShape(8.dp))
                .padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

private fun DrawScope.drawPin(measurer: TextMeasurer, label: String, at: Offset, fill: Color, ink: Color) {
    val radius = 10.dp.toPx()
    drawCircle(Color.White, radius + 1.5.dp.toPx(), at)
    drawCircle(fill, radius, at)
    val text = measurer.measure(label, TextStyle(color = ink, fontSize = 11.sp, fontWeight = FontWeight.Bold))
    drawText(text, topLeft = at - Offset(text.size.width / 2f, text.size.height / 2f))
}

/** The same arrow as on the small map, but big enough to find at a glance. */
private fun DrawScope.drawDrone(at: Offset, yawDeg: Float) {
    val arrow = headingArrow(at.x, at.y, yawDeg)
    val path = Path().apply {
        moveTo(arrow.tip.x, arrow.tip.y)
        lineTo(arrow.right.x, arrow.right.y)
        lineTo(at.x + (at.x - arrow.tip.x) * 0.35f, at.y + (at.y - arrow.tip.y) * 0.35f)
        lineTo(arrow.left.x, arrow.left.y)
        close()
    }
    val grow = 2.6.dp.toPx()
    scale(grow, pivot = at) {
        drawPath(path, Color(0xFFE10600))
        drawPath(path, Color.White, style = Stroke(1.dp.toPx() / grow * 1.5f))
    }
}
