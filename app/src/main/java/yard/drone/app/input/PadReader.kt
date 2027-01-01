package yard.drone.app.input

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent

/**
 * The only type that talks to Android about gamepads, on Bluetooth or on a cable.
 * Android already knows how to read them, so Yard needs no permission for it.
 */
class PadReader(
    context: Context,
    private val onPad: (Pad?) -> Unit,
    private val onMove: (Map<Int, Float>) -> Boolean,
    private val onKey: (code: Int, down: Boolean) -> Boolean,
    /** A side of the cross that Yard did not take, so it moves through the menus. */
    private val onSide: (code: Int) -> Unit,
) : InputManager.InputDeviceListener {
    private val input = context.getSystemService(Context.INPUT_SERVICE) as InputManager
    private var device = NONE
    private var pad: Pad? = null

    /** The cross on the left often comes as two axes. Yard treats its four sides as buttons. */
    private var cross = emptySet<Int>()
    private val taken = mutableSetOf<Int>()

    fun start() {
        input.registerInputDeviceListener(this, Handler(Looper.getMainLooper()))
        look()
    }

    fun stop() {
        input.unregisterInputDeviceListener(this)
    }

    override fun onInputDeviceAdded(id: Int) = look()

    override fun onInputDeviceChanged(id: Int) {
        if (id == device) device = NONE
        look()
    }

    override fun onInputDeviceRemoved(id: Int) {
        if (id != device) return
        device = NONE
        look()
    }

    /** Keeps the controller in use. Without one, takes the first that is there. */
    private fun look() {
        if (device != NONE) return
        val found = input.inputDeviceIds.firstOrNull { InputDevice.getDevice(it)?.let(::isPad) == true }
        if (found != null) return use(found)
        pad = null
        cross = emptySet()
        taken.clear()
        onPad(null)
    }

    private fun use(id: Int) {
        val found = InputDevice.getDevice(id) ?: return
        device = id
        cross = emptySet()
        taken.clear()
        val next = Pad(
            name = found.name.orEmpty().ifBlank { "Controller" },
            vendor = found.vendorId,
            product = found.productId,
            axes = found.motionRanges
                .filter { it.source and InputDevice.SOURCE_CLASS_JOYSTICK != 0 }
                .distinctBy { it.axis }
                .map { PadAxis(it.axis, it.min, it.max, it.flat) },
        )
        pad = next
        onPad(next)
    }

    /** Whether Yard took it. What is left over moves through the menus. */
    fun move(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.actionMasked != MotionEvent.ACTION_MOVE) return false
        // Whichever controller is touched is the one that flies.
        if (event.deviceId != device) use(event.deviceId)
        val pad = pad ?: return false
        val took = onMove(pad.axes.associate { it.id to event.getAxisValue(it.id) })
        // A slow phone hands over several moments at once. A quick tap may be over by the last of them.
        var usesCross = cross.isNotEmpty()
        for (past in 0 until event.historySize) {
            usesCross = cross(event.getHistoricalAxisValue(MotionEvent.AXIS_HAT_X, past), event.getHistoricalAxisValue(MotionEvent.AXIS_HAT_Y, past)) || usesCross
        }
        usesCross = cross(event.getAxisValue(MotionEvent.AXIS_HAT_X), event.getAxisValue(MotionEvent.AXIS_HAT_Y)) || usesCross
        // Android would move the selection by the cross once more. What is left for it is the left stick.
        return took || usesCross
    }

    /** True while a side is down. */
    private fun cross(x: Float, y: Float): Boolean {
        val now = sides(x, y)
        val before = cross
        cross = now
        (before - now).forEach { onKey(it, false) }
        for (side in now - before) if (!onKey(side, true)) onSide(side)
        return now.isNotEmpty()
    }

    fun key(event: KeyEvent): Boolean {
        val code = event.keyCode
        val side = code in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT
        if (!KeyEvent.isGamepadButton(code) && !(side && event.isFromSource(InputDevice.SOURCE_GAMEPAD))) return false
        if (event.deviceId != device && InputDevice.getDevice(event.deviceId)?.let(::isPad) == true) use(event.deviceId)
        if (event.action == KeyEvent.ACTION_UP) {
            onKey(code, false)
            return taken.remove(code)
        }
        if (event.repeatCount > 0) return code in taken
        val took = onKey(code, true)
        if (took) taken += code
        return took
    }

    private fun sides(x: Float, y: Float): Set<Int> = buildSet {
        if (x < -HALF) add(KeyEvent.KEYCODE_DPAD_LEFT)
        if (x > HALF) add(KeyEvent.KEYCODE_DPAD_RIGHT)
        if (y < -HALF) add(KeyEvent.KEYCODE_DPAD_UP)
        if (y > HALF) add(KeyEvent.KEYCODE_DPAD_DOWN)
    }

    /** A real one with a stick. Remotes for televisions and some phones' own buttons are not. */
    private fun isPad(device: InputDevice): Boolean = !device.isVirtual &&
        device.supportsSource(InputDevice.SOURCE_JOYSTICK) &&
        device.getMotionRange(MotionEvent.AXIS_X, InputDevice.SOURCE_JOYSTICK) != null &&
        device.getMotionRange(MotionEvent.AXIS_Y, InputDevice.SOURCE_JOYSTICK) != null

    private companion object {
        const val NONE = -1
        const val HALF = 0.5f
    }
}
