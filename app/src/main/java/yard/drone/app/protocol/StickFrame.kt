package yard.drone.app.protocol

import yard.drone.app.sim.SpeedMode

/**
 * Five stick axes after the default byte map.
 * Left Y is up/down. Left X rotates. Right Y is forward/back. Right X is sideways.
 * Positive is up, right, or forward.
 */
data class Axes(
    val leftX: Float,
    val leftY: Float,
    val rightX: Float,
    val rightY: Float,
    val wheel: Float,
) {
    companion object {
        fun center() = Axes(0f, 0f, 0f, 0f, 0f)
    }
}

object StickFrame {
    private const val CENTER = 1024
    private const val SPAN = 660f
    private const val MODE_SPORT = 0x00
    private const val MODE_NORMAL = 0x10
    private const val MODE_CINE = 0x20
    private const val MODE_BITS = 0x30 shl 8

    /** Byte 29. The public RC reader names these "fn", "photo_video" and "shutter". */
    private const val FUNCTION = 0x02
    private const val CAMERA_MODE = 0x04
    const val SHUTTER = 0x60
    private const val RETURN_HOME = 0x80

    /** These rest at zero on every remote. */
    const val NAMED_BUTTONS = FUNCTION or CAMERA_MODE or SHUTTER or RETURN_HOME

    /**
     * Default map from the public reader: right horizontal at 13, right vertical at 16,
     * left vertical at 19, left horizontal at 22, wheel at 25. Those labels disagreed
     * with themselves, so this is a starting guess, not a measured stick.
     */
    fun parse(frame: ByteArray): Axes? {
        if (frame.size != 38) return null
        return Axes(
            rightX = norm(u16(frame, 13)),
            rightY = norm(u16(frame, 16)),
            leftY = norm(u16(frame, 19)),
            leftX = norm(u16(frame, 22)),
            wheel = norm(u16(frame, 25)),
        )
    }

    /** Big-endian word at bytes 28-29 of a 58-byte button reply, when one arrives. */
    fun buttonWord(frame: ByteArray): Int? {
        if (frame.size != 58) return null
        return ((frame[28].toInt() and 0xFF) shl 8) or (frame[29].toInt() and 0xFF)
    }

    /**
     * Flight-mode switch is byte 28 of the button reply, not a stick channel.
     * 0x00 Sport, 0x10 Normal, 0x20 Cine. Any other value leaves the mode alone.
     */
    fun flightMode(frame: ByteArray): SpeedMode? {
        if (buttonReplyWord(frame) == null) return null
        return when (frame[28].toInt() and 0xFF) {
            MODE_SPORT -> SpeedMode.SPORT
            MODE_NORMAL -> SpeedMode.NORMAL
            MODE_CINE -> SpeedMode.CINE
            else -> null
        }
    }

    /**
     * The two button bytes without the mode switch, or null when this frame is not a button reply.
     * Return and pause is bit 0x80, and the shutter reportedly 0x60. The others have no names yet.
     */
    fun buttons(frame: ByteArray): Int? = buttonReplyWord(frame)?.and(MODE_BITS.inv())

    private fun buttonReplyWord(frame: ByteArray): Int? {
        if (frame.size != 58) return null
        if ((frame[10].toInt() and 0xFF) != Duml.BUTTON_POLL) return null
        return buttonWord(frame)
    }

    fun reply(rightX: Int, rightY: Int, leftY: Int, leftX: Int, wheel: Int): ByteArray {
        val payload = ByteArray(25)
        fun put(frameOffset: Int, value: Int) {
            val index = frameOffset - 11
            payload[index] = (value and 0xFF).toByte()
            payload[index + 1] = ((value ushr 8) and 0xFF).toByte()
        }
        put(13, rightX)
        put(16, rightY)
        put(19, leftY)
        put(22, leftX)
        put(25, wheel)
        return Duml.encode(0x06, 0x0A, Duml.CMD_TYPE, Duml.CMD_SET, Duml.STICK_POLL, payload, sequence = 1)
    }

    private fun u16(frame: ByteArray, offset: Int): Int {
        return (frame[offset].toInt() and 0xFF) or ((frame[offset + 1].toInt() and 0xFF) shl 8)
    }

    private fun norm(raw: Int): Float {
        return ((raw - CENTER) / SPAN).coerceIn(-1f, 1f)
    }
}
