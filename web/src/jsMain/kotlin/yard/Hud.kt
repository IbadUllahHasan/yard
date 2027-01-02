package yard.drone.web

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import yard.drone.app.physics.Battery
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.SpeedMode
import yard.drone.app.ui.BuiltWorld
import yard.drone.app.ui.MapGlyph
import yard.drone.app.ui.Screen
import yard.drone.app.ui.Stage
import yard.drone.app.ui.ViewFrom
import yard.drone.app.ui.YardViewModel
import yard.drone.app.ui.cameraPoint
import yard.drone.app.ui.clock
import yard.drone.app.ui.distanceFromPad
import yard.drone.app.ui.fovAt
import yard.drone.app.ui.headingArrow
import yard.drone.app.ui.homeArrow
import yard.drone.app.ui.longestLine
import yard.drone.app.ui.mapAround
import yard.drone.app.ui.mapPoint
import yard.drone.app.ui.modeName
import yard.drone.app.ui.percent
import yard.drone.app.ui.remarkPlace
import yard.drone.app.ui.seenFromAbove
import yard.drone.app.ui.summaryTitle
import kotlin.math.hypot
import kotlin.math.roundToInt

/** An element that is only touched when something about it changes, because that is what costs a browser time. */
internal class Part(val at: HTMLElement) {
    constructor(id: String) : this(find(id))

    private var text: String? = null
    private var shown: Boolean? = null
    private val marks = HashMap<String, Boolean>()
    private val styles = HashMap<String, String>()

    fun say(next: String) {
        if (next == text) return
        text = next
        at.textContent = next
    }

    fun show(on: Boolean) {
        if (on == shown) return
        shown = on
        at.hidden = !on
    }

    fun mark(name: String, on: Boolean) {
        if (marks.put(name, on) != on) at.classList.toggle(name, on)
    }

    fun style(name: String, value: String) {
        if (styles.put(name, value) != value) at.style.setProperty(name, value)
    }

    fun tap(act: () -> Unit) = at.addEventListener("click", {
        act()
        // Or Space would press it once more.
        at.blur()
    })
}

/** The readouts and buttons over the flight picture. They look and work as the app's do. */
internal class Hud(private val model: YardViewModel, private val eye: () -> AircraftState, private val zoom: () -> Float, private val hands: () -> Hands) {
    private val hud = Part("hud")
    private val padName = Part("pad-name")
    private val battery = Part("battery")
    private val charge = Part("charge")
    private val chargeText = Part("charge-text")
    private val modes = SpeedMode.entries.map { Part("mode-${it.name.lowercase()}") }
    private val view = Part("view")
    private val land = Part("land")
    private val landIcon = Part("land-icon")
    private val landText = Part("land-text")
    private val landMenu = Part("land-menu")
    private val tiltKnob = Part("tilt-knob")
    private val tiltText = Part("tilt-text")
    private val height = Part("height")
    private val climb = Part("climb")
    private val distance = Part("distance")
    private val speed = Part("speed")
    private val note = Part("note")
    private val noteText = Part("note-text")
    private val noteButton = Part("note-button")
    private val cross = Part("cross")
    private val arrow = Part("arrow")
    private val remark = Part("remark")
    private val flash = Part("flash")
    private val menu = Part("menu")
    private val menuTitle = Part("menu-title")
    private val card = Part("summary")
    private val cardOn = Part("summary-on")
    private val cardAgain = Part("summary-again")
    private val map = SmallMap(find("map") as HTMLCanvasElement)
    private var summed: Any? = null

    init {
        Part("house").tap(model::openHomeMenu)
        Part("menu-on").tap(model::closeHomeMenu)
        Part("menu-again").tap(model::reset)
        Part("menu-leave").tap(model::leaveToWelcome)
        modes.forEachIndexed { i, it -> it.tap { model.selectMode(SpeedMode.entries[i]) } }
        view.tap { model.selectView(if (model.viewFrom == ViewFrom.CAMERA) ViewFrom.BEHIND else ViewFrom.CAMERA) }
        land.tap {
            when {
                model.stage == Stage.PARKED -> model.takeOff()
                model.returnHome -> model.toggleReturnHome()
                model.landsHere -> model.stopLanding()
                else -> model.toggleLandMenu()
            }
        }
        holdable(find("land-here"), model::landHere)
        holdable(find("fly-home"), model::toggleReturnHome)
        window.addEventListener("pointerdown", { event ->
            if (model.landMenu && (event.target.asDynamic().closest("#landing") == null)) model.closeLandMenu()
        }, true)
        noteButton.tap(model::keepFlying)
        cardOn.tap(model::keepGoing)
        cardAgain.tap(model::reset)
        slide(find("tilt"))
    }

