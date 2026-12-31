package yard.drone.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import yard.drone.app.input.RemoteButton
import yard.drone.app.protocol.Axes
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.ChaseCamera
import yard.drone.app.sim.SpeedMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sin

/**
 * What there is on an RC-N1, and where: [at] is its middle in the units of the drawing, see [RemotePicture].
 * [code] is the button that the remote reports, if it is one.
 */
internal enum class RemotePart(val title: String, val at: Offset, val short: String, val code: Int? = null, val glow: Float = 34f) {
    LEFT("Left stick", Offset(180f, 177f), "Climb and turn", glow = 60f),
    RIGHT("Right stick", Offset(437f, 177f), "Forward, back, sideways", glow = 60f),
    DIAL("Dial", Offset(194f, 108f), "Tilts the camera"),
    SHUTTER("Shutter", Offset(423f, 108f), "Photo, or start and stop video", RemoteButton.SHUTTER),
    MODE("Photo / video", Offset(496f, 154f), "Switches between them", RemoteButton.MODE),
    FN("Fn", Offset(121f, 154f), "Once: camera. Twice: map", RemoteButton.FN),
    PAUSE("Return / pause", Offset(236.5f, 258f), "Press: stop. Hold: fly home", RemoteButton.PAUSE),
    SWITCH("Mode switch", Offset(308.5f, 258f), "Cine, Normal, Sport", glow = 40f),
}

/** One thing to do with a part. [arrow] is where a stick has to go: x to the right and y up. */
internal class Ask(val text: String, val arrow: Offset? = null)

/** One lesson: where the part is, what it does, and what to do with it. */
internal enum class RemoteStep(val part: RemotePart, val where: String, val about: String, val asks: List<Ask>) {
    LEFT(
        RemotePart.LEFT, "On the front, on the left", "Up and down makes the drone climb and sink. Left and right turns it.",
        listOf(Ask("Push it up", Offset(0f, 1f)), Ask("Now pull it down", Offset(0f, -1f)), Ask("Push it to the left", Offset(-1f, 0f)), Ask("And to the right", Offset(1f, 0f))),
    ),
    RIGHT(
        RemotePart.RIGHT, "On the front, on the right", "Flies forward, back and sideways, without turning.",
        listOf(Ask("Push it up", Offset(0f, 1f)), Ask("Now pull it down", Offset(0f, -1f)), Ask("Push it to the left", Offset(-1f, 0f)), Ask("And to the right", Offset(1f, 0f))),
    ),
    DIAL(
        RemotePart.DIAL, "On the top edge, on the left", "Tilts the camera. While you hold Fn, it zooms instead.",
        listOf(Ask("Turn it all the way to one side"), Ask("Now to the other side")),
    ),
    SHUTTER(RemotePart.SHUTTER, "On the top edge, on the right", "Takes a photo. In video mode it starts the video, and stops it again.", listOf(Ask("Press it now"))),
    MODE(RemotePart.MODE, "On the front, at the top right", "Switches between photo and video.", listOf(Ask("Press it now"))),
    FN(RemotePart.FN, "On the front, at the top left", "Points the camera straight down, or straight ahead again. Two quick presses open the big map.", listOf(Ask("Press it once"))),
    PAUSE(RemotePart.PAUSE, "In the middle, on the left", "A short press stops the drone. Hold it for a second, and the drone flies home by itself.", listOf(Ask("Press it once"))),
    SWITCH(RemotePart.SWITCH, "In the middle", "Cine is slow and smooth, Normal is for every day, and Sport is fast.", listOf(Ask("Slide it to another letter"))),
}

/** How the drawing lies on the stage: [scale], and [spot] of the drawing is at [lands] on the stage. */
internal class GuideCamera(val scale: Float, val spot: Offset, val lands: Offset) {
    val shift: Offset get() = lands - spot * scale
}

/** How the drawing lies on the stage right now. */
internal data class GuideView(val scale: Float, val shift: Offset) {
    fun on(spot: Offset): Offset = shift + spot * scale
}

/**
 * The lesson about the remote. First each part on its own: it glows, the pilot tries it, it turns green and the
 * view glides on. Then the whole remote with all its names, where everything can be tried again. The phone in
 * the drawing shows a small flight that does what the remote says.
 */
