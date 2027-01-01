package yard.drone.app.ui

import android.app.Application
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import yard.drone.app.input.PadJob
import yard.drone.app.input.RemoteButton
import yard.drone.app.protocol.Axes
import yard.drone.app.sim.SpeedMode
import yard.drone.app.usb.ButtonWatch
import yard.drone.app.usb.LinkPhase
import kotlin.math.hypot

class RemoteGuideTest {
    private val store = HashMap<String, Any?>()
    private var now = 1_000L
    private val rest = Axes.center()

    private fun yard() = YardViewModel(object : Application() {
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = FlightSettingsTest.MapPrefs(store)
    }).also { it.onVisible() }

    private fun RemoteGuide.wait(seconds: Float, axes: Axes = rest, mode: SpeedMode = SpeedMode.NORMAL) =
        repeat((seconds / 0.05f).toInt()) { frame(0.05f, axes, mode) }

    private fun RemoteGuide.push(vararg all: Axes) {
        for (axes in all) wait(0.2f, axes)
        wait(0.2f)
    }

    private val up = rest.copy(leftY = 1f)
    private val leftStick = arrayOf(up, rest.copy(leftY = -1f), rest.copy(leftX = -1f), rest.copy(leftX = 1f))
    private val rightStick = arrayOf(rest.copy(rightY = 1f), rest.copy(rightY = -1f), rest.copy(rightX = -1f), rest.copy(rightX = 1f))

    @Test
    fun eachPartIsTriedAndThenAllOfThem() {
        val guide = RemoteGuide()
        val right = mutableListOf<Boolean>()
        guide.onRight = { right += it }
        guide.push(up)
        assertEquals("nothing counts while the view still glides", 0, guide.ask)
        guide.wait(1f)
        guide.push(leftStick[1])
        assertEquals("one way at a time", 0, guide.ask)
        guide.push(*leftStick)
        assertTrue(guide.done)
        assertEquals(listOf(false, false, false, true), right)
        guide.wait(2.5f)
        assertEquals(RemoteStep.RIGHT, guide.step)
        guide.push(*rightStick)
        guide.wait(2.5f)
        guide.push(rest.copy(wheel = 1f))
        assertFalse(guide.done)
        guide.push(rest.copy(wheel = -1f))
        for (part in listOf(RemotePart.SHUTTER, RemotePart.MODE, RemotePart.FN, RemotePart.PAUSE)) {
            guide.wait(2.5f)
            assertEquals(part, guide.step.part)
            guide.button(part.code!!, true)
            guide.button(part.code!!, false)
            assertTrue(guide.done)
        }
        guide.wait(2.5f)
        guide.wait(0.1f, mode = SpeedMode.CINE)
        assertTrue(guide.done)
        guide.wait(2.5f, mode = SpeedMode.CINE)
        assertTrue(guide.tries)
        assertEquals(0f, guide.closeness, 0f)
        guide.button(RemoteButton.FN, true)
        assertEquals(RemotePart.FN, guide.lit)
        guide.wait(2.5f, mode = SpeedMode.CINE)
        assertNull(guide.lit)
        guide.teach()
        assertEquals(RemoteStep.LEFT, guide.step)
    }

    @Test
    fun aWrongButtonSaysItsNameAndCountsForNothing() {
        val guide = RemoteGuide()
        guide.wait(1.5f)
        guide.button(RemoteButton.FN, true)
        assertEquals(RemotePart.FN, guide.wrong)
        assertEquals("Fn", spoken(RemotePart.FN))
        assertEquals(0, guide.ask)
        guide.wait(2.5f)
        assertNull(guide.wrong)
        guide.push(rest.copy(rightY = 1f))
        assertEquals(RemotePart.RIGHT, guide.wrong)
    }

    @Test
    fun aStickThatIsStillHeldIsNotWrongInTheNextStep() {
        val guide = RemoteGuide()
        guide.wait(1.5f)
        for (axes in leftStick) guide.wait(0.2f, axes)
        guide.wait(3f, leftStick.last())
        assertEquals(RemoteStep.RIGHT, guide.step)
        assertNull(guide.wrong)
        guide.wait(0.2f)
        guide.wait(0.2f, up)
        assertEquals(RemotePart.LEFT, guide.wrong)
    }

    @Test
    fun theFlightOnTheDrawnPhoneDoesWhatTheRemoteSaysAndStaysNear() {
        val flight = GuideFlight()
        val before = flight.craft
        repeat(20) { flight.step(0.05f, up, SpeedMode.NORMAL) }
        assertTrue(flight.craft.y > before.y + 1.5f)
        repeat(400) { flight.step(0.05f, rest.copy(rightY = 1f, rightX = 0.5f, leftY = -1f), SpeedMode.SPORT) }
        assertTrue(hypot(flight.craft.x, flight.craft.z) < 9.5f)
        assertTrue(flight.craft.y > 1f)
        flight.use(RemotePart.SHUTTER)
        assertEquals(1f, flight.flash, 0f)
        flight.use(RemotePart.MODE)
        flight.use(RemotePart.SHUTTER)
        assertTrue(flight.filming)
        flight.use(RemotePart.FN)
        repeat(30) { flight.step(0.05f, rest, SpeedMode.NORMAL) }
        assertEquals(-90f, flight.craft.gimbalDeg, 0f)
    }