    fun see(world: BuiltWorld) = map.see(world)

    /** Does it once the ring around it is full, as in the app. Letting go before that does nothing. */
    private fun holdable(button: HTMLElement, act: () -> Unit) {
        var timer: Int? = null
        fun stop() {
            timer?.let(window::clearTimeout)
            timer = null
            button.classList.remove("held")
        }
        button.addEventListener("pointerdown", {
            it.preventDefault()
            button.classList.add("held")
            timer = window.setTimeout({
                stop()
                act()
            }, HOLD_MS)
        })
        for (end in listOf("pointerup", "pointerleave", "pointercancel")) button.addEventListener(end, { stop() })
    }

    /** The horizon at the top, straight down at the bottom. */
    private fun slide(bar: HTMLElement) {
        fun tilt(event: dynamic) {
            val box = bar.getBoundingClientRect()
            val share = (event.clientY.unsafeCast<Double>() - box.top - TILT_INSET) / (box.height - 2 * TILT_INSET)
            model.tiltCamera((-90 * share.coerceIn(0.0, 1.0)).toFloat())
        }
        var pointer: Int? = null
        bar.addEventListener("pointerdown", {
            val event: dynamic = it
            pointer = event.pointerId
            bar.asDynamic().setPointerCapture(event.pointerId)
            tilt(event)
            it.preventDefault()
        })
        bar.addEventListener("pointermove", { if (it.asDynamic().pointerId == pointer) tilt(it) })
        for (end in listOf("pointerup", "pointercancel")) bar.addEventListener(end, { pointer = null })
    }

    fun frame() {
        val flying = model.screen == Screen.FLIGHT
        hud.show(flying)
        menu.show(flying && model.homeMenu)
        if (!flying) return
        menuTitle.say(if (model.stage == Stage.PARKED) "Menu" else "Paused")
        val craft = model.aircraft
        val units = model.units
        padName.show(model.controller.pad != null)
        padName.say(model.controller.pad?.name.orEmpty())
        battery.mark("low", model.charge <= Battery.LOW)
        charge.style("transform", "scaleX(${(model.charge * 100).roundToInt() / 100f})")
        chargeText.say(percent(model.charge))
        modes.forEachIndexed { i, it ->
            it.say(modeName(SpeedMode.entries[i]))
            it.mark("on", model.mode == SpeedMode.entries[i])
        }
        view.say(model.viewFrom.label)
        showLand()
        tiltKnob.style("top", "${TILT_INSET + (TILT_HEIGHT - 2 * TILT_INSET) * craft.gimbalDeg / -90f}px")
        tiltText.say("${craft.gimbalDeg.roundToInt()}°")
        height.say(units.distance(craft.y))
        climb.say(units.speed(craft.vy))
        distance.say(units.distance(distanceFromPad(craft)))
        speed.say(units.speed(hypot(craft.vx, craft.vz)))
        flash.style("opacity", if (model.flash > 0.01f) "${(model.flash * 50).roundToInt() / 100f}" else "0")
        showNote()
        showSummary()
        val airborne = model.stage != Stage.PARKED && model.stage != Stage.CRASHED
        cross.show(airborne && model.viewFrom == ViewFrom.CAMERA)
        pointHome(craft, airborne)
        showRemark()
        hands().show()
        map.draw(craft)
    }

