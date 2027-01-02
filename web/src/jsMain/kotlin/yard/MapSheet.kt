package yard.drone.web

import kotlinx.browser.document
import org.w3c.dom.CanvasLineCap
import org.w3c.dom.CanvasLineJoin
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.ROUND
import yard.drone.app.ui.BuiltWorld
import yard.drone.app.ui.Daily
import yard.drone.app.ui.MapWindow
import yard.drone.app.ui.seenFromAbove
import kotlin.math.abs
import kotlin.math.max

internal const val ORANGE = "#ff7a1a"

internal fun HTMLCanvasElement.pen() = getContext("2d") as CanvasRenderingContext2D

/** The map that is up, seen from above. Only ever one, because each takes a moment and some memory. */
internal object MapSheet {
    private const val REACH = 200f
    private const val SIDE = 320
    private var picture: HTMLCanvasElement? = null

    fun see(world: BuiltWorld) {
        val pixels = seenFromAbove(world, REACH, SIDE)
        val sheet = document.createElement("canvas") as HTMLCanvasElement
        sheet.width = SIDE
        sheet.height = SIDE
        val on = sheet.pen()
        val data = on.createImageData(SIDE.toDouble(), SIDE.toDouble())
        val to: dynamic = data.data
        for (i in pixels.indices) {
            to[i * 4] = pixels[i] shr 16 and 255
            to[i * 4 + 1] = pixels[i] shr 8 and 255
            to[i * 4 + 2] = pixels[i] and 255
            to[i * 4 + 3] = 255
        }
        on.putImageData(data, 0.0, 0.0)
        picture = sheet
    }

    fun draw(pen: CanvasRenderingContext2D, window: MapWindow) {
        pen.fillStyle = "#4f6b46"
        pen.fillRect(0.0, 0.0, window.width.toDouble(), window.height.toDouble())
        val side = (2f * REACH * window.scale).toDouble()
        pen.drawImage(picture ?: return, window.x(-REACH).toDouble(), window.y(REACH).toDouble(), side, side)
    }
}

/** Today's map with the way through the gates on it, in a square. See ShareCard.kt in the app. */
internal fun drawCourse(pen: CanvasRenderingContext2D, daily: Daily, side: Double) {
    val stops = listOf(0f to 0f) + daily.course.stops.map { it.x to it.z }
    // The pad stays in the middle, and all gates fit.
    val window = MapWindow(0f, 0f, side.toFloat(), side.toFloat(), stops.maxOf { max(abs(it.first), abs(it.second)) } + 14f)
    pen.save()
    pen.beginPath()
    pen.rect(0.0, 0.0, side, side)
    pen.clip()
    MapSheet.draw(pen, window)
    val thick = side / 80
    pen.lineCap = CanvasLineCap.ROUND
    pen.lineJoin = CanvasLineJoin.ROUND
    for ((color, width) in listOf("#101418cc" to 2.2 * thick, ORANGE to thick)) {
        pen.beginPath()
        stops.forEachIndexed { i, (x, z) -> if (i == 0) pen.moveTo(window.x(x).toDouble(), window.y(z).toDouble()) else pen.lineTo(window.x(x).toDouble(), window.y(z).toDouble()) }
        pen.strokeStyle = color
        pen.lineWidth = width
        pen.stroke()
    }
    fun dot(x: Float, z: Float, radius: Double, color: String) {
        pen.beginPath()
        pen.arc(window.x(x).toDouble(), window.y(z).toDouble(), radius, 0.0, 7.0)
        pen.fillStyle = color
        pen.fill()
    }
    for (gate in daily.course.gates) {
        dot(gate.at.x, gate.at.z, 2.6 * thick, "#101418cc")
        dot(gate.at.x, gate.at.z, 1.9 * thick, "#fff")
    }
    dot(0f, 0f, 3 * thick, "#101418")
    dot(0f, 0f, 2.2 * thick, ORANGE)
    pen.restore()
}