    @Test
    fun theViewGlidesWithoutAJumpAndEachPartIsLeftOfTheWords() {
        for (step in RemoteStep.entries) {
            val camera = RemoteGuide.cameraOf(step)
            val at = camera.shift + step.part.at * camera.scale
            assertTrue("$step", at.x in 60f..400f && at.y in 60f..330f)
        }
        val guide = RemoteGuide()
        guide.width = 2340
        guide.height = 1080
        var last = guide.glass()
        repeat(40) {
            guide.frame(0.03f, rest, SpeedMode.NORMAL)
            val next = guide.glass()
            assertTrue("$last $next", (next.topLeft - last.topLeft).getDistance() < 140f)
            last = next
        }
        assertEquals(guide.closeness, 1f, 0f)
    }

    private fun YardViewModel.remote(axes: Axes = rest) {
        now += 50
        onLink(LinkPhase.Connected, axes, now)
        frame(0.05f, now)
    }

    @Test
    fun theLessonComesByItselfOnceAndHoldsTheFlight() {
        val model = yard()
        model.openChoice()
        model.remote()
        assertNotNull(model.guide)
        assertTrue(model.paused)
        model.closeGuide()
        model.remote()
        assertNull(model.guide)
        val later = yard()
        later.remote()
        assertNull("once is enough", later.guide)

        // From the settings it starts with the whole remote.
        later.openFlight()
        later.openSidebar()
        later.openGuide()
        assertTrue(later.guide!!.tries)
        later.onRemoteButton(RemoteButton.SHUTTER, true)
        assertEquals("the button is only tried", 0, later.photosAsked)
        later.finishGuide()
        assertTrue(later.sidebarOpen)
        assertEquals(Screen.FLIGHT, later.screen)
    }

    @Test
    fun theLessonWaitsForTheEndOfAFlight() {
        val model = yard()
        model.openFlight()
        model.takeOff()
        repeat(100) { model.remote() }
        assertNull(model.guide)
        assertEquals(Stage.FLYING, model.stage)
        model.reset()
        model.remote()
        assertNotNull(model.guide)
    }

    private fun YardViewModel.atTheShutter(): RemoteGuide {
        openGuide()
        val guide = guide!!
        guide.wait(1.5f)
        guide.push(*leftStick)
        guide.wait(2.5f)
        guide.push(*rightStick)
        guide.wait(2.5f)
        guide.push(rest.copy(wheel = 1f), rest.copy(wheel = -1f))
        guide.wait(2.5f)
        assertEquals(RemoteStep.SHUTTER, guide.step)
        return guide
    }

    /** What one press does when the button word changes by these [bits]. */
    private fun YardViewModel.press(watch: ButtonWatch, bits: Int) {
        for (change in watch.read(bits) + watch.read(0)) {
            onRemoteButton(change.code, change.down, change.bits)
            guide?.wait(0.05f) ?: remote()
        }
    }

    @Test
    fun tryingAllButtonsInTheLessonMixesNoneOfThemUp() {
        // On an RC-N1 the return button speaks with a bit that has no name.
        val returns = 0x08
        val model = yard()
        val watch = ButtonWatch { model.controller.bitNames }
        watch.read(0)
        val guide = model.atTheShutter()
        for (bits in listOf(returns, 0x02, 0x04)) {
            model.press(watch, bits)
            assertFalse("only the shutter is the shutter", guide.done)
        }
        assertEquals(RemotePart.MODE, guide.wrong)
        model.press(watch, 0x60)
        assertTrue(guide.done)
        model.closeGuide()

        model.openFlight()
        model.takeOff()
        repeat(100) { model.remote() }
        assertEquals(Stage.FLYING, model.stage)
        model.press(watch, returns)
        assertEquals("the return button takes no photo", 0, model.photosAsked)
        model.press(watch, 0x60)
        assertEquals(1, model.photosAsked)
        for (change in watch.read(returns)) model.onRemoteButton(change.code, change.down, change.bits)
        repeat(25) { model.remote() }
        assertTrue("holding it flies home", model.returnHome)
    }

    @Test
    fun whoInsistsOnAButtonIsBelieved() {
        val model = yard()
        val watch = ButtonWatch { model.controller.bitNames }
        watch.read(0)
        val guide = model.atTheShutter()
        model.press(watch, 0x01)
        model.press(watch, 0x01)
        assertFalse(guide.done)
        assertTrue(guide.almostBelieves)
        model.press(watch, 0x01)
        assertTrue(guide.done)
        model.closeGuide()
        model.openFlight()
        repeat(5) { model.remote() }
        model.press(watch, 0x01)
        assertEquals(1, model.photosAsked)
        assertEquals(mapOf(0 to RemoteButton.SHUTTER), yard().controller.bitNames)
        assertTrue("Shutter 0x0001" in model.controller.bitsSeen)
        model.controller.forget()
        assertTrue(yard().controller.bitNames.isEmpty())
    }

    @Test
    fun theNamesFollowTheSetup() {
        val desk = yard().controller
        assertEquals("Photo, or start and stop video", workOf(RemotePart.SHUTTER, desk))
        desk.giveRemote(RemoteButton.SHUTTER, PadJob.ZOOM)
        assertEquals("Zoom", workOf(RemotePart.SHUTTER, desk))
        assertEquals("Climb and turn", workOf(RemotePart.LEFT, desk))
    }
}
