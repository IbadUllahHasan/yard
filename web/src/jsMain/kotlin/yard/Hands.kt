package yard.drone.web

import android.view.KeyEvent
import android.view.MotionEvent
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.KeyboardEvent
import yard.drone.app.input.Pad
import yard.drone.app.input.PadAxis
import yard.drone.app.protocol.Axes
import yard.drone.app.sim.SpeedMode
import yard.drone.app.ui.Screen
import yard.drone.app.ui.Stage
import yard.drone.app.ui.ViewFrom
import yard.drone.app.ui.YardViewModel
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** What a key is for. To change a key, change it in [Keys.JOBS]. */
internal enum class KeyJob { UP, DOWN, TURN_LEFT, TURN_RIGHT, FORWARD, BACK, LEFT, RIGHT, TILT_UP, TILT_DOWN, TAKE_OFF_OR_LAND, HOME, VIEW, ZOOM, SHUTTER, CINE, NORMAL, SPORT, MAP, MENU }

/** What the pilot flies with. */
internal enum class Device { KEYS, TOUCH, PAD }

/** One of the two sticks on the screen. It follows the finger or the mouse, and shows what the keys do. */
internal class Stick(private val pad: HTMLElement) {
    private val knob = pad.querySelector("b") as HTMLElement
    private val line = pad.querySelector("i") as HTMLElement
    private var pointer: Int? = null
    private var shownX = Float.NaN
    private var shownY = Float.NaN
    var x = 0f
        private set
    var y = 0f
        private set
    val isHeld: Boolean get() = pointer != null

    init {
        pad.addEventListener("pointerdown", { event ->
            val it: dynamic = event
            if (pointer == null) {
                pointer = it.pointerId
                pad.asDynamic().setPointerCapture(it.pointerId)
                follow(it)
            }
            event.preventDefault()
        })
        pad.addEventListener("pointermove", { if (it.asDynamic().pointerId == pointer) follow(it) })
        for (end in listOf("pointerup", "pointercancel", "lostpointercapture")) {
            pad.addEventListener(end, { if (it.asDynamic().pointerId == pointer) letGo() })
        }
    }

    fun letGo() {
        pointer = null
        x = 0f
        y = 0f
    }

    private fun follow(event: dynamic) {
        val box = pad.getBoundingClientRect()
        val radius = (min(box.width, box.height) / 2).toFloat()
        val dx = (event.clientX.unsafeCast<Double>() - box.left - box.width / 2).toFloat() / radius
        val dy = (box.top + box.height / 2 - event.clientY.unsafeCast<Double>()).toFloat() / radius
        val far = max(1f, hypot(dx, dy))
        x = dx / far
        y = dy / far
    }

    fun show(x: Float, y: Float) {
        if (x == shownX && y == shownY) return
        shownX = x
        shownY = y
        val travel = pad.clientWidth / 2f - 20f
        knob.style.transform = "translate(${x * travel}px, ${-y * travel}px)"
        val turn = kotlin.math.atan2(-y, x)
        line.style.transform = "rotate(${turn}rad) scaleX(${hypot(x, y) * travel})"
    }
}

/** The keyboard as two sticks. A key is all or nothing, so the stick behind it moves there and back in its own time. */
internal class Keys {
    private val down = HashSet<KeyJob>()
    private var climb = 0f
    private var turn = 0f
    private var forward = 0f
    private var side = 0f
    private var tilt = 0f

    fun press(job: KeyJob) = down.add(job)

    fun release(job: KeyJob) = down.remove(job)

    fun releaseAll() = down.clear()

    fun axes(dt: Float): Axes {
        climb = ease(climb, KeyJob.UP, KeyJob.DOWN, dt)
        turn = ease(turn, KeyJob.TURN_RIGHT, KeyJob.TURN_LEFT, dt)
        forward = ease(forward, KeyJob.FORWARD, KeyJob.BACK, dt)
        side = ease(side, KeyJob.RIGHT, KeyJob.LEFT, dt)
        tilt = ease(tilt, KeyJob.TILT_UP, KeyJob.TILT_DOWN, dt)
        return Axes(leftX = turn, leftY = climb, rightX = side, rightY = forward, wheel = tilt)
    }

    private fun ease(now: Float, more: KeyJob, less: KeyJob, dt: Float): Float {
        val goal = (if (more in down) 1f else 0f) - (if (less in down) 1f else 0f)
        // Letting go, and turning back, has to be quicker than pushing.
        val step = dt / if (goal == 0f || goal * now < 0f) BACK_S else PUSH_S
        return if (now < goal) min(goal, now + step) else max(goal, now - step)
    }

