package yard.drone.app.usb

import yard.drone.app.input.REMOTE_BUTTONS
import yard.drone.app.input.RemoteButton
import yard.drone.app.protocol.StickFrame

/** A button of the remote that went down or came up. */
data class ButtonChange(val code: Int, val down: Boolean)

/** Turns the remote's button word, which it sends many times a second, into presses and releases. */
class ButtonWatch {
    /** How the bits rest that nobody has written down. They are what the first word holds. */
    private var rest: Int? = null
    private var held = emptySet<Int>()

    fun read(word: Int): List<ButtonChange> {
        val first = rest == null
        val still = rest ?: (word and StickFrame.NAMED_BUTTONS.inv()).also { rest = it }
        val now = codes(word and still.inv())
        val before = held
        held = now
        // What is already down when Yard meets the remote is not a press.
        if (first) return emptyList()
        return (before - now).map { ButtonChange(it, false) } + (now - before).map { ButtonChange(it, true) }
    }

    private fun codes(word: Int): Set<Int> = (0 until 16).filter { word and (1 shl it) != 0 }
        .map { if (1 shl it and StickFrame.SHUTTER != 0) RemoteButton.SHUTTER else REMOTE_BUTTONS + it }.toSet()
}
