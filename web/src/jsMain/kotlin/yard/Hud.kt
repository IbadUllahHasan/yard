package yard.drone.web

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import yard.drone.app.physics.Battery
import yard.drone.app.physics.Wind
import yard.drone.app.sim.Activity
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.LessonResult
import yard.drone.app.sim.SpeedMode
import yard.drone.app.sim.Spot
import yard.drone.app.sim.Trouble
import yard.drone.app.ui.bestLine
import yard.drone.app.ui.cameraPoint
import yard.drone.app.ui.clock
import yard.drone.app.ui.dailyLine
import yard.drone.app.ui.distanceFromPad
import yard.drone.app.ui.fovAt
import yard.drone.app.ui.goal
import yard.drone.app.ui.headingArrow
import yard.drone.app.ui.homeArrow
import yard.drone.app.ui.longestLine
import yard.drone.app.ui.mapAround
import yard.drone.app.ui.MapGlyph
import yard.drone.app.ui.mapPoint
import yard.drone.app.ui.modeName
import yard.drone.app.ui.percent
import yard.drone.app.ui.raceClock
import yard.drone.app.ui.remarkPlace
import yard.drone.app.ui.Screen
import yard.drone.app.ui.splitLine
import yard.drone.app.ui.Stage
import yard.drone.app.ui.starLine
import yard.drone.app.ui.starReasons
import yard.drone.app.ui.stars
import yard.drone.app.ui.startLine
import yard.drone.app.ui.stepLine
import yard.drone.app.ui.summaryTitle
import yard.drone.app.ui.ViewFrom
import yard.drone.app.ui.YardViewModel
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.tan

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
internal class Hud(private val model: YardViewModel, private val backdrop: Backdrop, private val camera: CameraWork, private val words: Words, private val hands: () -> Hands) {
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
    private val blink = Part("blink")
    private val noSignal = Part("no-signal")
    private val goalMark = Part("goal")
    private val wind = Part("wind")
    private val windArrow = Part("wind-arrow")
    private val windText = Part("wind-text")
    private val run = Part("run")
    private val runText = Part("run-text")
    private val split = Part("split")
    private val step = Part("step")
    private val stepCount = Part("step-count")
    private val stepText = Part("step-text")
    private val stepHint = Part("step-hint")
    private val menu = Part("menu")
    private val menuTitle = Part("menu-title")
    private val card = Part("summary")
    private val cardOn = Part("summary-on")
    private val cardAgain = Part("summary-again")
    private val cardNext = Part("summary-next")
    private val cardShare = Part("summary-share")
    private val cardChange = Part("summary-change")
    private val change = Part("menu-change")
    private val buttons = CameraButtons(model, camera) { hands().device }
    private val bigMap = BigMap(model) { hands().device }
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
        cardChange.tap(model::openChoice)
        change.tap(model::openChoice)
        cardNext.tap { model.nextMission()?.let { next -> backdrop.to(next.map) { model.selectMission(next) } } }
        cardShare.tap { model.dailyResult?.let { result -> ScoreCard.share(result) { if (it != null) cardShare.say(it) } } }
        Part("more").tap(model::openSidebar)
        Part("map").tap(model::toggleMap)
        slide(find("tilt"))
    }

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
        hud.show(flying && !model.mapOpen)
        bigMap.frame()
        menu.show(flying && model.homeMenu)
        if (!flying || model.mapOpen) return
        // A lesson belongs to its map, and so does today's challenge.
        change.say(if (model.activity == Activity.SCHOOL) "Change lesson" else if (model.activity == Activity.DAILY) "Change flight" else "Change map")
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
        wind.show(model.windNow != Wind.CALM)
        windArrow.style("transform", "rotate(${(model.windTowardDeg - craft.yawDeg).roundToInt()}deg)")
        windText.say(units.speed(model.windSpeed))
        blink.style("opacity", if (model.blink > 0.01f) "${(model.blink * 70).roundToInt() / 100f}" else "0")
        noSignal.show(model.trouble == Trouble.SIGNAL)
        showRun()
        buttons.frame()
        flash.style("opacity", if (model.flash > 0.01f) "${(model.flash * 50).roundToInt() / 100f}" else "0")
        showNote()
        showSummary()
        val airborne = model.stage != Stage.PARKED && model.stage != Stage.CRASHED
        cross.show(airborne && model.viewFrom == ViewFrom.CAMERA)
        point(craft, airborne)
        showRemark()
        hands().show()
        map.draw(craft, model.goal())
    }

    /** How the race, the landing run or the lesson is going. */
    private fun showRun() {
        val activity = model.activity
        val on = activity != Activity.FREE && model.summary == null
        val now = if (on && activity == Activity.SCHOOL && model.stage != Stage.PARKED && model.stage != Stage.CRASHED) model.mission.steps.getOrNull(model.nextGoal) else null
        step.show(now != null)
        if (now != null) {
            stepCount.say(words.of(stepLine(model.mission, model.nextGoal, model.raceSeconds, model.jolts)))
            stepText.say(words.of(now.text))
            stepHint.show(model.lessonHint != null)
            model.lessonHint?.let { stepHint.say(words.of(it)) }
        }
        val counts = on && activity != Activity.SCHOOL
        run.show(counts)
        if (!counts) return
        val course = model.course
        val race = activity == Activity.GATES || activity == Activity.DAILY && model.nextGoal < course.gates.size
        val count = if (race) course.gates.size else course.targets.size
        val number = (model.nextGoal + 1).coerceAtMost(count)
        runText.say(
            when {
                race -> "Gate $number of $count   ${raceClock(model.raceSeconds)}"
                activity == Activity.DAILY -> "Land on the pad   ${raceClock(model.raceSeconds)}"
                else -> "Target $number of $count   ${model.landingPoints} points"
            },
        )
        val behind = model.split
        split.show(behind != null)
        if (behind == null) return
        split.say(splitLine(behind))
        split.mark("behind", behind > 0f)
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
            model.stage == Stage.PARKED -> notice ?: startWords(keys)
            model.landsHere -> notice ?: if (keys) "Landing here. The arrow keys move the spot. W stops it." else "Landing here. The right stick moves the spot. Left stick up stops it."
            model.stage == Stage.LANDING -> "Battery almost empty. Landing here. Steer with the ${if (keys) "arrow keys" else "right stick"}."
            asks -> "Battery low. Returning home in $countdown s."
            else -> notice?.let(words::of)
        }
        note.show(text != null)
        noteButton.show(asks && text != null)
        if (text != null) noteText.say(text)
    }

    private fun startWords(keys: Boolean): String {
        val go = if (keys) "Press Space to take off, or hold W." else null
        val mission = model.mission
        return when (model.activity) {
            Activity.FREE -> go ?: startLine(Activity.FREE)
            Activity.SCHOOL -> listOf("${mission.title}. ${words.of(mission.about)}", words.of(starLine(mission)), go ?: "Take off to begin.").filter { it.isNotEmpty() }.joinToString("\n")
            else -> startLine(model.activity) + if (keys) "\n$go" else ""
        }
    }

    private fun showSummary() {
        val flight = model.summary
        card.show(flight != null && !model.homeMenu)
        if (flight === summed) return
        summed = flight
        if (flight == null) return
        val units = model.units
        card.mark("bad", flight.crash != null)
        val lesson = flight.lesson
        val daily = model.dailyResult
        val challenge = flight.challenge
        find("summary-title").textContent = if (daily != null) "${daily.score} points" else summaryTitle(flight, model.pilot)
        showLesson(lesson)
        val figures = listOfNotNull(
            challenge?.takeIf { it.activity == Activity.LANDING }?.let { "Points" to "${it.value.roundToInt()}" },
            daily?.let { "Gates" to raceClock(it.seconds) },
            daily?.let { "Landing" to "${it.landing}" },
            if (daily != null) null else "Time" to if (challenge?.activity == Activity.GATES) raceClock(challenge.value) else clock(flight.seconds),
            "Distance" to units.distance(flight.meters), "Highest" to units.distance(flight.highest),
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
        find("summary-line").textContent = if (lesson != null) "" else if (daily != null) dailyLine(daily) else if (challenge != null) bestLine(challenge) else longestLine(flight)
        val goesOn = model.canKeepFlying
        cardOn.show(goesOn)
        cardOn.say(if (model.needsBattery) "New battery, keep flying" else "Keep flying")
        val next = if (lesson?.finished == true) model.nextMission() else null
        cardNext.show(next != null)
        if (next != null) cardNext.say("Next: ${next.title}")
        cardShare.show(daily != null)
        cardShare.say("Share")
        cardAgain.mark("main", !goesOn && next == null && daily == null)
        cardChange.say(if (lesson == null) "Change flight" else "All lessons")
    }

    /** Three stars and what each was for, or a word on how to finish. */
    private fun showLesson(lesson: LessonResult?) {
        val stars = find("summary-stars")
        val why = find("summary-why")
        val opened = find("summary-opened")
        stars.textContent = if (lesson != null && lesson.finished && lesson.graded) stars(lesson.stars) else ""
        why.textContent = when {
            lesson == null -> ""
            !lesson.finished -> "The flight ended before the last step. Give it another go."
            lesson.graded -> words.of(starReasons(lesson, model.mission))
            else -> "You can fly. The lessons are next."
        }
        opened.textContent = if (lesson == null || lesson.opened.isEmpty()) "" else "Now open: ${lesson.opened.joinToString()}"
    }

    /** At the edge of the picture, toward the next goal or else the pad, when that is out of sight. A goal in sight has a mark over it. */
    private fun point(craft: AircraftState, airborne: Boolean) {
        val eye = model.eye
        val goal = model.goal()
        val to = goal ?: Spot(craft.homeX, 0.02f, craft.homeZ)
        // Right above the pad there is nothing to find.
        val seen = if (airborne && (goal != null || distanceFromPad(craft) >= NEAR_PAD_METERS)) cameraPoint(to.x, to.y, to.z, eye.x, eye.y, eye.z, eye.yawDeg, eye.gimbalDeg) else null
        val wide = window.innerWidth.toFloat()
        val high = window.innerHeight.toFloat()
        val fov = fovAt(model.zoom)
        val place = seen?.let { homeArrow(it, wide, high, fov) }
        arrow.show(place != null)
        arrow.mark("to-goal", goal != null)
        if (place != null) {
            val turn = kotlin.math.atan2(place.dirY, place.dirX)
            arrow.style("transform", "translate(${place.x.roundToInt()}px, ${place.y.roundToInt()}px) rotate(${(turn * 100).roundToInt() / 100f}rad)")
        }
        // Close by, the gate itself is plain to see.
        val marked = goal != null && seen != null && place == null && seen.z >= 8f
        goalMark.show(marked)
        if (!marked) return
        val focal = wide / 2f / tan(fov / 2.0).toFloat()
        goalMark.style("transform", "translate(${(wide / 2f + seen!!.x / seen.z * focal).roundToInt()}px, ${(high / 2f - (seen.y + 3.4f) / seen.z * focal).roundToInt()}px)")
    }

    /** What somebody says whom the drone has bumped into. */
    private fun showRemark() {
        val said = if (model.paused) null else model.spoken
        remark.show(said != null)
        val (text, over) = said ?: return
        val eye = model.eye
        val seen = cameraPoint(over.x, over.y, over.z, eye.x, eye.y, eye.z, eye.yawDeg, eye.gimbalDeg) ?: return
        val place = remarkPlace(seen, window.innerWidth.toFloat(), window.innerHeight.toFloat(), fovAt(model.zoom), 96f)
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
    private val pen = canvas.pen()
    private var turn = 0

    fun draw(craft: AircraftState, goal: Spot?) {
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
        MapSheet.draw(pen, window)
        home(mapPoint(craft.homeX, craft.homeZ, window, 9f))
        if (goal != null) goal(mapPoint(goal.x, goal.z, window, 8f))
        drawDrone(pen, wide / 2f, high / 2f, craft.yawDeg, 1.5)
    }

    private fun home(mark: MapGlyph) {
        val x = mark.at.x.toDouble()
        val y = mark.at.y.toDouble()
        way(mark, 6.0)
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

    private fun goal(mark: MapGlyph) {
        way(mark, 5.0)
        for ((radius, color) in listOf(5.0 to "#fff", 4.0 to ORANGE)) {
            pen.beginPath()
            pen.arc(mark.at.x.toDouble(), mark.at.y.toDouble(), radius, 0.0, 7.0)
            pen.fillStyle = color
            pen.fill()
        }
    }

    /** A point on the mark's rim toward the place that is out of view. */
    private fun way(mark: MapGlyph, radius: Double) {
        pen.fillStyle = "#fff"
        val out = mark.out ?: return
        pen.save()
        pen.translate(mark.at.x.toDouble(), mark.at.y.toDouble())
        pen.rotate(kotlin.math.atan2(out.y.toDouble(), out.x.toDouble()))
        pen.beginPath()
        pen.moveTo(1.45 * radius, 0.0)
        pen.lineTo(0.6 * radius, 0.75 * radius)
        pen.lineTo(0.6 * radius, -0.75 * radius)
        pen.fill()
        pen.restore()
    }
}

/** The drone's arrow, red with a white rim. */
internal fun drawDrone(pen: CanvasRenderingContext2D, x: Float, y: Float, yawDeg: Float, grow: Double) {
    val arrow = headingArrow(0f, 0f, yawDeg)
    pen.save()
    pen.translate(x.toDouble(), y.toDouble())
    pen.scale(grow, grow)
    pen.beginPath()
    pen.moveTo(arrow.tip.x.toDouble(), arrow.tip.y.toDouble())
    pen.lineTo(arrow.right.x.toDouble(), arrow.right.y.toDouble())
    pen.lineTo(-arrow.tip.x * 0.35, -arrow.tip.y * 0.35)
    pen.lineTo(arrow.left.x.toDouble(), arrow.left.y.toDouble())
    pen.closePath()
    pen.fillStyle = "#e10600"
    pen.fill()
    pen.strokeStyle = "#fff"
    pen.lineWidth = 1.5 / grow
    pen.stroke()
    pen.restore()
}