    companion object {
        private const val PUSH_S = 0.4f

        /** Any quicker, and the flight school would take it for a sudden stick move. */
        private const val BACK_S = 0.25f

        /** By where a key is, so that W, A, S and D are in the same place on every keyboard. */
        val JOBS = mapOf(
            "KeyW" to KeyJob.UP,
            "KeyS" to KeyJob.DOWN,
            "KeyA" to KeyJob.TURN_LEFT,
            "KeyD" to KeyJob.TURN_RIGHT,
            "ArrowUp" to KeyJob.FORWARD,
            "ArrowDown" to KeyJob.BACK,
            "ArrowLeft" to KeyJob.LEFT,
            "ArrowRight" to KeyJob.RIGHT,
            "KeyQ" to KeyJob.TILT_UP,
            "KeyE" to KeyJob.TILT_DOWN,
            "Space" to KeyJob.TAKE_OFF_OR_LAND,
            "KeyH" to KeyJob.HOME,
            "KeyV" to KeyJob.VIEW,
            "KeyZ" to KeyJob.ZOOM,
            "KeyP" to KeyJob.SHUTTER,
            "Digit1" to KeyJob.CINE,
            "Digit2" to KeyJob.NORMAL,
            "Digit3" to KeyJob.SPORT,
            "KeyM" to KeyJob.MAP,
            "Escape" to KeyJob.MENU,
        )
    }
}

/** A gamepad as the browser describes it, handed to the app's own setup for gamepads. */
internal class Pads(private val model: YardViewModel, private val onUse: () -> Unit, private val onGone: () -> Unit) {
    private var index: Int? = null
    private var held = emptySet<Int>()

    fun frame() {
        val all: dynamic = try {
            window.navigator.asDynamic().getGamepads?.call(window.navigator)
        } catch (_: Throwable) {
            null
        } ?: return
        var pad: dynamic = null
        for (i in 0 until all.length.unsafeCast<Int>()) if (pad == null && all[i] != null && all[i].mapping == "standard") pad = all[i]
        if (pad == null) {
            if (index != null) {
                model.onPad(null)
                onGone()
            }
            index = null
            held = emptySet()
            return
        }
        if (index != pad.index) {
            index = pad.index
            held = emptySet()
            model.onPad(describe(pad.id.unsafeCast<String>()))
            onUse()
        }
        val values = HashMap<Int, Float>()
        STICKS.forEachIndexed { i, axis -> values[axis] = pad.axes[i].unsafeCast<Float>() }
        values[MotionEvent.AXIS_LTRIGGER] = pad.buttons[6].value.unsafeCast<Float>()
        values[MotionEvent.AXIS_RTRIGGER] = pad.buttons[7].value.unsafeCast<Float>()
        model.onPadMove(values)
        val now = BUTTONS.filterKeys { pad.buttons[it]?.pressed == true }.values.toSet()
        for (code in held - now) model.onPadKey(code, false)
        for (code in now - held) {
            onUse()
            // Some pages take every button but the one for the menu. Under the others the flight has the first say.
            val taken = PadFocus.takesAll && code != KeyEvent.KEYCODE_BUTTON_START
            if (!taken && model.onPadKey(code, true)) continue
            when (code) {
                KeyEvent.KEYCODE_BUTTON_A -> PadFocus.press()
                KeyEvent.KEYCODE_BUTTON_B -> PadFocus.back()
                KeyEvent.KEYCODE_DPAD_UP -> PadFocus.move(0, -1)
                KeyEvent.KEYCODE_DPAD_DOWN -> PadFocus.move(0, 1)
                KeyEvent.KEYCODE_DPAD_LEFT -> PadFocus.move(-1, 0)
                KeyEvent.KEYCODE_DPAD_RIGHT -> PadFocus.move(1, 0)
            }
        }
        held = now
    }

    private fun describe(id: String): Pad {
        fun number(what: String) = Regex("$what: ?([0-9a-fA-F]{4})").find(id)?.groupValues?.get(1)?.toInt(16) ?: 0
        return Pad(
            id.substringBefore(" (").ifBlank { "Controller" }, number("Vendor"), number("Product"),
            STICKS.map { PadAxis(it, -1f, 1f, 0.1f) } + listOf(MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_RTRIGGER).map { PadAxis(it, 0f, 1f, 0f) },
        )
    }

    private companion object {
        val STICKS = listOf(MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ)

        val BUTTONS = mapOf(
            0 to KeyEvent.KEYCODE_BUTTON_A,
            1 to KeyEvent.KEYCODE_BUTTON_B,
            2 to KeyEvent.KEYCODE_BUTTON_X,
            3 to KeyEvent.KEYCODE_BUTTON_Y,
            4 to KeyEvent.KEYCODE_BUTTON_L1,
            5 to KeyEvent.KEYCODE_BUTTON_R1,
            8 to KeyEvent.KEYCODE_BUTTON_SELECT,
            9 to KeyEvent.KEYCODE_BUTTON_START,
            12 to KeyEvent.KEYCODE_DPAD_UP,
            13 to KeyEvent.KEYCODE_DPAD_DOWN,
            14 to KeyEvent.KEYCODE_DPAD_LEFT,
            15 to KeyEvent.KEYCODE_DPAD_RIGHT,
        )
    }
}

