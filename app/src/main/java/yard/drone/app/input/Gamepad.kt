package yard.drone.app.input

import android.view.KeyEvent
import android.view.MotionEvent
import yard.drone.app.protocol.Axes
import kotlin.math.abs
import kotlin.math.max

/** What a button on a controller can do in a flight. */
enum class PadJob(val label: String) {
    TAKE_OFF("Take off, or return home"),
    LAND("Land here"),
    BRAKE("Stop and hold still"),
    PHOTO("Take a photo, or start and stop a video"),
    CAPTURE("Switch photo and video"),
    ZOOM("Zoom"),
    SLOWER("Slower flight mode"),
    FASTER("Faster flight mode"),
    LEVEL("Camera straight ahead, or straight down"),
    TILT_UP("Tilt the camera up"),
    TILT_DOWN("Tilt the camera down"),
    VIEW("View from the drone, or from behind"),
    MAP("Open the big map"),
    MENU("Pause and menu"),
    SETTINGS("Settings"),
    START_AGAIN("Start again on the pad"),
}

/** The four things that the sticks do. [push] asks for the positive direction, as in [Axes]. */
enum class PadStick(val push: String) {
    CLIMB("Push the stick you want to climb with all the way up"),
    TURN("Push the stick you want to turn with all the way right"),
    FORWARD("Push the stick you want to fly forward with all the way up"),
    SIDE("Push the stick you want to fly sideways with all the way right"),
}

/** One axis of the controller. With [flip], its positive end is down or left. */
data class AxisPick(val axis: Int, val flip: Boolean)

/** One axis as Android describes it. Triggers rest at [min], sticks rest halfway. */
data class PadAxis(val id: Int, val min: Float, val max: Float, val flat: Float) {
    val isTrigger: Boolean get() = min >= 0f

    /** From 0 at rest to 1 when pulled. Some controllers count a trigger from -1. */
    fun pulled(value: Float): Float = if (max > min) ((value - min) / (max - min)).coerceIn(0f, 1f) else 0f

    /** From -1 to 1, and exactly 0 near the middle, where worn sticks rest. */
    fun pushed(value: Float): Float {
        val half = (max - min) / 2f
        if (half <= 0f) return 0f
        val at = (value - (max + min) / 2f) / half
        val dead = (flat / half).coerceIn(LEAST_DEAD, MOST_DEAD)
        val past = (abs(at) - dead) / (1f - dead)
        return if (past <= 0f) 0f else if (at > 0f) past.coerceAtMost(1f) else -past.coerceAtMost(1f)
    }

    private companion object {
        const val LEAST_DEAD = 0.06f
        const val MOST_DEAD = 0.3f
    }
}

/** A controller that Android knows, by Bluetooth or cable. */
data class Pad(val name: String, val vendor: Int, val product: Int, val axes: List<PadAxis>) {
    /** Pads of one model share a setup. */
    val key: String get() = "pad_%04x_%04x".format(vendor, product)
    val code: String get() = "%04x:%04x".format(vendor, product)

    fun axis(id: Int): PadAxis? = axes.firstOrNull { it.id == id }
}

