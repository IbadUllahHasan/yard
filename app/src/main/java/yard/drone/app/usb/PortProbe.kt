package yard.drone.app.usb

import yard.drone.app.protocol.Axes
import yard.drone.app.protocol.Duml
import yard.drone.app.protocol.DumlStream
import yard.drone.app.protocol.StickFrame

interface BytePort {
    fun open()
    fun write(bytes: ByteArray)
    fun read(maxBytes: Int, timeoutMs: Int): ByteArray
    fun close()
}

data class ProbeHit(val port: BytePort, val axes: Axes)

/** What one serial channel did, for the report. */
class ChannelLog(val number: Int) {
    var trouble: String? = null
    var bytes = 0
    val frames = sortedMapOf<String, Int>()

    fun line(): String = "channel $number: " + listOfNotNull(
        trouble,
        "$bytes bytes",
        frames.entries.joinToString { "${it.key} x${it.value}" }.ifEmpty { "no messages" },
    ).joinToString(", ")
}

/**
 * Tries serial channels from first to last. Keeps the first one that returns
 * a CRC-valid 38-byte stick frame. Closes the others.
 * It asks again and again, because a remote that was just plugged in can miss the first question.
 */
object PortProbe {
    const val ROUNDS = 10

    fun choose(
        ports: List<BytePort>,
        rounds: Int = ROUNDS,
        readTimeoutMs: Int = 40,
        wanted: () -> Boolean = { true },
        logs: MutableList<ChannelLog> = mutableListOf(),
    ): ProbeHit? {
        for ((index, port) in ports.withIndex()) {
            val log = ChannelLog(index + 1).also(logs::add)
            try {
                port.open()
                val stream = DumlStream()
                for (round in 0 until rounds) {
                    if (!wanted()) break
                    if (round % 5 == 0) port.write(Duml.simulatorMode())
                    port.write(Duml.stickPoll())
                    for (read in 0 until 3) {
                        val chunk = port.read(512, readTimeoutMs)
                        log.bytes += chunk.size
                        for (frame in stream.push(chunk)) {
                            val name = "%02x/%02x of %d".format(frame[9], frame[10], frame.size)
                            log.frames[name] = (log.frames[name] ?: 0) + 1
                            val axes = StickFrame.parse(frame)
                            if (axes != null) return ProbeHit(port, axes)
                        }
                    }
                }
            } catch (e: Exception) {
                log.trouble = e.message ?: e.javaClass.simpleName
            }
            runCatching { port.close() }
            if (!wanted()) return null
        }
        return null
    }
}