internal class RemoteGuide(knowsAll: Boolean = false) {
    var tries by mutableStateOf(knowsAll)
        private set
    var step by mutableStateOf(RemoteStep.LEFT)
        private set

    /** Which of the step's asks is next. After the last one the step is done. */
    var ask by mutableIntStateOf(0)
        private set
    val done: Boolean get() = !tries && ask >= step.asks.size

    /** The wrong part that the pilot tried last, for a moment. */
    var wrong by mutableStateOf<RemotePart?>(null)
        private set

    /** In the second half, the part that the pilot tries. */
    var lit by mutableStateOf<RemotePart?>(null)
        private set
    var axes by mutableStateOf(Axes.center())
        private set
    var mode by mutableStateOf(SpeedMode.NORMAL)
        private set

    /** Runs on while the lesson is open, and moves everything that pulses. */
    var seconds by mutableFloatStateOf(0f)
        private set

    /** From 0 to 1 while the view glides here from the step before. */
    var glide by mutableFloatStateOf(if (knowsAll) 1f else 0f)
        private set

    /** Seconds since the step was done, for the tick. */
    var doneFor by mutableFloatStateOf(0f)
        private set
    val flight = GuideFlight()

    /** The size of the screen in pixels. */
    var width by mutableIntStateOf(0)
    var height by mutableIntStateOf(0)

    /** What just happened, for the sound and the fingers. True means that a whole step is done. */
    var onRight: (Boolean) -> Unit = {}

    /** The pilot insists that these bits are the button that was asked for. */
    var onNamed: (Int, Int) -> Unit = { _, _ -> }

    /** How often in a row the pilot has pressed the same wrong button, and which bits it sent. */
    private var insisted = 0
    private var insistedBits = 0

    /** One more press of the wrong button, and Yard believes that it is the right one. */
    val almostBelieves: Boolean get() = wrong?.code != null && insisted == BELIEVED - 1

    private var from: RemoteStep? = null
    private var modeBefore: SpeedMode? = null
    private var dialWent = 0f
    private var wrongFor = 0f
    private var litFor = 0f

    /** What the last step moved has to come back before it can be wrong. */
    private var letGo = true

    fun button(code: Int, down: Boolean, bits: Int = 0) {
        if (!down) return
        val part = RemotePart.entries.firstOrNull { it.code == code } ?: return
        val asked = step.part.code
        if (!tries && !done && glide >= 1f && asked != null && part != step.part && bits != 0) {
            insisted = if (bits == insistedBits) insisted + 1 else 1
            insistedBits = bits
            if (insisted >= BELIEVED) {
                onNamed(bits, asked)
                return used(step.part)
            }
        }
        used(part)
    }

    private fun used(part: RemotePart) {
        flight.use(part)
        if (tries) return light(part)
        if (done || glide < 1f) return
        if (part == step.part) return right()
        wrong = part
        wrongFor = 0f
    }

    private fun right() {
        ask++
        wrong = null
        insisted = 0
        insistedBits = 0
        doneFor = 0f
        dialWent = 0f
        onRight(done)
    }

    private fun light(part: RemotePart) {
        lit = part
        litFor = 0f
    }

    fun frame(dt: Float, axes: Axes, mode: SpeedMode) {
        seconds += dt
        this.axes = axes
        flight.step(dt, axes, mode)
        val slid = modeBefore != null && modeBefore != mode
        modeBefore = mode
        this.mode = mode
        glide = (glide + dt / GLIDE_S).coerceAtMost(1f)
        wrongFor += dt
        if (wrongFor > WRONG_S) wrong = null
        litFor += dt
        if (litFor > LIT_S) lit = null
        if (slid) used(RemotePart.SWITCH)
        if (tries) {
            moved()?.let(::light)
        } else if (done) {
            doneFor += dt
            if (doneFor > DONE_S) next()
        } else if (glide >= 1f) {
            watchAxes()
        }
    }

    /** The stick or dial that is far from its middle. */
    private fun moved(): RemotePart? = when {
        hypot(axes.leftX, axes.leftY) > FAR -> RemotePart.LEFT
        hypot(axes.rightX, axes.rightY) > FAR -> RemotePart.RIGHT
        abs(axes.wheel) > FAR -> RemotePart.DIAL
        else -> null
    }

