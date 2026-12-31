package yard.drone.app.input

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import yard.drone.app.protocol.Axes
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** The DJI remote on the cable, as Android names it. */
data class RemoteId(val name: String, val vendor: Int, val product: Int)

/** What the setup waits for. */
sealed interface Learning {
    data class Button(val job: PadJob) : Learning
    data class Stick(val stick: PadStick) : Learning
}

/** How far each stick got in each direction, and which buttons came through. */
data class Tally(
    val up: Float = 0f, val down: Float = 0f, val turnLeft: Float = 0f, val turnRight: Float = 0f,
    val forward: Float = 0f, val back: Float = 0f, val left: Float = 0f, val right: Float = 0f,
    val tiltUp: Float = 0f, val tiltDown: Float = 0f,
    val pressed: Set<Int> = emptySet(),
) {
    fun with(axes: Axes) = copy(
        up = max(up, axes.leftY), down = max(down, -axes.leftY),
        turnLeft = max(turnLeft, -axes.leftX), turnRight = max(turnRight, axes.leftX),
        forward = max(forward, axes.rightY), back = max(back, -axes.rightY),
        left = max(left, -axes.rightX), right = max(right, axes.rightX),
        tiltUp = max(tiltUp, axes.wheel), tiltDown = max(tiltDown, -axes.wheel),
    )

    val directions: List<Pair<String, Float>>
        get() = listOf(
            "Up" to up, "Down" to down, "Turn left" to turnLeft, "Turn right" to turnRight,
            "Forward" to forward, "Back" to back, "Left" to left, "Right" to right,
        )

    /** Every direction got close to its end. */
    val sticksWork: Boolean get() = directions.all { it.second >= FULL }

    companion object {
        const val FULL = 0.9f
    }
}

/** The controller in the pilot's hands: what it is, how it is set up, and what it has done in the test. */
class ControllerDesk(private val prefs: SharedPreferences) {
    var pad by mutableStateOf<Pad?>(null)
        private set
    var remote by mutableStateOf<RemoteId?>(null)
        private set
    var setup by mutableStateOf<PadSetup?>(null)
        private set

    /** What the phone sees on its USB cable, for the report. Empty when it sees nothing. */
    var cable by mutableStateOf("")

    /** What the buttons of a DJI remote do. */
    var remoteButtons by mutableStateOf(prefs.getString(REMOTE_KEY, null)?.let(PadSetup::parse)?.buttons ?: RemoteButton.standard)
        private set

    /** Which button of the remote a bit of its button word is, where the pilot had to show it. The cable's thread reads this. */
    @Volatile
    var bitNames: Map<Int, Int> = readBits(prefs.getString(BITS_KEY, null))
        private set

    /** The bits that each button of the remote has sent, for the report. */
    private var seenBits = emptyMap<Int, Int>()

    /** Where the gamepad's sticks are, for the flight. */
    var axes by mutableStateOf(Axes.center())
        private set
    var held by mutableStateOf(emptySet<Int>())
        private set
    var learning by mutableStateOf<Learning?>(null)
        private set
    var tally by mutableStateOf(Tally())
        private set

    private var values = emptyMap<Int, Float>()
    private var catch: AxisCatch? = null
    private var rest = emptyMap<Int, Float>()

    /** The stick that was just learned has to come back before the next one counts. */
    private var letGo = true
    private var learned = emptyMap<PadStick, AxisPick>()

    val isChanged: Boolean
        get() = pad?.let { setup != PadSetup.default(it) } == true || remoteButtons != RemoteButton.standard || bitNames.isNotEmpty()

    fun plug(next: Pad) {
        if (next == pad) return
        val other = next.key != pad?.key
        pad = next
        setup = prefs.getString(next.key, null)?.let(PadSetup::parse) ?: PadSetup.default(next)
        if (other) tally = Tally()
        rest()
    }

    fun unplug() {
        pad = null
        setup = null
        rest()
    }

    fun meet(next: RemoteId?) {
        if (next != null && next != remote) tally = Tally()
        remote = next
    }

    /** Lets go of everything. A controller that falls silent must not keep flying. */
    fun rest() {
        values = emptyMap()
        held = emptySet()
        axes = Axes.center()
        learning = null
    }

    fun move(next: Map<Int, Float>) {
        val pad = pad ?: return
        values = next
        when (learning) {
            is Learning.Stick -> learnStick(pad)
            else -> refresh()
        }
    }

    /** What a press does in a flight. Null while the setup takes it, and for a button without a job. */
    fun press(code: Int): PadJob? {
        held = held + code
        tally = tally.copy(pressed = tally.pressed + code)
        val job = (learning as? Learning.Button)?.job
        if (job != null) {
            give(code, job)
            return null
        }
        refresh()
        return if (code >= REMOTE_BUTTONS) remoteButtons[code] else setup?.buttons?.get(code)
    }

    fun release(code: Int) {
        held = held - code
        refresh()
    }

    fun watch(now: Axes) {
        tally = tally.with(now)
    }

    fun buttonOf(job: PadJob): String? {
        val code = setup?.buttons?.entries?.firstOrNull { it.value == job }?.key
            ?: remoteButtons.takeIf { remote != null || pad == null }.orEmpty().entries.firstOrNull { it.value == job }?.key
        val pad = pad
        val trigger = when (job) {
            PadJob.TILT_UP -> setup?.tiltUp
            PadJob.TILT_DOWN -> setup?.tiltDown
            else -> null
        }
        return when {
            code != null -> buttonName(code, KnownPads.isPlayStation(pad))
            trigger != null -> if (job == PadJob.TILT_UP) "Right trigger" else "Left trigger"
            else -> null
        }
    }

