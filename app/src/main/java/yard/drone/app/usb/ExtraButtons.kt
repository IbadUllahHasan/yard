package yard.drone.app.usb

import yard.drone.app.input.REMOTE_BUTTONS

/** Turns the remote's button word into presses. What the first word holds is how the remote rests. */
class ExtraButtons {
    private var last: Int? = null

    fun pressed(word: Int): List<Int> {
        val before = last ?: word
        last = word
        val fresh = word and before.inv()
        return (0 until 16).filter { fresh and (1 shl it) != 0 }.map { REMOTE_BUTTONS + it }
    }
}