    private fun watchAxes() {
        val part = moved()
        if (part == null) letGo = true
        if (part == null || part != step.part && !letGo) return
        if (part != step.part) {
            wrong = part
            wrongFor = 0f
            return
        }
        if (part == RemotePart.DIAL) {
            if (dialWent == 0f || dialWent * axes.wheel < 0f) {
                val side = axes.wheel
                right()
                dialWent = side
            }
            return
        }
        val to = step.asks[ask].arrow ?: return
        val x = if (part == RemotePart.LEFT) axes.leftX else axes.rightX
        val y = if (part == RemotePart.LEFT) axes.leftY else axes.rightY
        if (x * to.x + y * to.y > FAR) right()
    }

    private fun next() {
        from = step
        letGo = false
        glide = 0f
        ask = 0
        doneFor = 0f
        dialWent = 0f
        val following = RemoteStep.entries.getOrNull(step.ordinal + 1)
        if (following == null) tries = true else step = following
    }

    /** From the whole remote back to the first part. */
    fun teach() {
        tries = false
        step = RemoteStep.LEFT
        from = null
        ask = 0
        glide = 0f
        lit = null
    }

    /** 1 while a single part is shown, 0 with the whole remote, and between them while the view glides. */
    val closeness: Float
        get() {
            val eased = ease(glide)
            return if (tries) if (from == null) 0f else 1f - eased else if (from == null && glide < 1f) eased else 1f
        }

    /** The step that the view comes from, and the one it goes to. Null is the whole remote. */
    val between: Pair<RemoteStep?, RemoteStep?> get() = from to step.takeIf { !tries }

    val view: GuideView
        get() {
            val a = cameraOf(from)
            val b = cameraOf(step.takeIf { !tries })
            val t = ease(glide)
            // The scale grows evenly, and the shift goes with it, or the picture would swing out on the way.
            val scale = exp(ln(a.scale) + (ln(b.scale) - ln(a.scale)) * t)
            val part = if (a.scale == b.scale) t else (scale - a.scale) / (b.scale - a.scale)
            return GuideView(scale, a.shift + (b.shift - a.shift) * part)
        }

    /** How many pixels a unit of the stage has, and where its corner is. The stage fits on every screen. */
    val stageScale: Float get() = min(width / STAGE_WIDTH, height / STAGE_HEIGHT)
    val stageCorner: Offset get() = Offset((width - STAGE_WIDTH * stageScale) / 2f, (height - STAGE_HEIGHT * stageScale) / 2f)

    /** Where the glass of the phone in the drawing is on the screen, in pixels. */
    fun glass(): Rect {
        val now = view
        val corner = stageCorner + now.on(GLASS.topLeft) * stageScale
        val size = GLASS.size * (now.scale * stageScale)
        return Rect(corner, size)
    }

    companion object {
        const val STAGE_WIDTH = 832f
        const val STAGE_HEIGHT = 384f

        /** The glass of the phone, in the units of the drawing. */
        val GLASS = Rect(92f, -124f, 525f, 79f)
        private const val GLIDE_S = 0.9f
        private const val DONE_S = 1.1f
        private const val WRONG_S = 2.2f
        private const val LIT_S = 2f

        /** Whoever only looks around presses each button once. */
        private const val BELIEVED = 3
        private const val FAR = 0.7f

        private val WHOLE = GuideCamera(0.655f, Offset(308.5f, -173f), Offset(416f, 8f))

        fun cameraOf(step: RemoteStep?): GuideCamera = when (step) {
            null -> WHOLE
            RemoteStep.LEFT -> GuideCamera(1.26f, step.part.at, Offset(232f, 268f))
            RemoteStep.RIGHT -> GuideCamera(1.26f, step.part.at, Offset(330f, 268f))
            RemoteStep.DIAL -> GuideCamera(1.26f, step.part.at, Offset(250f, 236f))
            RemoteStep.SHUTTER -> GuideCamera(1.26f, step.part.at, Offset(352f, 236f))
            RemoteStep.MODE -> GuideCamera(1.26f, step.part.at, Offset(380f, 262f))
            RemoteStep.FN -> GuideCamera(1.26f, step.part.at, Offset(170f, 262f))
            RemoteStep.PAUSE, RemoteStep.SWITCH -> GuideCamera(1.05f, step.part.at, Offset(270f, 322f))
        }

        fun ease(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    }
}

/**
 * The flight on the phone in the drawing. It is no real one: the drone cannot leave its spot by far, and it
 * cannot crash, so that nobody has to look after it while learning the buttons.
 */
internal class GuideFlight {
    private var x = 0f
    private var y = START_HEIGHT
    private var z = 0f
    private var vx = 0f
    private var vy = 0f
    private var vz = 0f
    private var yaw = 0f
    private var yawRate = 0f
    private var gimbal = 0f
    private var gimbalGoal: Float? = null
    private val chase = ChaseCamera()