/** Which axis and which button does what. */
data class PadSetup(
    val sticks: Map<PadStick, AxisPick>,
    val tiltUp: Int?,
    val tiltDown: Int?,
    val buttons: Map<Int, PadJob>,
) {
    /** One line of text, for the phone's storage. */
    fun write(): String = listOf(
        sticks.entries.joinToString(",") { (stick, pick) -> "${stick.name}=${pick.axis}${if (pick.flip) "-" else "+"}" },
        "${tiltUp ?: ""},${tiltDown ?: ""}",
        buttons.entries.joinToString(",") { (code, job) -> "$code=${job.name}" },
    ).joinToString("|")

    /** The stick axes, and the camera tilt from the triggers and from held buttons. */
    fun read(pad: Pad, values: Map<Int, Float>, held: Set<Int>): Axes {
        fun stick(which: PadStick): Float {
            val pick = sticks[which] ?: return 0f
            val push = pad.axis(pick.axis)?.pushed(values[pick.axis] ?: return 0f) ?: return 0f
            // Never −0, which is not equal to a stick at rest.
            return if (push == 0f) 0f else if (pick.flip) -push else push
        }
        fun pull(axis: Int?, job: PadJob): Float {
            val pulled = axis?.let { id -> values[id]?.let { pad.axis(id)?.pulled(it) } } ?: 0f
            return max(if (pulled < TRIGGER_REST) 0f else pulled, if (held.any { buttons[it] == job }) 1f else 0f)
        }
        return Axes(
            leftX = stick(PadStick.TURN),
            leftY = stick(PadStick.CLIMB),
            rightX = stick(PadStick.SIDE),
            rightY = stick(PadStick.FORWARD),
            wheel = pull(tiltUp, PadJob.TILT_UP) - pull(tiltDown, PadJob.TILT_DOWN),
        )
    }

    /** Gives [job] to [code]. Its old button and the button's old job are both free after that. */
    fun with(code: Int, job: PadJob): PadSetup = copy(buttons = buttons.filter { it.key != code && it.value != job } + (code to job))

    fun with(stick: PadStick, pick: AxisPick): PadSetup = copy(
        sticks = sticks + (stick to pick),
        // A stick that steers cannot also tilt the camera.
        tiltUp = tiltUp.takeIf { it != pick.axis },
        tiltDown = tiltDown.takeIf { it != pick.axis },
    )

    companion object {
        private const val TRIGGER_REST = 0.08f

        /**
         * Most controllers report the right stick as Z and RZ. A few report it as RX and RY, with the
         * triggers on Z and RZ. The left stick climbs and turns, as on a DJI remote.
         */
        fun default(pad: Pad): PadSetup {
            val z = pad.axis(MotionEvent.AXIS_Z)
            val rx = pad.axis(MotionEvent.AXIS_RX)
            val onZ = z != null && pad.axis(MotionEvent.AXIS_RZ) != null && !(z.isTrigger && rx != null)
            val rightX = if (onZ || rx == null) MotionEvent.AXIS_Z else MotionEvent.AXIS_RX
            val rightY = if (onZ || rx == null) MotionEvent.AXIS_RZ else MotionEvent.AXIS_RY
            fun first(vararg ids: Int) = ids.firstOrNull { pad.axis(it) != null }
            val spare = pad.axis(MotionEvent.AXIS_Z)?.isTrigger == true && rightX != MotionEvent.AXIS_Z
            return PadSetup(
                sticks = mapOf(
                    PadStick.CLIMB to AxisPick(MotionEvent.AXIS_Y, flip = true),
                    PadStick.TURN to AxisPick(MotionEvent.AXIS_X, flip = false),
                    PadStick.FORWARD to AxisPick(rightY, flip = true),
                    PadStick.SIDE to AxisPick(rightX, flip = false),
                ),
                tiltUp = first(MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS) ?: MotionEvent.AXIS_RZ.takeIf { spare },
                tiltDown = first(MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE) ?: MotionEvent.AXIS_Z.takeIf { spare },
                buttons = mapOf(
                    KeyEvent.KEYCODE_BUTTON_A to PadJob.TAKE_OFF,
                    KeyEvent.KEYCODE_BUTTON_B to PadJob.MAP,
                    KeyEvent.KEYCODE_BUTTON_X to PadJob.ZOOM,
                    KeyEvent.KEYCODE_BUTTON_Y to PadJob.VIEW,
                    KeyEvent.KEYCODE_BUTTON_L1 to PadJob.CAPTURE,
                    KeyEvent.KEYCODE_BUTTON_R1 to PadJob.PHOTO,
                    KeyEvent.KEYCODE_BUTTON_L2 to PadJob.TILT_DOWN,
                    KeyEvent.KEYCODE_BUTTON_R2 to PadJob.TILT_UP,
                    KeyEvent.KEYCODE_BUTTON_START to PadJob.MENU,
                    KeyEvent.KEYCODE_BUTTON_SELECT to PadJob.SETTINGS,
                    KeyEvent.KEYCODE_DPAD_UP to PadJob.LEVEL,
                    KeyEvent.KEYCODE_DPAD_DOWN to PadJob.LAND,
                    KeyEvent.KEYCODE_DPAD_LEFT to PadJob.SLOWER,
                    KeyEvent.KEYCODE_DPAD_RIGHT to PadJob.FASTER,
                ),
            )
        }

        /** Null when [text] is not a setup. Unknown names are left out. */
        fun parse(text: String): PadSetup? = runCatching {
            val (sticks, tilt, buttons) = text.split("|")
            val (up, down) = tilt.split(",").map { it.toIntOrNull() }
            PadSetup(
                sticks = pairs(sticks).mapNotNull { (name, pick) ->
                    val stick = PadStick.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
                    stick to AxisPick(pick.dropLast(1).toInt(), flip = pick.endsWith("-"))
                }.toMap(),
                tiltUp = up,
                tiltDown = down,
                buttons = pairs(buttons).mapNotNull { (code, name) ->
                    val job = PadJob.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
                    code.toInt() to job
                }.toMap(),
            )
        }.getOrNull()

        private fun pairs(text: String): List<Pair<String, String>> =
            text.split(",").filter { "=" in it }.map { it.substringBefore("=") to it.substringAfter("=") }
    }
}

