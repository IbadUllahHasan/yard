package yard.drone.app.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.Spot
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal enum class FlightMap(val label: String) {
    NEIGHBOURHOOD("Homes"),
    LAKESIDE("Lake"),
    CITY("City"),
    COAST("Coast"),
}

internal sealed class ChartMark {
    /** Whether any of it may be within [reach] meters, east-west and north-south. */
    fun near(atX: Float, atZ: Float, reach: Float): Boolean = when (this) {
        is StrokeRect -> atX in x - reach..x + w + reach && atZ in z - reach..z + d + reach
        is FillRect -> atX in x - reach..x + w + reach && atZ in z - reach..z + d + reach
        is Disc -> abs(atX - x) < r + reach && abs(atZ - z) < r + reach
        is Label -> true
    }

    data class StrokeRect(val x: Float, val z: Float, val w: Float, val d: Float, val color: Color) : ChartMark()
    data class FillRect(val x: Float, val z: Float, val w: Float, val d: Float, val color: Color) : ChartMark()
    data class Disc(val x: Float, val z: Float, val r: Float, val color: Color) : ChartMark()
    data class Label(val x: Float, val z: Float, val text: String, val color: Color) : ChartMark()
}

internal fun builtWorld(map: FlightMap): BuiltWorld = when (map) {
    FlightMap.NEIGHBOURHOOD -> neighbourhoodWorld
    FlightMap.LAKESIDE -> lakesideWorld
    FlightMap.CITY -> cityWorld
    FlightMap.COAST -> coastWorld
}

internal fun BuiltWorld.hasHomePad(): Boolean = solid.any { face ->
    face.pts.isNotEmpty() && face.pts.all { p ->
        abs(p.x) <= 1.65f && abs(p.z) <= 1.65f && p.y <= 0.12f
    }
}

internal fun padMarks(): List<ChartMark> = listOf(
    ChartMark.FillRect(-1.6f, -1.6f, 3.2f, 3.2f, Color(0xFFF4F1EA)),
    ChartMark.Label(0f, 0f, "H", Color(0xFF172026)),
)

internal fun DrawScope.drawMiniMap(
    state: AircraftState,
    world: BuiltWorld,
    goal: Spot? = null,
    halfMeters: Float = MINIMAP_HALF_METERS,
) {
    val w = size.width
    val h = size.height
    drawRect(world.chartFill, size = androidx.compose.ui.geometry.Size(w, h))
    drawRect(world.chartSky, size = androidx.compose.ui.geometry.Size(w, h * 14f / 72f))
    val layout = minimapLayout(state.x, state.z, state.yawDeg, state.homeX, state.homeZ, min(w, h), 8f, halfMeters)
    val origin = minimapOrigin(w, h)
    val scale = layout.window.scale
    fun px(x: Float) = origin.x + layout.window.x(x)
    fun pz(z: Float) = origin.y + layout.window.y(z)
    // The window follows the flight, so scenery can run past the edge of the canvas.
    clipRect {
        for (mark in world.marks) {
            if (!mark.near(state.x, state.z, 2f * max(w, h) / scale)) continue
            when (mark) {
                is ChartMark.StrokeRect -> drawRect(
                    color = mark.color,
                    topLeft = Offset(px(mark.x), pz(mark.z + mark.d)),
                    size = androidx.compose.ui.geometry.Size(mark.w * scale, mark.d * scale),
                    style = Stroke(width = 1f),
                )
                is ChartMark.FillRect -> drawRect(
                    color = mark.color,
                    topLeft = Offset(px(mark.x), pz(mark.z + mark.d)),
                    size = androidx.compose.ui.geometry.Size(mark.w * scale, mark.d * scale),
                )
                is ChartMark.Disc -> drawCircle(mark.color, radius = mark.r * scale, center = Offset(px(mark.x), pz(mark.z)))
                is ChartMark.Label -> {
                    val x = px(mark.x)
                    val y = pz(mark.z)
                    drawLine(mark.color, Offset(x - 3f, y - 4f), Offset(x - 3f, y + 4f), 1.2f)
                    drawLine(mark.color, Offset(x + 3f, y - 4f), Offset(x + 3f, y + 4f), 1.2f)
                    drawLine(mark.color, Offset(x - 3f, y), Offset(x + 3f, y), 1.2f)
                }
            }
        }
    }
    val ox = layout.aircraft.x + origin.x
    val oy = layout.aircraft.y + origin.y
    if (layout.aircraft.offMap) {
        drawMapEdgeArrow(ox, oy, layout.aircraft.outX, layout.aircraft.outY, w, h)
    }
    if (layout.pad.offMap) {
        val padX = layout.pad.x + origin.x
        val padY = layout.pad.y + origin.y
        drawCircle(Color.White, radius = 3f, center = Offset(padX, padY))
        drawMapEdgeArrow(padX, padY, layout.pad.outX, layout.pad.outY, w, h)
    }
    if (goal != null) {
        val at = minimapPoint(goal.x, goal.z, layout.window)
        drawCircle(Color.White, radius = 5f, center = Offset(at.x + origin.x, at.y + origin.y))
        drawCircle(GoalOrange, radius = 4f, center = Offset(at.x + origin.x, at.y + origin.y))
    }
    val heading = headingArrow(ox, oy, layout.yawDeg)
    val arrow = Path().apply {
        moveTo(heading.tip.x, heading.tip.y)
        lineTo(heading.left.x, heading.left.y)
        lineTo(heading.right.x, heading.right.y)
        close()
    }
    drawPath(arrow, Color.White)
}

private fun DrawScope.drawMapEdgeArrow(
    x: Float,
    y: Float,
    outX: Float,
    outY: Float,
    width: Float,
    height: Float,
) {
    val arrow = mapEdgeArrow(x, y, outX, outY, width, height)
    val path = Path().apply {
        moveTo(arrow.tipX, arrow.tipY)
        lineTo(arrow.leftX, arrow.leftY)
        lineTo(arrow.rightX, arrow.rightY)
        close()
    }
    drawPath(path, Color.White)
}