    var craft by mutableStateOf(craft())
        private set
    var eye by mutableStateOf(chase.follow(0.0, craft) { _, _, _ -> true })
        private set

    /** 1 when a photo is taken, and then quickly 0 again. */
    var flash by mutableFloatStateOf(0f)
        private set
    var video by mutableStateOf(false)
        private set
    var filming by mutableStateOf(false)
        private set

    fun use(part: RemotePart) {
        when (part) {
            RemotePart.SHUTTER -> if (video) filming = !filming else flash = 1f
            RemotePart.MODE -> if (!filming) video = !video
            RemotePart.FN -> gimbalGoal = if ((gimbalGoal ?: gimbal) > -45f) -90f else 0f
            RemotePart.PAUSE -> {
                vx = 0f
                vy = 0f
                vz = 0f
                yawRate = 0f
            }
            else -> Unit
        }
    }

    fun step(dt: Float, axes: Axes, mode: SpeedMode) {
        val top = when (mode) {
            SpeedMode.CINE -> 2.5f
            SpeedMode.NORMAL -> 5f
            SpeedMode.SPORT -> 8f
        }
        val heading = Math.toRadians(yaw.toDouble())
        val east = axes.rightX * cos(heading).toFloat() + axes.rightY * sin(heading).toFloat()
        val north = axes.rightY * cos(heading).toFloat() - axes.rightX * sin(heading).toFloat()
        val soon = 1f - exp(-dt / SOON_S)
        vx += (east * top - vx) * soon
        vz += (north * top - vz) * soon
        vy += (axes.leftY * CLIMB - vy) * soon
        yawRate += (axes.leftX * TURN - yawRate) * soon
        yaw += yawRate * dt
        x += vx * dt
        z += vz * dt
        y = (y + vy * dt).coerceIn(LOWEST, HIGHEST)
        // A soft leash instead of a wall.
        val far = hypot(x, z)
        if (far > LEASH) {
            x *= LEASH / far
            z *= LEASH / far
        }
        if (axes == Axes.center()) {
            val back = 1f - exp(-dt / BACK_S)
            x -= x * back
            z -= z * back
            y += (START_HEIGHT - y) * back
        }
        if (axes.wheel != 0f) gimbalGoal = null
        gimbal = (gimbal + axes.wheel * 60f * dt).coerceIn(-90f, 0f)
        gimbalGoal?.let { gimbal += (it - gimbal).coerceIn(-120f * dt, 120f * dt) }
        flash = (flash - dt / FLASH_S).coerceAtLeast(0f)
        craft = craft()
        eye = chase.follow(dt.toDouble(), craft) { _, _, _ -> true }
    }

    private fun craft(): AircraftState {
        val heading = Math.toRadians(yaw.toDouble())
        val ahead = vx * sin(heading).toFloat() + vz * cos(heading).toFloat()
        val side = vx * cos(heading).toFloat() - vz * sin(heading).toFloat()
        return AircraftState.start().copy(
            x = x, y = y, z = z, vx = vx, vy = vy, vz = vz, yawDeg = yaw, gimbalDeg = gimbal,
            pitchDeg = ahead * LEAN, rollDeg = side * LEAN,
        )
    }

    private companion object {
        const val START_HEIGHT = 7f
        const val LOWEST = 1.2f
        const val HIGHEST = 14f
        const val LEASH = 9f
        const val CLIMB = 3f
        const val TURN = 70f
        const val SOON_S = 0.25f
        const val BACK_S = 5f
        const val FLASH_S = 0.35f

        /** Degrees for each meter a second. */
        const val LEAN = 2.6f
    }
}