    private fun showLand() {
        val ground = model.stage == Stage.PARKED || model.stage == Stage.CRASHED
        val busy = !ground && (model.returnHome || model.stage == Stage.LANDING)
        landText.say(
            when {
                ground -> "Take off"
                model.returnHome -> "Stop return"
                model.stage == Stage.LANDING -> if (model.landsHere) "Stop landing" else "Landing"
                else -> "Land"
            },
        )
        landIcon.mark("down", !ground)
        landIcon.mark("filled", busy || model.landMenu)
        land.mark("off", model.stage == Stage.CRASHED || model.summary != null || model.stage == Stage.LANDING && !model.landsHere)
        landMenu.show(model.landMenu)
    }

    /** Whatever the pilot has to read or answer now. One thing at a time. */
    private fun showNote() {
        val countdown = model.returnsInSeconds
        val notice = model.notice
        val keys = hands().device == Device.KEYS
        val asks = countdown != null && model.stage != Stage.PARKED && !model.landsHere && model.stage != Stage.LANDING
        val text = when {
            model.summary != null || model.paused || model.stage == Stage.CRASHED -> null
            model.stage == Stage.PARKED -> notice ?: if (keys) "Press Space to take off, or hold W." else "Tap Take off, or push the left stick up."
            model.landsHere -> notice ?: if (keys) "Landing here. The arrow keys move the spot. W stops it." else "Landing here. The right stick moves the spot. Left stick up stops it."
            model.stage == Stage.LANDING -> "Battery almost empty. Landing here. Steer with the ${if (keys) "arrow keys" else "right stick"}."
            asks -> "Battery low. Returning home in $countdown s."
            else -> notice
        }
        note.show(text != null)
        noteButton.show(asks && text != null)
        if (text != null) noteText.say(text)
    }

    private fun showSummary() {
        val flight = model.summary
        card.show(flight != null && !model.homeMenu)
        if (flight === summed) return
        summed = flight
        if (flight == null) return
        val units = model.units
        card.mark("bad", flight.crash != null)
        find("summary-title").textContent = summaryTitle(flight, model.pilot)
        val figures = listOf(
            "Time" to clock(flight.seconds), "Distance" to units.distance(flight.meters), "Highest" to units.distance(flight.highest),
            "Top speed" to units.speed(flight.topSpeed), "Battery used" to if (flight.batteryUsed < 0.01f) "<1%" else percent(flight.batteryUsed),
        )
        val list = find("summary-figures")
        list.textContent = ""
        for ((name, value) in figures) {
            val one = document.createElement("div")
            one.appendChild(document.createElement("dt").also { it.textContent = name })
            one.appendChild(document.createElement("dd").also { it.textContent = value })
            list.appendChild(one)
        }
        find("summary-line").textContent = longestLine(flight)
        val goesOn = model.canKeepFlying
        cardOn.show(goesOn)
        cardOn.say(if (model.needsBattery) "New battery, keep flying" else "Keep flying")
        cardAgain.mark("main", !goesOn)
    }

    /** At the edge of the picture, toward the pad, when that is out of sight. */
    private fun pointHome(craft: AircraftState, airborne: Boolean) {
        val eye = eye()
        val seen = if (airborne && distanceFromPad(craft) >= NEAR_PAD_METERS) {
            cameraPoint(craft.homeX, 0.02f, craft.homeZ, eye.x, eye.y, eye.z, eye.yawDeg, eye.gimbalDeg)
        } else null
        val wide = window.innerWidth.toFloat()
        val place = seen?.let { homeArrow(it, wide, window.innerHeight.toFloat(), fovAt(zoom())) }
        arrow.show(place != null)
        if (place == null) return
        val turn = kotlin.math.atan2(place.dirY, place.dirX)
        arrow.style("transform", "translate(${place.x.roundToInt()}px, ${place.y.roundToInt()}px) rotate(${(turn * 100).roundToInt() / 100f}rad)")
    }

    /** What somebody says whom the drone has bumped into. */
    private fun showRemark() {
        val said = if (model.paused) null else model.spoken
        remark.show(said != null)
        val (text, over) = said ?: return
        val eye = eye()
        val seen = cameraPoint(over.x, over.y, over.z, eye.x, eye.y, eye.z, eye.yawDeg, eye.gimbalDeg) ?: return
        val place = remarkPlace(seen, window.innerWidth.toFloat(), window.innerHeight.toFloat(), fovAt(zoom()), 96f)
        remark.say(text)
        remark.mark("seen", place.seen)
        remark.style("transform", "translate(${place.tip.x.roundToInt()}px, ${place.tip.y.roundToInt()}px) translate(-50%, -100%)")
    }

