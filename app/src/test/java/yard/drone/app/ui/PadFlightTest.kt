package yard.drone.app.ui

import android.app.Application
import android.content.SharedPreferences
import android.view.KeyEvent
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import yard.drone.app.input.Pad
import yard.drone.app.input.PadAxis
import yard.drone.app.protocol.Axes
import yard.drone.app.sim.SpeedMode
import yard.drone.app.usb.LinkPhase

/** A whole flight with nothing but a gamepad. */
class PadFlightTest {
    private val pad = Pad("Xbox Wireless Controller", 0x045E, 0x0B13, listOf(
        MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ,
    ).map { PadAxis(it, -1f, 1f, 0.05f) } + listOf(MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_RTRIGGER).map { PadAxis(it, 0f, 1f, 0f) })
    private val rest = pad.axes.associate { it.id to 0f }
    private var now = 1_000L
    private val saved = mutableMapOf<String, Any?>()
    private val phone = object : Application() {
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = FlightSettingsTest.MapPrefs(saved)
    }
    private val model = YardViewModel(phone).also { it.openFlight(); it.onPad(pad) }

    private fun run(seconds: Double) = repeat((seconds / 0.05).toInt()) { now += 50L; model.frame(0.05f, now) }
    private fun push(axis: Int, value: Float) = assertTrue(model.onPadMove(rest + (axis to value)))
    private fun press(code: Int): Boolean = model.onPadKey(code, true).also { model.onPadKey(code, false) }

    private fun takeOff() {
        press(KeyEvent.KEYCODE_BUTTON_A)
        run(5.0)
        assertEquals(Stage.FLYING, model.stage)
        push(MotionEvent.AXIS_Y, -1f)
        run(4.0)
        push(MotionEvent.AXIS_Y, 0f)
        run(2.0)
    }

    @Test
    fun reconnectIsOnlyThereForAPilotWhoseRemoteIsMissing() {
        model.onPad(null)
        assertFalse("nobody has had a remote here", model.missesRemote)
        model.onLink(LinkPhase.Connected, Axes.center(), now)
        assertFalse(model.missesRemote)
        model.onLink(LinkPhase.NoDevice, Axes.center(), 0L)
        assertTrue(model.missesRemote)
        model.onReconnect()
        assertTrue(model.notice!!.contains("Your phone sees no remote"))
        model.onLink(LinkPhase.Connected, Axes.center(), now)
        assertNull(model.notice)
        model.onLink(LinkPhase.NoDevice, Axes.center(), 0L)
        model.onPad(pad)
        assertFalse("a gamepad flies instead", model.missesRemote)
        model.onHidden()
        assertTrue("and the next start still knows", YardViewModel(phone).missesRemote)
    }

    @Test
    fun theSpeedTestHoldsTheFlightStill() {
        takeOff()
        model.openSidebar()
        model.startSpeedTest()
        val before = model.aircraft
        press(KeyEvent.KEYCODE_BUTTON_A)
        model.onPadMove(rest + (MotionEvent.AXIS_RZ to -1f))
        run(2.0)
        assertEquals(before, model.aircraft)
        repeat(8_000) { model.onTestPicture(16.7f, null) }
        assertEquals(SpeedRun.ROUNDS.size, model.speedResults!!.size)
        model.closeSpeedTest()
        assertTrue("the flight still waits", model.paused && model.sidebarOpen)
    }

    @Test
    fun theSticksFlyAllFourWays() {
        takeOff()
        assertTrue("it climbed to ${model.aircraft.y}", model.aircraft.y > 5f)
        val start = model.aircraft
        push(MotionEvent.AXIS_RZ, -1f)
        run(1.5)
        push(MotionEvent.AXIS_RZ, 0f)
        run(2.0)
        val north = model.aircraft
        assertTrue("forward is away from the pilot", north.z > start.z + 3f)
        push(MotionEvent.AXIS_Z, 1f)
        run(1.5)
        push(MotionEvent.AXIS_Z, 0f)
        run(2.0)
        val east = model.aircraft
        assertTrue("right is right", east.x > north.x + 3f)
        push(MotionEvent.AXIS_X, 1f)
        run(1.0)
        push(MotionEvent.AXIS_X, 0f)
        run(1.0)
        assertTrue("and turns right", model.aircraft.yawDeg in 10f..170f)
        push(MotionEvent.AXIS_LTRIGGER, 1f)
        run(1.0)
        assertTrue("the trigger tilts the camera", model.aircraft.gimbalDeg < -5f)
    }

    @Test
    fun theScreenSticksFlyWhileThePadRests() {
        takeOff()
        assertFalse("the buttons on the screen stay awake", model.remoteDriving)
        val before = model.aircraft.x
        model.onTouch(Axes.center().copy(rightX = 1f))
        run(1.5)
        assertTrue(model.aircraft.x > before + 3f)
    }

    @Test
    fun buttonsDoTheirJobs() {
        takeOff()
        press(KeyEvent.KEYCODE_BUTTON_R1)
        assertEquals(1, model.photosAsked)
        press(KeyEvent.KEYCODE_BUTTON_L1)
        press(KeyEvent.KEYCODE_BUTTON_R1)
        assertTrue(model.filming)
        press(KeyEvent.KEYCODE_BUTTON_R1)
        assertFalse(model.filming)
        press(KeyEvent.KEYCODE_BUTTON_X)
        assertEquals(2f, model.zoomTo, 0f)
        press(KeyEvent.KEYCODE_BUTTON_Y)
        assertEquals(ViewFrom.BEHIND, model.viewFrom)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(SpeedMode.SPORT, model.mode)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(SpeedMode.SPORT, model.mode)
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertTrue(model.returnHome)
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertFalse(model.returnHome)
    }

    @Test
    fun theMenuButtonOpensAndClosesAndLeavesTheRestToAndroid() {
        takeOff()
        press(KeyEvent.KEYCODE_BUTTON_START)
        assertTrue(model.homeMenu)
        assertFalse("A picks in the menu", press(KeyEvent.KEYCODE_BUTTON_A))
        assertFalse("and the cross moves in it", press(KeyEvent.KEYCODE_DPAD_RIGHT))
        press(KeyEvent.KEYCODE_BUTTON_START)
        assertFalse(model.homeMenu)
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertTrue(model.mapOpen)
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertFalse(model.mapOpen)
    }

    @Test
    fun aPadThatDiesMidFlightLeavesAHoveringDrone() {
        takeOff()
        push(MotionEvent.AXIS_RZ, -1f)
        run(1.0)
        model.onPad(null)
        assertTrue(model.notice!!.contains("sticks on the screen"))
        run(4.0)
        val still = model.aircraft
        run(2.0)
        assertEquals(still.z, model.aircraft.z, 0.5f)
        assertNull(model.controller.pad)
    }

    @Test
    fun thePageTestsWithoutFlying() {
        takeOff()
        model.openController()
        val before = model.aircraft
        assertTrue("every button belongs to the test", press(KeyEvent.KEYCODE_BUTTON_START))
        push(MotionEvent.AXIS_RZ, -1f)
        run(2.0)
        assertEquals(before.z, model.aircraft.z, 0f)
        assertEquals(1f, model.controller.tally.forward, 0f)
        assertEquals(0f, model.controller.tally.back, 0f)
        assertFalse(model.homeMenu)
        push(MotionEvent.AXIS_RZ, 0f)
        model.closeController()
        assertFalse(model.paused)
    }
}
