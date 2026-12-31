package yard.drone.app.usb

import yard.drone.app.protocol.StickFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkTest {
    @Test
    fun deviceListPrefersVendor2ca3AndAsksUntilPermitted() {
        val other = ConnectPlan.Device(0x1234, 1, "other")
        val remote = ConnectPlan.Device(0x2CA3, 9, "remote")
        val ask = ConnectPlan.decide(listOf(other, remote), emptySet())
        assertTrue(ask is ConnectPlan.Choice.Ask)
        assertEquals("remote", (ask as ConnectPlan.Choice.Ask).device.key)
        val ready = ConnectPlan.decide(listOf(other, remote), setOf("remote"))
        assertTrue(ready is ConnectPlan.Choice.Ready)
        assertEquals(ConnectPlan.Choice.None, ConnectPlan.decide(emptyList(), emptySet()))
    }

    @Test
    fun permissionIntentIsMutableFromAndroid12() {
        assertFalse(ConnectPlan.mutablePermission(30))
        assertTrue(ConnectPlan.mutablePermission(31))
    }

    @Test
    fun probeKeepsTheChannelThatReturnsACenterStickFrame() {
        val frame = StickFrame.reply(1024, 1024, 1024, 1024, 1024)
        val silent = ScriptedPort(emptyList())
        val live = ScriptedPort(listOf(frame.copyOfRange(0, 12), frame.copyOfRange(12, frame.size)))
        val hit = PortProbe.choose(listOf(silent, live))
        assertNotNull(hit)
        assertEquals(0f, hit!!.axes.leftX, 0.001f)
        assertEquals(0f, hit.axes.rightY, 0.001f)
        assertTrue(silent.closed)
        assertFalse(live.closed)
        assertTrue(live.written.isNotEmpty())
    }

    @Test
    fun aRemoteThatMissesTheFirstQuestionsIsAskedAgain() {
        val frame = StickFrame.reply(1024, 1024, 1024, 1024, 1024)
        val late = ScriptedPort(List(20) { byteArrayOf() } + listOf(frame))
        assertNotNull(PortProbe.choose(listOf(late)))
        assertTrue(late.written.size > 5)
    }

    /** Closing a channel used to close the connection that the next one was given. */
    @Test
    fun aChannelThatFailsDoesNotTakeTheNextOneWithIt() {
        val frame = StickFrame.reply(1024, 1024, 1024, 1024, 1024)
        val broken = ScriptedPort(emptyList(), trouble = "Could not claim control interface")
        val logs = mutableListOf<ChannelLog>()
        assertNotNull(PortProbe.choose(listOf(broken, ScriptedPort(listOf(frame))), logs = logs))
        assertEquals("channel 1: Could not claim control interface, 0 bytes, no messages", logs[0].line())
        assertEquals("channel 2: 38 bytes, 06/01 of 38 x1", logs[1].line())
    }

    @Test
    fun theSearchEndsWhenNobodyWantsItAnyMore() {
        val port = ScriptedPort(emptyList())
        assertNull(PortProbe.choose(listOf(port, ScriptedPort(emptyList())), wanted = { false }))
        assertTrue(port.written.isEmpty())
        assertTrue(port.closed)
    }
}

private class ScriptedPort(private val chunks: List<ByteArray>, private val trouble: String? = null) : BytePort {
    val written = mutableListOf<ByteArray>()
    var closed = false
    private var index = 0

    override fun open() {
        trouble?.let { throw java.io.IOException(it) }
    }

    override fun write(bytes: ByteArray) {
        written += bytes.copyOf()
    }

    override fun read(maxBytes: Int, timeoutMs: Int): ByteArray {
        if (index >= chunks.size) return ByteArray(0)
        return chunks[index++]
    }

    override fun close() {
        closed = true
    }
}
