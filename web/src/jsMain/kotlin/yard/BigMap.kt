package yard.drone.web

import kotlinx.browser.window
import org.w3c.dom.CanvasTextAlign
import org.w3c.dom.CanvasTextBaseline
import org.w3c.dom.CENTER
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.MIDDLE
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.Spot
import yard.drone.app.ui.Screen
import yard.drone.app.ui.YardViewModel
import yard.drone.app.ui.goal
import yard.drone.app.ui.goals
import yard.drone.app.ui.onMap
import yard.drone.app.ui.viewFromAbove
import kotlin.math.roundToInt

/** Straight down on the whole map. */
internal fun viewOfMap(model: YardViewModel): AircraftState =
    viewFromAbove(model.map, model.aircraft, window.innerWidth.toFloat(), window.innerHeight.toFloat(), model.goals().ifEmpty { listOfNotNull(model.goal()) })

/** The marks over the map from above. A tap anywhere closes it. */
internal class BigMap(private val model: YardViewModel, private val device: () -> Device) {
    private val page = Part("big-map")
    private val canvas = find("marks") as HTMLCanvasElement
    private val pen = canvas.pen()
    private val line = Part("big-map-line")

    init {
        page.tap(model::toggleMap)
    }

    fun frame() {
        val on = model.screen == Screen.FLIGHT && model.mapOpen
        page.show(on)
        if (!on) return
        line.say("${model.map.label}, north is up. " + if (device() == Device.KEYS) "Press M to fly on." else "Tap to fly on.")
        val wide = window.innerWidth.toFloat()
        val high = window.innerHeight.toFloat()
        val dense = window.devicePixelRatio.coerceAtMost(2.0)
        canvas.width = (wide * dense).roundToInt()
        canvas.height = (high * dense).roundToInt()
        pen.setTransform(dense, 0.0, 0.0, dense, 0.0, 0.0)
        val eye = viewOfMap(model)
        fun pin(label: String, spot: Spot, fill: String, ink: String) {
            val at = onMap(spot, eye, wide, high)
            for ((radius, color) in listOf(11.5 to "#fff", 10.0 to fill)) {
                pen.beginPath()
                pen.arc(at.x.toDouble(), at.y.toDouble(), radius, 0.0, 7.0)
                pen.fillStyle = color
                pen.fill()
            }
            pen.fillStyle = ink
            pen.font = "700 11px Roboto, system-ui, sans-serif"
            pen.textAlign = CanvasTextAlign.CENTER
            pen.textBaseline = CanvasTextBaseline.MIDDLE
            pen.fillText(label, at.x.toDouble(), at.y + 0.5)
        }
        val goals = model.goals()
        for ((i, goal) in goals.withIndex()) if (i > model.nextGoal) pin("${i + 1}", goal, "#fff", "#172026")
        pin("H", Spot(0f, 0f, 0f), "#172026", "#fff")
        model.goal()?.let { pin(if (goals.isEmpty()) "" else "${model.nextGoal + 1}", it, ORANGE, "#172026") }
        val craft = model.aircraft
        val at = onMap(Spot(craft.x, craft.y, craft.z), eye, wide, high)
        drawDrone(pen, at.x, at.y, craft.yawDeg, 2.6)
    }
}
