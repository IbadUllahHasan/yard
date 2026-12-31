package yard.drone.app.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.Spot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** The part of a map that is shown, north up. The shorter side shows [halfMeters] each way from the center. */
internal data class MapWindow(val centerX: Float, val centerZ: Float, val width: Float, val height: Float, val halfMeters: Float) {
    /** Pixels per meter. */
    val scale: Float = min(width, height) / 2f / halfMeters

    fun x(worldX: Float): Float = width / 2f + (worldX - centerX) * scale

    fun y(worldZ: Float): Float = height / 2f - (worldZ - centerZ) * scale
}

/** The small map stays on the drone. The higher it flies, the more of the map comes into view, as in the camera. */
internal fun mapAround(craft: AircraftState, width: Float, height: Float): MapWindow =
    MapWindow(craft.x, craft.z, width, height, (45f + 0.9f * craft.y).coerceIn(45f, 150f))

/** A place in the window. One outside of it waits at the edge, and [out] is the way to it. */
internal data class MapGlyph(val at: Offset, val out: Offset?)

internal fun mapPoint(worldX: Float, worldZ: Float, window: MapWindow, margin: Float): MapGlyph {
    val raw = Offset(window.x(worldX), window.y(worldZ))
    val kept = Offset(raw.x.coerceIn(margin, window.width - margin), raw.y.coerceIn(margin, window.height - margin))
    if (raw == kept) return MapGlyph(raw, null)
    val way = raw - Offset(window.width / 2f, window.height / 2f)
    return MapGlyph(kept, way / hypot(way.x, way.y))
}

/** The aircraft's arrow around its own mark. The tip leads, clockwise from north as yaw grows. */
internal data class HeadingArrow(val tip: Offset, val left: Offset, val right: Offset)

internal fun headingArrow(x: Float, y: Float, yawDeg: Float): HeadingArrow {
    val yaw = yawDeg * (PI.toFloat() / 180f)
    val s = sin(yaw)
    val c = cos(yaw)
    fun at(forward: Float, side: Float) = Offset(x + s * forward + c * side, y - c * forward + s * side)
    return HeadingArrow(tip = at(5f, 0f), left = at(-4f, -3.5f), right = at(-4f, 3.5f))
}

/** The map as it looks from above. Until the picture is there, the color of its ground. */
internal fun DrawScope.drawMap(map: FlightMap, picture: MapPicture?, window: MapWindow) {
    if (picture == null) {
        drawRect(builtWorld(map).chartFill)
        return
    }
    clipRect {
        val zoom = picture.pixel * window.scale
        val corner = Offset(window.x(-picture.reach), window.y(picture.reach))
        withTransform({
            translate(corner.x, corner.y)
            scale(zoom, zoom, Offset.Zero)
        }) { drawRect(picture.brush, topLeft = -corner / zoom, size = Size(size.width / zoom, size.height / zoom)) }
    }
}

/** The map around the drone, with the way to the pad and to the next [goal]. */
internal fun DrawScope.drawMiniMap(craft: AircraftState, map: FlightMap, picture: MapPicture?, goal: Spot? = null) {
    val window = mapAround(craft, size.width, size.height)
    drawMap(map, picture, window)
    drawHome(mapPoint(craft.homeX, craft.homeZ, window, 9.dp.toPx()))
    if (goal != null) {
        val mark = mapPoint(goal.x, goal.z, window, 8.dp.toPx())
        drawWay(mark, 5.dp.toPx())
        drawCircle(Color.White, 5.dp.toPx(), mark.at)
        drawCircle(GoalOrange, 4.dp.toPx(), mark.at)
    }
    drawDrone(center, craft.yawDeg, 1.5.dp.toPx())
}

private fun DrawScope.drawHome(mark: MapGlyph) {
    drawWay(mark, 6.dp.toPx())
    drawCircle(Color.White, 6.dp.toPx(), mark.at)
    val half = 2.dp.toPx()
    val tall = 2.8.dp.toPx()
    fun line(x0: Float, y0: Float, x1: Float, y1: Float) =
        drawLine(Ink, mark.at + Offset(x0, y0), mark.at + Offset(x1, y1), 1.4.dp.toPx(), StrokeCap.Round)
    line(-half, -tall, -half, tall)
    line(half, -tall, half, tall)
    line(-half, 0f, half, 0f)
}

/** A point on the mark's rim toward the place that is out of view. */
private fun DrawScope.drawWay(mark: MapGlyph, radius: Float) {
    val out = mark.out ?: return
    val across = Offset(-out.y, out.x) * (radius * 0.75f)
    val foot = mark.at + out * (radius * 0.6f)
    val tip = mark.at + out * (radius * 1.45f)
    drawPath(
        Path().apply {
            moveTo(tip.x, tip.y)
            lineTo((foot + across).x, (foot + across).y)
            lineTo((foot - across).x, (foot - across).y)
            close()
        },
        Color.White,
    )
}

/** The drone's arrow, red with a white rim, [grow] times as large as [headingArrow]. */
internal fun DrawScope.drawDrone(at: Offset, yawDeg: Float, grow: Float) {
    val arrow = headingArrow(at.x, at.y, yawDeg)
    val path = Path().apply {
        moveTo(arrow.tip.x, arrow.tip.y)
        lineTo(arrow.right.x, arrow.right.y)
        lineTo(at.x + (at.x - arrow.tip.x) * 0.35f, at.y + (at.y - arrow.tip.y) * 0.35f)
        lineTo(arrow.left.x, arrow.left.y)
        close()
    }
    scale(grow, pivot = at) {
        drawPath(path, Color(0xFFE10600))
        drawPath(path, Color.White, style = Stroke(1.5.dp.toPx() / grow))
    }
}
