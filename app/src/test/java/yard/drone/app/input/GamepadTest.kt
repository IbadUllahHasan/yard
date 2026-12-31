package yard.drone.app.input

import android.view.KeyEvent
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import yard.drone.app.protocol.Axes
import yard.drone.app.protocol.Duml
import yard.drone.app.protocol.StickFrame
import yard.drone.app.ui.FlightSettingsTest
import yard.drone.app.usb.ConnectPlan
import yard.drone.app.usb.ExtraButtons

internal fun stick(id: Int) = PadAxis(id, -1f, 1f, 0.05f)
internal fun trigger(id: Int) = PadAxis(id, 0f, 1f, 0f)

/** As Android describes an Xbox pad. */
internal val xbox = Pad(
    "Xbox Wireless Controller", 0x045E, 0x0B13,
    listOf(
        stick(MotionEvent.AXIS_X), stick(MotionEvent.AXIS_Y), stick(MotionEvent.AXIS_Z), stick(MotionEvent.AXIS_RZ),
        trigger(MotionEvent.AXIS_LTRIGGER), trigger(MotionEvent.AXIS_RTRIGGER), stick(MotionEvent.AXIS_HAT_X), stick(MotionEvent.AXIS_HAT_Y),
    ),
)

class GamepadTest {
    private val store = mutableMapOf<String, Any?>()
    private val desk = ControllerDesk(FlightSettingsTest.MapPrefs(store))
    private val rest = xbox.axes.associate { it.id to 0f }

    @Test
    fun theStandardSetupFliesLikeADjiRemote() {
        desk.plug(xbox)
        fun with(axis: Int, value: Float): Axes {
            desk.move(rest + (axis to value))
            return desk.axes
        }
        assertEquals(Axes(0f, 1f, 0f, 0f, 0f), with(MotionEvent.AXIS_Y, -1f))
        assertEquals(Axes(1f, 0f, 0f, 0f, 0f), with(MotionEvent.AXIS_X, 1f))
        assertEquals(Axes(0f, 0f, 1f, 0f, 0f), with(MotionEvent.AXIS_Z, 1f))
        assertEquals(Axes(0f, 0f, 0f, 1f, 0f), with(MotionEvent.AXIS_RZ, -1f))
        assertEquals(Axes(0f, 0f, 0f, 0f, 1f), with(MotionEvent.AXIS_RTRIGGER, 1f))
        assertEquals(Axes(0f, 0f, 0f, 0f, -1f), with(MotionEvent.AXIS_LTRIGGER, 1f))
    }

    @Test
    fun aWornStickRestsAtExactlyZero() {
        desk.plug(xbox)
        for (value in listOf(0f, -0f, 0.05f, -0.05f)) {
            desk.move(rest.mapValues { (id, _) -> if (xbox.axis(id)!!.isTrigger) 0f else value })
            assertEquals(Axes.center(), desk.axes)
        }
        // Past the dead middle it starts from nothing, not with a jump.
        desk.move(rest + (MotionEvent.AXIS_X to 0.08f))
        assertTrue(desk.axes.leftX > 0f && desk.axes.leftX < 0.05f)
    }

    @Test
    fun aPadWithTriggersOnZKeepsItsRightStick() {
        val old = Pad("Old pad", 1, 2, listOf(
            stick(MotionEvent.AXIS_X), stick(MotionEvent.AXIS_Y), stick(MotionEvent.AXIS_RX), stick(MotionEvent.AXIS_RY),
            trigger(MotionEvent.AXIS_Z), trigger(MotionEvent.AXIS_RZ),
        ))
        desk.plug(old)
        desk.move(mapOf(MotionEvent.AXIS_RX to -1f, MotionEvent.AXIS_RY to -1f, MotionEvent.AXIS_RZ to 1f))
        assertEquals(Axes(0f, 0f, -1f, 1f, 1f), desk.axes)
    }

    @Test
    fun aLearnedButtonMovesItsJobAndIsRemembered() {
        desk.plug(xbox)
        assertEquals(PadJob.PHOTO, desk.press(KeyEvent.KEYCODE_BUTTON_R1))
        desk.learnButton(PadJob.PHOTO)
        assertNull("the press that teaches must not also do it", desk.press(KeyEvent.KEYCODE_BUTTON_Y))
        assertEquals(PadJob.PHOTO, desk.press(KeyEvent.KEYCODE_BUTTON_Y))
        assertNull(desk.press(KeyEvent.KEYCODE_BUTTON_R1))
        assertNull(desk.buttonOf(PadJob.VIEW))
        assertTrue(desk.isChanged)

        val later = ControllerDesk(FlightSettingsTest.MapPrefs(store))
        later.plug(xbox)
        assertEquals(PadJob.PHOTO, later.press(KeyEvent.KEYCODE_BUTTON_Y))
        later.forget()
        assertEquals(PadJob.VIEW, later.press(KeyEvent.KEYCODE_BUTTON_Y))
        assertFalse(later.isChanged)
    }

