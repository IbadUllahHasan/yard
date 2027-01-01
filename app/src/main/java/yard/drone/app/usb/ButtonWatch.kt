package yard.drone.app.usb

import yard.drone.app.input.REMOTE_BUTTONS
import yard.drone.app.input.RemoteButton
import yard.drone.app.protocol.StickFrame

/** A button of the remote that went down or came up. [bits] are what it changed in the button word. */
data class ButtonChange(val code: Int, val down: Boolean, val bits: Int)

/**
 * Turns the remote's button word, which it sends many times a second, into presses and releases.
 * [names] says which button a bit is, where the pilot has shown that in the lesson.
 */
class ButtonWatch(private val names: () -> Map<Int, Int> = { emptyMap() }) {
    /** How the bits rest that nobody has written down. They are what the first word holds. */
    private var rest: Int? = null
    private var held = emptyMap<Int, Int>()

    /** Whether the return button has spoken with the bit that is written down for it. */
    private var returnSpoke = false

    fun read(word: Int): List<ButtonChange> {
        val first = rest == null
        val still = rest ?: (word and StickFrame.NAMED_BUTTONS.inv()).also { rest = it }
        if (word and StickFrame.RETURN_HOME != 0) returnSpoke = true
        val now = buttons(word and still.inv())
        val before = held
        held = now
        // What is already down when Yard meets the remote is not a press.
        if (first) return emptyList()
        return (before - now.keys).map { (code, bits) -> ButtonChange(code, false, bits) } +
            (now - before.keys).map { (code, bits) -> ButtonChange(code, true, bits) }
    }

    /** Each button that is down, and its bits. */
    private fun buttons(word: Int): Map<Int, Int> {
        val out = LinkedHashMap<Int, Int>()
        val shown = names()
        for (bit in 0 until 16) {
            val mask = 1 shl bit
            if (word and mask == 0) continue
            val code = shown[bit] ?: codeOf(bit, mask) ?: continue
            out[code] = (out[code] ?: 0) or mask
        }
        return out
    }

    /**
     * The written names come from an RC-N3. On an RC-N1 the other buttons speak the same way, but the return
     * button has a bit of its own. So a bit without a name is that button, unless it has already spoken.
     */
    private fun codeOf(bit: Int, mask: Int): Int? = when {
        mask and StickFrame.SHUTTER != 0 -> RemoteButton.SHUTTER
        mask and StickFrame.NAMED_BUTTONS != 0 -> REMOTE_BUTTONS + bit
        returnSpoke -> null
        else -> RemoteButton.PAUSE
    }
}