    fun learnButton(job: PadJob) {
        learning = if (learning == Learning.Button(job)) null else Learning.Button(job)
        refresh()
    }

    fun learnSticks() {
        val pad = pad ?: return
        learned = emptyMap()
        rest = values
        catch = AxisCatch(pad, rest)
        letGo = true
        axes = Axes.center()
        learning = Learning.Stick(PadStick.entries.first())
    }

    fun stopLearning() {
        learning = null
        refresh()
    }

    /** Back to how this controller came. */
    fun forget() {
        learning = null
        val edit = prefs.edit().remove(REMOTE_KEY).remove(BITS_KEY)
        remoteButtons = RemoteButton.standard
        bitNames = emptyMap()
        pad?.let {
            edit.remove(it.key)
            setup = PadSetup.default(it)
        }
        edit.apply()
        refresh()
    }

    fun clearTest() {
        tally = Tally()
    }

    private fun give(code: Int, job: PadJob) {
        learning = null
        if (code >= REMOTE_BUTTONS) giveRemote(code, job) else keep((setup ?: return).with(code, job))
    }

    /** The pilot has shown that these bits are this button. What the button does stays as it is. */
    fun nameBits(bits: Int, code: Int) {
        bitNames = bitNames + (0 until 16).filter { bits and (1 shl it) != 0 }.map { it to code }
        prefs.edit().putString(BITS_KEY, bitNames.entries.joinToString(",") { "${it.key}=${it.value}" }).apply()
    }

    fun saw(code: Int, bits: Int) {
        seenBits = seenBits + (code to ((seenBits[code] ?: 0) or bits))
    }

    /** Such as "Shutter 0x0060, Fn 0x0002". */
    val bitsSeen: String
        get() = seenBits.entries.joinToString(", ") { "${buttonName(it.key)} 0x%04x".format(it.value) }

    fun giveRemote(code: Int, job: PadJob) {
        remoteButtons = PadSetup(emptyMap(), null, null, remoteButtons).with(code, job).buttons
        prefs.edit().putString(REMOTE_KEY, PadSetup(emptyMap(), null, null, remoteButtons).write()).apply()
    }

    private fun learnStick(pad: Pad) {
        val stick = (learning as? Learning.Stick)?.stick ?: return
        if (!letGo) {
            letGo = learned.values.all { pick ->
                val half = pad.axis(pick.axis)?.let { (it.max - it.min) / 2f } ?: 1f
                abs((values[pick.axis] ?: 0f) - (rest[pick.axis] ?: 0f)) < BACK * half
            }
            if (!letGo) return
        }
        val pick = catch?.caught(values, learned.values.map { it.axis }.toSet()) ?: return
        learned = learned + (stick to pick)
        letGo = false
        val next = PadStick.entries.getOrNull(stick.ordinal + 1)
        if (next != null) {
            learning = Learning.Stick(next)
            return
        }
        learning = null
        keep(learned.entries.fold(setup ?: return) { so, (which, axis) -> so.with(which, axis) })
        refresh()
    }

    private fun keep(next: PadSetup) {
        setup = next
        pad?.let { prefs.edit().putString(it.key, next.write()).apply() }
    }

    private fun refresh() {
        val pad = pad ?: return
        axes = if (learning is Learning.Stick) Axes.center() else setup?.read(pad, values, held) ?: Axes.center()
    }

    private companion object {
        const val REMOTE_KEY = "remote_work"
        const val BITS_KEY = "remote_bits"

        fun readBits(text: String?): Map<Int, Int> = text.orEmpty().split(",").mapNotNull { part ->
            val (bit, code) = part.split("=").map { it.toIntOrNull() }.takeIf { it.size == 2 } ?: return@mapNotNull null
            if (bit == null || code == null) null else bit to code
        }.toMap()

        /** This close to where it rested, a stick counts as let go. */
        const val BACK = 0.3f
    }
}

/**
 * What the pilot can send to help others. It names the controller and the phone's model, and nothing about
 * the pilot.
 */
fun controllerReport(desk: ControllerDesk, app: String, phone: String, android: String): String = buildString {
    val pad = desk.pad
    val remote = desk.remote
    val test = desk.tally
    appendLine("Yard $app controller test")
    appendLine("Controller: " + when {
        remote != null -> "${remote.name} (%04x:%04x), USB cable".format(remote.vendor, remote.product)
        pad != null -> "${pad.name} (${pad.code})"
        else -> "none"
    })
    appendLine("Phone: $phone, Android $android")
    if (remote != null || pad == null) appendLine("Cable: " + desk.cable.ifEmpty { "the phone sees nothing on it" })
    appendLine("Sticks: " + if (test.sticksWork) "all eight directions work" else "not all directions reached the end")
    appendLine(test.directions.joinToString(", ") { (name, reach) -> "$name ${percent(reach)}" })
    appendLine("Camera tilt: up ${percent(test.tiltUp)}, down ${percent(test.tiltDown)}")
    appendLine("Buttons: " + (test.pressed.sorted().joinToString(", ") { "${buttonName(it, KnownPads.isPlayStation(pad))} ($it)" }.ifEmpty { "none pressed" }))
    if (desk.bitsSeen.isNotEmpty()) appendLine("Remote's button bits: ${desk.bitsSeen}")
    if (remote == null && pad != null) {
        appendLine("Axes: " + pad.axes.joinToString(", ") { "${it.id} from ${it.min} to ${it.max}" })
        desk.setup?.let { appendLine("Setup: ${it.write()}") }
    }
    append(if (desk.isChanged) "The setup was changed by hand." else "Standard setup.")
}

private fun percent(part: Float) = "${(part * 100f).roundToInt()}%"