/** Everything a pilot can fly with here: two sticks on the screen, the keyboard, the mouse wheel and a gamepad. */
internal class Hands(private val model: YardViewModel, left: HTMLElement, right: HTMLElement) {
    private val leftStick = Stick(left)
    private val rightStick = Stick(right)
    private val keys = Keys()
    private val pads = Pads(model, onUse = { device = Device.PAD }, onGone = { device = usual })

    private val usual = if (window.matchMedia("(pointer: coarse)").matches) Device.TOUCH else Device.KEYS

    /** What was used last, for the words on the screen. */
    var device = usual
        private set
    private val flying: Boolean get() = model.screen == Screen.FLIGHT && !model.paused

    init {
        window.addEventListener("keydown", ::onKey)
        window.addEventListener("keyup", ::onKeyUp)
        window.addEventListener("blur", { letGo() })
        window.addEventListener("pointerdown", { if (it.asDynamic().pointerType != "mouse" && model.controller.pad == null) device = Device.TOUCH })
        window.addEventListener("wheel", ::onWheel, js("({passive: false})"))
    }

    fun letGo() {
        keys.releaseAll()
        leftStick.letGo()
        rightStick.letGo()
    }

    private fun onKey(event: Event) {
        event as KeyboardEvent
        val job = Keys.JOBS[event.code] ?: return
        if (event.ctrlKey || event.metaKey || event.altKey) return
        device = Device.KEYS
        if (job == KeyJob.MENU) {
            if (event.repeat || model.screen != Screen.FLIGHT) return
            if (model.mapOpen) model.toggleMap() else if (model.sidebarOpen) model.closeSidebar() else if (model.homeMenu) model.closeHomeMenu() else model.openHomeMenu()
            return
        }
        if (job == KeyJob.MAP && (flying || model.mapOpen)) {
            if (!event.repeat && model.summary == null) model.toggleMap()
            return
        }
        if (!flying) return
        // Or the page would scroll, and Space would press the last button once more.
        event.preventDefault()
        if (job in HELD) keys.press(job) else if (!event.repeat) press(job)
    }

    private fun press(job: KeyJob) = when (job) {
        KeyJob.TAKE_OFF_OR_LAND -> upOrDown()
        KeyJob.HOME -> model.toggleReturnHome()
        KeyJob.VIEW -> model.selectView(if (model.viewFrom == ViewFrom.CAMERA) ViewFrom.BEHIND else ViewFrom.CAMERA)
        KeyJob.ZOOM -> model.nextZoom()
        KeyJob.SHUTTER -> model.pressShutter()
        KeyJob.CINE -> model.selectMode(SpeedMode.CINE)
        KeyJob.NORMAL -> model.selectMode(SpeedMode.NORMAL)
        KeyJob.SPORT -> model.selectMode(SpeedMode.SPORT)
        else -> Unit
    }

    private fun onKeyUp(event: Event) {
        val job = Keys.JOBS[(event as KeyboardEvent).code] ?: return
        keys.release(job)
        if (flying && job == KeyJob.TAKE_OFF_OR_LAND) event.preventDefault()
    }

    /** One key for what the button at the top left offers. */
    private fun upOrDown() = when {
        model.summary != null -> PadFocus.press()
        model.stage == Stage.PARKED -> model.takeOff()
        model.returnHome -> model.toggleReturnHome()
        model.landsHere -> model.stopLanding()
        else -> model.landHere()
    }

    private fun onWheel(event: Event) {
        if (!flying || (event.target as? Element)?.closest(".card") != null) return
        event.preventDefault()
        val it: dynamic = event
        val pixels = it.deltaY.unsafeCast<Float>() * if (it.deltaMode == 1) 33f else if (it.deltaMode == 2) 400f else 1f
        model.tiltCamera(model.aircraft.gimbalDeg - pixels.coerceIn(-150f, 150f) * DEGREES_PER_PIXEL)
    }

    fun frame(dt: Float) {
        pads.frame()
        val typed = keys.axes(dt)
        if (!flying) return
        model.onTouch(
            Axes(
                leftX = if (leftStick.isHeld) leftStick.x else typed.leftX,
                leftY = if (leftStick.isHeld) leftStick.y else typed.leftY,
                rightX = if (rightStick.isHeld) rightStick.x else typed.rightX,
                rightY = if (rightStick.isHeld) rightStick.y else typed.rightY,
                wheel = typed.wheel,
            ),
        )
    }

    fun show() {
        val now = model.sticksOnScreen()
        leftStick.show(now.leftX, now.leftY)
        rightStick.show(now.rightX, now.rightY)
    }

    private companion object {
        /** These count for as long as they are held. All others do something once. */
        val HELD = setOf(KeyJob.UP, KeyJob.DOWN, KeyJob.TURN_LEFT, KeyJob.TURN_RIGHT, KeyJob.FORWARD, KeyJob.BACK, KeyJob.LEFT, KeyJob.RIGHT, KeyJob.TILT_UP, KeyJob.TILT_DOWN)

        /** One notch of a mouse wheel is 100 pixels. */
        const val DEGREES_PER_PIXEL = 0.05f
    }
}

internal fun find(id: String): HTMLElement = document.getElementById(id) as HTMLElement