    private companion object {
        const val HOLD_MS = 800
        const val NEAR_PAD_METERS = 3f
        const val TILT_HEIGHT = 170f
        const val TILT_INSET = 14f
    }
}

/** The map around the drone, north up, with the way to the pad. The same picture and places as in the app. */
private class SmallMap(private val canvas: HTMLCanvasElement) {
    private val pen = canvas.getContext("2d") as CanvasRenderingContext2D
    private var picture: HTMLCanvasElement? = null
    private var turn = 0

    fun see(world: BuiltWorld) {
        val pixels = seenFromAbove(world, REACH, SIDE)
        val sheet = document.createElement("canvas") as HTMLCanvasElement
        sheet.width = SIDE
        sheet.height = SIDE
        val on = sheet.getContext("2d") as CanvasRenderingContext2D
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

    fun draw(craft: AircraftState) {
        // Twenty times a second is plenty for something this small.
        if (turn++ % 3 != 0) return
        val wide = canvas.clientWidth.toFloat()
        val high = canvas.clientHeight.toFloat()
        if (wide < 1f) return
        val dense = window.devicePixelRatio.coerceAtMost(2.0)
        if (canvas.width != (wide * dense).roundToInt()) {
            canvas.width = (wide * dense).roundToInt()
            canvas.height = (high * dense).roundToInt()
        }
        pen.setTransform(dense, 0.0, 0.0, dense, 0.0, 0.0)
        val window = mapAround(craft, wide, high)
        pen.fillStyle = "#4f6b46"
        pen.fillRect(0.0, 0.0, wide.toDouble(), high.toDouble())
        picture?.let {
            val side = (2f * REACH * window.scale).toDouble()
            pen.drawImage(it, window.x(-REACH).toDouble(), window.y(REACH).toDouble(), side, side)
        }
        home(mapPoint(craft.homeX, craft.homeZ, window, 9f))
        drone(wide / 2f, high / 2f, craft.yawDeg)
    }

    private fun home(mark: MapGlyph) {
        val x = mark.at.x.toDouble()
        val y = mark.at.y.toDouble()
        pen.fillStyle = "#fff"
        mark.out?.let {
            val out = kotlin.math.atan2(it.y.toDouble(), it.x.toDouble())
            pen.save()
            pen.translate(x, y)
            pen.rotate(out)
            pen.beginPath()
            pen.moveTo(8.7, 0.0)
            pen.lineTo(3.6, 4.5)
            pen.lineTo(3.6, -4.5)
            pen.fill()
            pen.restore()
        }
        pen.beginPath()
        pen.arc(x, y, 6.0, 0.0, 7.0)
        pen.fill()
        pen.strokeStyle = "#172026"
        pen.lineWidth = 1.4
        pen.beginPath()
        for (side in listOf(-2.0, 2.0)) {
            pen.moveTo(x + side, y - 2.8)
            pen.lineTo(x + side, y + 2.8)
        }
        pen.moveTo(x - 2, y)
        pen.lineTo(x + 2, y)
        pen.stroke()
    }

    private fun drone(x: Float, y: Float, yawDeg: Float) {
        val arrow = headingArrow(0f, 0f, yawDeg)
        pen.save()
        pen.translate(x.toDouble(), y.toDouble())
        pen.scale(1.5, 1.5)
        pen.beginPath()
        pen.moveTo(arrow.tip.x.toDouble(), arrow.tip.y.toDouble())
        pen.lineTo(arrow.right.x.toDouble(), arrow.right.y.toDouble())
        pen.lineTo(-arrow.tip.x * 0.35, -arrow.tip.y * 0.35)
        pen.lineTo(arrow.left.x.toDouble(), arrow.left.y.toDouble())
        pen.closePath()
        pen.fillStyle = "#e10600"
        pen.fill()
        pen.strokeStyle = "#fff"
        pen.lineWidth = 1.0
        pen.stroke()
        pen.restore()
    }

    private companion object {
        const val REACH = 200f
        const val SIDE = 320
    }
}