/** Watches for the axis that the pilot pushes. It has to leave its resting place by more than half its way. */
class AxisCatch(private val pad: Pad, rest: Map<Int, Float>) {
    private val rest = rest.toMap()

    fun caught(values: Map<Int, Float>, taken: Set<Int>): AxisPick? = pad.axes
        .filter { !it.isTrigger && it.id !in taken && it.id != MotionEvent.AXIS_HAT_X && it.id != MotionEvent.AXIS_HAT_Y }
        .map { axis -> axis to ((values[axis.id] ?: 0f) - (rest[axis.id] ?: 0f)) / ((axis.max - axis.min) / 2f) }
        .filter { (_, moved) -> abs(moved) > FAR }
        .maxByOrNull { (_, moved) -> abs(moved) }
        ?.let { (axis, moved) -> AxisPick(axis.id, flip = moved < 0f) }

    private companion object {
        const val FAR = 0.6f
    }
}

/** Buttons of a DJI remote share the list with those of gamepads, from this number up. */
const val REMOTE_BUTTONS = 10_000

/** The name on the button, as most controllers print it. */
fun buttonName(code: Int, playStation: Boolean = false): String = when (code) {
    KeyEvent.KEYCODE_BUTTON_A -> if (playStation) "Cross" else "A"
    KeyEvent.KEYCODE_BUTTON_B -> if (playStation) "Circle" else "B"
    KeyEvent.KEYCODE_BUTTON_X -> if (playStation) "Square" else "X"
    KeyEvent.KEYCODE_BUTTON_Y -> if (playStation) "Triangle" else "Y"
    KeyEvent.KEYCODE_BUTTON_C -> "C"
    KeyEvent.KEYCODE_BUTTON_Z -> "Z"
    KeyEvent.KEYCODE_BUTTON_L1 -> if (playStation) "L1" else "Left bumper"
    KeyEvent.KEYCODE_BUTTON_R1 -> if (playStation) "R1" else "Right bumper"
    KeyEvent.KEYCODE_BUTTON_L2 -> if (playStation) "L2" else "Left trigger"
    KeyEvent.KEYCODE_BUTTON_R2 -> if (playStation) "R2" else "Right trigger"
    KeyEvent.KEYCODE_BUTTON_THUMBL -> "Left stick press"
    KeyEvent.KEYCODE_BUTTON_THUMBR -> "Right stick press"
    KeyEvent.KEYCODE_BUTTON_START -> if (playStation) "Options" else "Menu"
    KeyEvent.KEYCODE_BUTTON_SELECT -> if (playStation) "Create" else "View"
    KeyEvent.KEYCODE_BUTTON_MODE -> "Home"
    KeyEvent.KEYCODE_DPAD_UP -> "Pad up"
    KeyEvent.KEYCODE_DPAD_DOWN -> "Pad down"
    KeyEvent.KEYCODE_DPAD_LEFT -> "Pad left"
    KeyEvent.KEYCODE_DPAD_RIGHT -> "Pad right"
    in KeyEvent.KEYCODE_BUTTON_1..KeyEvent.KEYCODE_BUTTON_16 -> "Button ${code - KeyEvent.KEYCODE_BUTTON_1 + 1}"
    RemoteButton.FN -> "Fn"
    RemoteButton.FN_TWICE -> "Fn, twice"
    RemoteButton.MODE -> "Photo/video"
    RemoteButton.SHUTTER -> "Shutter"
    RemoteButton.PAUSE -> "Return/pause"
    in REMOTE_BUTTONS..REMOTE_BUTTONS + 15 -> "Remote button ${code - REMOTE_BUTTONS + 1}"
    else -> "Button $code"
}

/** Who made it, and whether anybody has flown Yard with it. Only say "tested" once a person has. */
enum class Standing(val label: String) {
    TESTED("Tested"),
    LIKELY("Should work"),
    UNKNOWN("Not tried yet"),
}

object KnownPads {
    const val DJI = 0x2CA3
    private const val SONY = 0x054C
    private val likely = setOf(
        0x045E, // Microsoft
        SONY,
        0x057E, // Nintendo
        0x2DC8, // 8BitDo
        0x18D1, // Google
        0x1532, // Razer
        0x046D, // Logitech
        0x0B05, // Asus
        0x20D6, // PowerA
        0x0E6F, // PDP
        0x27F8, // GameSir and others
        0x3537, // GameSir
        0x358A, // Backbone
    )

    fun standing(vendor: Int): Standing = if (vendor in likely) Standing.LIKELY else Standing.UNKNOWN
    fun isPlayStation(pad: Pad?): Boolean = pad?.vendor == SONY
}