    @Test
    fun theSticksCanBeSwappedByPushingThem() {
        desk.plug(xbox)
        desk.move(rest)
        desk.learnSticks()
        // The right stick climbs and turns, and this one counts up as positive.
        for ((axis, value) in listOf(MotionEvent.AXIS_RZ to 1f, MotionEvent.AXIS_Z to 1f, MotionEvent.AXIS_Y to -1f, MotionEvent.AXIS_X to 1f)) {
            assertTrue(desk.learning is Learning.Stick)
            desk.move(rest + (axis to value * 0.4f))
            desk.move(rest + (axis to value))
            if (desk.learning != null) assertEquals("the drone stands still meanwhile", Axes.center(), desk.axes)
            desk.move(rest)
        }
        assertNull(desk.learning)
        desk.move(rest + (MotionEvent.AXIS_RZ to 1f))
        assertEquals(Axes(0f, 1f, 0f, 0f, 0f), desk.axes)
        desk.move(rest + (MotionEvent.AXIS_X to -1f))
        assertEquals(Axes(0f, 0f, -1f, 0f, 0f), desk.axes)
    }

    @Test
    fun oneLongPushTeachesOnlyOneStick() {
        desk.plug(xbox)
        desk.move(rest)
        desk.learnSticks()
        val push = rest + (MotionEvent.AXIS_Y to -1f) + (MotionEvent.AXIS_X to 0.9f)
        repeat(5) { desk.move(push) }
        assertEquals(Learning.Stick(PadStick.TURN), desk.learning)
    }

    @Test
    fun setupsSurviveStorageAndBrokenTextDoesNot() {
        val setup = PadSetup.default(xbox)
        assertEquals(setup, PadSetup.parse(setup.write()))
        for (text in listOf("", "|", "CLIMB=1", "CLIMB=x+||")) assertNull(text, PadSetup.parse(text))
        assertEquals(emptyMap<Int, PadJob>(), PadSetup.parse("|,|96=NO_SUCH_JOB")!!.buttons)
    }

    @Test
    fun theReportSaysWhatWorkedAndNothingAboutThePilot() {
        store["pilot"] = "Amelia"
        desk.plug(xbox)
        for (pick in PadSetup.default(xbox).sticks.values) for (end in listOf(-1f, 1f)) {
            desk.move(rest + (pick.axis to end))
            desk.watch(desk.axes)
        }
        desk.press(KeyEvent.KEYCODE_BUTTON_A)
        val report = controllerReport(desk, "2.5", "samsung S23", "14")
        assertTrue(report, "all eight directions work" in report)
        assertTrue(report, "Xbox Wireless Controller (045e:0b13)" in report)
        assertTrue(report, "A (96)" in report)
        assertFalse(report, "Amelia" in report)
    }

    @Test
    fun aGamepadOnTheCableIsLeftToAndroid() {
        val pad = ConnectPlan.Device(0x045E, 1, "pad", serial = false)
        val remote = ConnectPlan.Device(0x2CA3, 1, "remote")
        assertEquals(ConnectPlan.Choice.None, ConnectPlan.decide(listOf(pad), setOf("pad")))
        assertEquals(ConnectPlan.Choice.Ready(remote), ConnectPlan.decide(listOf(pad, remote), setOf("remote")))
    }

    @Test
    fun theRemotesOtherButtonsArePressesAndItsKnownOnesAreNot() {
        fun reply(high: Int, low: Int) = Duml.encode(0x06, 0x0A, Duml.CMD_TYPE, Duml.CMD_SET, Duml.BUTTON_POLL,
            ByteArray(45).also { it[17] = high.toByte(); it[18] = low.toByte() }, sequence = 1)
        val extras = ExtraButtons()
        fun press(high: Int, low: Int) = extras.pressed(StickFrame.extraBits(reply(high, low))!!)
        assertEquals(58, reply(0, 0).size)
        assertEquals("what it holds at the start is not a press", emptyList<Int>(), press(0x11, 0x00))
        assertEquals(emptyList<Int>(), press(0x21, 0x86))
        assertEquals(listOf(REMOTE_BUTTONS + 14), press(0x51, 0x00))
        assertEquals(emptyList<Int>(), press(0x51, 0x00))
        assertEquals(listOf(REMOTE_BUTTONS + 3), press(0x11, 0x08))
    }
}
