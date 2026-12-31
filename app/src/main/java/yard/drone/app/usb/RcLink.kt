package yard.drone.app.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.hoho.android.usbserial.driver.CdcAcmSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import yard.drone.app.input.RemoteId
import yard.drone.app.protocol.Axes
import yard.drone.app.protocol.Duml
import yard.drone.app.protocol.DumlStream
import yard.drone.app.protocol.PressEdge
import yard.drone.app.protocol.StickFrame
import yard.drone.app.sim.SpeedMode
import java.io.IOException
import kotlin.concurrent.thread

sealed interface LinkPhase {
    data object NoDevice : LinkPhase
    data object NeedsPermission : LinkPhase
    data object Probing : LinkPhase
    data object Waiting : LinkPhase
    data object Connected : LinkPhase
    data class Failed(val message: String) : LinkPhase
}

/**
 * The only type that talks to Android's USB manager.
 * It finds the remote by itself, opens the bottom-port serial channel and reports stick axes.
 */
class RcLink(
    private val context: Context,
    private val onUpdate: (LinkPhase, Axes, Long) -> Unit,
    private val onMode: (SpeedMode) -> Unit = {},
    private val onReturn: (Boolean) -> Unit = {},
    private val onFunction: () -> Unit = {},
    private val onCameraMode: () -> Unit = {},
    private val onRemote: (RemoteId) -> Unit = {},
    private val onButton: (Int) -> Unit = {},
    private val onCable: (String) -> Unit = {},
) {
    private val usb = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private val main = Handler(Looper.getMainLooper())
    private val actionPermission = "${context.packageName}.USB_PERMISSION"

    /** One time that the channel is open. A new one never shares anything with the one before. */
    private class Session(val key: String) {
        @Volatile
        var live = true
        var worker: Thread? = null
    }

    private var session: Session? = null
    private var visible = false

    /** The reason stays on the screen while Yard tries again, instead of blinking. */
    private var complained = false
    private var inTop = false
    private val auto = AutoConnect()

    /** What the last search on the remote's channels brought, for the report. */
    @Volatile
    private var channels = emptyList<ChannelLog>()
    private val functionEdge = PressEdge()
    private val cameraEdge = PressEdge()

    private val looking = object : Runnable {
        override fun run() {
            look()
            main.postDelayed(this, AutoConnect.LOOK_MS)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                actionPermission -> if (visible) look()
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    stop()
                    publish(LinkPhase.NoDevice, Axes.center(), 0L)
                }
            }
        }
    }

    fun start() {
        val filter = IntentFilter().apply {
            addAction(actionPermission)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
        }
    }

    /** Yard is on the screen, so it looks for the remote until it has it. */
    fun show() {
        visible = true
        auto.shown()
        complained = false
        main.removeCallbacks(looking)
        if (!canHost()) return connect()
        // At once, and with an answer either way, because the cable may have moved while Yard was away.
        look(asked = true)
        main.postDelayed(looking, AutoConnect.LOOK_MS)
    }

    /** Lets go of the remote, so another app can have it. */
    fun hide() {
        visible = false
        main.removeCallbacks(looking)
        if (session == null) return
        stop()
        publish(LinkPhase.Probing, Axes.center(), 0L)
    }

    fun disconnect() {
        auto.stop()
        stop()
        publish(LinkPhase.NoDevice, Axes.center(), 0L)
    }

    private fun stop() {
        val old = session ?: return
        session = null
        old.live = false
        old.worker?.join(500)
    }

    fun destroy() {
        main.removeCallbacks(looking)
        stop()
        runCatching { context.unregisterReceiver(receiver) }
    }

    /** The pilot asked for it, by a tap or by plugging the remote in. */
    fun connect() {
        if (!canHost()) {
            publish(LinkPhase.Failed("This phone cannot be the USB host."), Axes.center(), 0L)
            return
        }
        auto.pressed()
        complained = false
        look(asked = true)
    }

    private fun canHost() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)

    private fun look(asked: Boolean = false) {
        val raw = usb.deviceList.values.toList()
        val listed = raw.map { ConnectPlan.Device(it.vendorId, it.productId, it.deviceName, hasSerial(it)) }
        val permitted = raw.filter { usb.hasPermission(it) }.map { it.deviceName }.toSet()
        val choice = ConnectPlan.decide(listed, permitted)
        onCable(cable(raw, permitted))
        if (choice == ConnectPlan.Choice.None) {
            // The top of the remote takes the lead on the cable, and then the phone cannot ask for the sticks.
            val top = !usb.accessoryList.isNullOrEmpty()
            if (top && (asked || !inTop)) publish(LinkPhase.Failed(TOP_PORT), Axes.center(), 0L)
            else if (!top && (asked || inTop)) publish(LinkPhase.NoDevice, Axes.center(), 0L)
            inTop = top
            complained = false
            channels = emptyList()
        } else {
            inTop = false
        }
        when (val step = auto.next(choice, session?.live == true, SystemClock.elapsedRealtime())) {
            AutoConnect.Step.Rest -> Unit
            is AutoConnect.Step.Ask -> {
                publish(LinkPhase.NeedsPermission, Axes.center(), 0L)
                usb.requestPermission(raw.first { it.deviceName == step.device.key }, permissionIntent())
            }
            is AutoConnect.Step.Open -> open(raw.first { it.deviceName == step.device.key })
        }
    }

    /** What the phone sees on its cable, without names or serial numbers. */
    private fun cable(devices: List<UsbDevice>, permitted: Set<String>): String {
        if (devices.isEmpty()) return if (usb.accessoryList.isNullOrEmpty()) "" else "the phone is the follower on this cable"
        return devices.joinToString("; ") { device ->
            val kinds = (0 until device.interfaceCount).joinToString("+") { "%02x".format(device.getInterface(it).interfaceClass) }
            "%04x:%04x with %s, %s".format(device.vendorId, device.productId, kinds, if (device.deviceName in permitted) "allowed" else "not allowed")
        } + channels.joinToString("") { "; " + it.line() }
    }

    private fun hasSerial(device: UsbDevice): Boolean = (0 until device.interfaceCount).any {
        val kind = device.getInterface(it).interfaceClass
        kind == UsbConstants.USB_CLASS_COMM || kind == UsbConstants.USB_CLASS_CDC_DATA
    }

    private fun permissionIntent(): PendingIntent {
        val intent = Intent(actionPermission).setPackage(context.packageName)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (ConnectPlan.mutablePermission(Build.VERSION.SDK_INT)) PendingIntent.FLAG_MUTABLE else 0)
        return PendingIntent.getBroadcast(context, 0, intent, flags)
    }

    private fun open(device: UsbDevice) {
        stop()
        val now = Session(device.deviceName)
        session = now
        val quiet = complained
        if (!quiet) publish(LinkPhase.Probing, Axes.center(), 0L)
        onRemote(RemoteId(device.productName?.trim().orEmpty().ifEmpty { "USB remote" }, device.vendorId, device.productId))
        now.worker = thread(name = "yard-usb", isDaemon = true) {
            val end = runCatching { talk(device, now, quiet) }.getOrElse { "The cable stopped sending." }
            main.post {
                // Only the link in use may speak. An older one has nothing to say any more.
                if (session !== now) return@post
                session = null
                now.live = false
                complained = true
                auto.failed(SystemClock.elapsedRealtime())
                onUpdate(LinkPhase.Failed(end), Axes.center(), 0L)
            }
        }
    }

    /** Runs until the link ends, and says why it did. */
    private fun talk(device: UsbDevice, now: Session, quiet: Boolean): String {
        val ports = CdcAcmSerialDriver(device).ports.map { UsbBytePort(it, usb, device) }
        if (!quiet) say(now, LinkPhase.Waiting)
        val logs = mutableListOf<ChannelLog>()
        val hit = PortProbe.choose(ports, wanted = { now.live }, logs = logs)
        channels = logs
        if (hit == null) return NO_STICKS
        try {
            val at = System.currentTimeMillis()
            say(now, LinkPhase.Connected, hit.axes, at)
            return readLoop(hit.port, at, now)
        } finally {
            runCatching { hit.port.close() }
        }
    }

    private fun readLoop(port: BytePort, firstAt: Long, session: Session): String {
        val stream = DumlStream()
        val extras = ExtraButtons()
        var lastFrame = firstAt
        var lastSim = firstAt
        while (session.live) {
            val now = System.currentTimeMillis()
            if (now - lastFrame > QUIET_MS) return "The remote went quiet. Trying again."
            if (now - lastFrame > 1000L && now - lastSim >= 1000L) {
                port.write(Duml.simulatorMode())
                lastSim = now
            }
            port.write(Duml.stickPoll())
            port.write(Duml.buttonPoll())
            // Read the stick reply and the button reply before the next
            // poll. One short read used to return the 38-byte sticks and
            // the next poll then discarded the 58-byte mode reply.
            for (attempt in 0 until 6) {
                val chunk = port.read(512, if (attempt == 0) 30 else 15)
                if (chunk.isEmpty() || !session.live) break
                for (frame in stream.push(chunk)) {
                    StickFrame.flightMode(frame)?.let(::publishMode)
                    StickFrame.returningHome(frame)?.let(::publishReturn)
                    StickFrame.functionDown(frame)?.let { held ->
                        if (functionEdge.rising(held)) publishFunction()
                    }
                    StickFrame.cameraModeDown(frame)?.let { held ->
                        if (cameraEdge.rising(held)) publishCameraMode()
                    }
                    StickFrame.extraBits(frame)?.let { word ->
                        for (button in extras.pressed(word)) main.post { onButton(button) }
                    }
                    val axes = StickFrame.parse(frame) ?: continue
                    lastFrame = System.currentTimeMillis()
                    say(session, LinkPhase.Connected, axes, lastFrame)
                }
            }
        }
        return "Disconnected."
    }

    private fun say(from: Session, phase: LinkPhase, axes: Axes = Axes.center(), atMs: Long = 0L) {
        main.post { if (session === from) onUpdate(phase, axes, atMs) }
    }

    private fun publish(phase: LinkPhase, axes: Axes, atMs: Long) {
        main.post { onUpdate(phase, axes, atMs) }
    }

    private fun publishMode(mode: SpeedMode) {
        main.post { onMode(mode) }
    }

    private fun publishReturn(returning: Boolean) {
        main.post { onReturn(returning) }
    }

    private fun publishFunction() {
        main.post { onFunction() }
    }

    private fun publishCameraMode() {
        main.post { onCameraMode() }
    }

    private companion object {
        /** A remote that was switched off can stay on the cable without a word. */
        const val QUIET_MS = 3_000L
        const val TOP_PORT = "The cable is in the top of the remote. Use the port at the bottom."
        const val NO_STICKS = "No stick messages. Leave the clamp cable unplugged and use the bottom port."
    }
}

/** Closing a channel closes its connection too, so every channel needs its own. */
private class UsbBytePort(
    private val port: UsbSerialPort,
    private val usb: UsbManager,
    private val device: UsbDevice,
) : BytePort {
    override fun open() {
        port.open(usb.openDevice(device) ?: throw IOException("the phone did not open the remote"))
        try {
            port.setParameters(115200, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
        } catch (_: Exception) {
            // Some controllers ignore the baud-rate request and still stream.
        }
        try {
            port.setDTR(true)
        } catch (_: Exception) {
        }
    }

    override fun write(bytes: ByteArray) {
        port.write(bytes, 50)
    }

    override fun read(maxBytes: Int, timeoutMs: Int): ByteArray {
        val buffer = ByteArray(maxBytes)
        val count = try {
            port.read(buffer, timeoutMs)
        } catch (_: IOException) {
            0
        }
        return if (count > 0) buffer.copyOf(count) else ByteArray(0)
    }

    override fun close() {
        runCatching { port.close() }
    }
}
