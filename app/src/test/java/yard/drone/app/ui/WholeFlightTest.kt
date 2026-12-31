package yard.drone.app.ui

import android.app.Application
import android.content.SharedPreferences
import yard.drone.app.input.RemoteButton
import yard.drone.app.physics.Battery
import yard.drone.app.physics.ObstacleKind
import yard.drone.app.physics.Presets
import yard.drone.app.physics.PhysicsMode
import yard.drone.app.physics.ObstacleGrid
import yard.drone.app.physics.bodyRadius
import yard.drone.app.protocol.Axes
import yard.drone.app.sim.Activity
import yard.drone.app.usb.LinkPhase
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WholeFlightTest {
    private val store = HashMap<String, Any?>()
    private var now = 0L

    private fun yard() = YardViewModel(object : Application() {
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = FlightSettingsTest.MapPrefs(store)
    })

    private fun flying(map: FlightMap = FlightMap.NEIGHBOURHOOD) = yard().also {
        it.selectMap(map)
        it.openFlight()
        it.takeOff()
        it.run(6.0)
        assertEquals(Stage.FLYING, it.stage)
    }

    private fun YardViewModel.run(seconds: Double, until: () -> Boolean = { false }) {
        repeat((seconds / 0.05).toInt()) {
            if (until()) return
            now += 50L
            frame(0.05f, now)
        }
    }

    private fun YardViewModel.hold(climb: Float = 0f, forward: Float = 0f, seconds: Double) {
        onTouch(Axes.center().copy(leftY = climb, rightY = forward))
        run(seconds)
        onTouch(Axes.center())
    }

    @Test
    fun theHouseFreezesTheFlightAndLeadsOnFromThere() {
        val model = flying()
        model.onTouch(Axes.center().copy(rightY = 1f))
        model.run(1.5)
        val before = model.aircraft
        model.openHomeMenu()
        model.run(5.0)
        assertEquals(before, model.aircraft)
        assertTrue(model.paused)
        // Leaving the app does not put the settings on top of it.
        model.onHidden()
        model.onVisible()
        assertFalse(model.sidebarOpen)
        model.closeHomeMenu()
        model.run(0.5)
        assertTrue(model.aircraft.z > before.z)
        model.openHomeMenu()
        model.reset()
        assertFalse(model.homeMenu)
        assertEquals(Screen.FLIGHT, model.screen)
        model.openHomeMenu()
        model.openChoice()
        assertEquals(Screen.CHOOSE, model.screen)
        assertFalse(model.homeMenu)
        model.openHomeMenu()
        assertFalse(model.homeMenu)
        model.openFlight()
        model.openHomeMenu()
        model.leaveToWelcome()
        assertEquals(Screen.WELCOME, model.screen)
        assertEquals(Stage.PARKED, model.stage)
        assertFalse(model.homeMenu)
    }

    @Test
    fun theAppOpensOnTheWelcomeScreenAndNothingFliesThere() {
        val model = yard()
        assertEquals(Screen.WELCOME, model.screen)
        model.hold(climb = 1f, seconds = 3.0)
        model.press(RemoteButton.FN_TWICE)
        model.takeOff()
        assertEquals(0f, model.aircraft.y, 0f)
        assertFalse(model.sidebarOpen)
        model.namePilot("  Sam  ")
        model.openChoice()
        model.openFlight()
        assertEquals(Screen.FLIGHT, model.screen)
        assertEquals(Stage.PARKED, model.stage)
        assertEquals("Sam", yard().pilot)
    }

    @Test
    fun theButtonAndTheStickBothTakeOff() {
        val button = flying()
        assertEquals(1.2f, button.aircraft.y, 0.15f)
        val stick = yard()
        stick.openFlight()
        stick.run(0.2)
        stick.hold(climb = 0.3f, seconds = 1.0)
        assertEquals(Stage.PARKED, stick.stage)
        stick.hold(climb = 1f, seconds = 0.2)
        stick.run(6.0)
        assertEquals(1.2f, stick.aircraft.y, 0.15f)
    }

    @Test
    fun afterALandingTheFlightGoesOnFromThere() {
        val model = flying()
        model.hold(forward = 1f, seconds = 3.0)
        model.run(2.0)
        model.hold(climb = -1f, seconds = 12.0)
        val there = model.aircraft
        assertTrue(there.z > 5f)
        assertTrue(model.canKeepFlying)
        val charge = model.charge
        val seconds = model.summary!!.seconds
        model.keepGoing()
        assertNull(model.summary)
        model.run(6.0)
        assertEquals(Stage.FLYING, model.stage)
        assertEquals(there.z, model.aircraft.z, 0.5f)
        assertEquals(there.y + 1.2f, model.aircraft.y, 0.2f)
        assertTrue("the same battery", model.charge < charge)
        // The stick does it too, and the numbers are those of the whole flight.
        model.hold(climb = -1f, seconds = 12.0)
        assertTrue(model.summary!!.seconds > seconds + 3f)
        model.run(0.2)
        model.hold(climb = 1f, seconds = 0.2)
        assertNull(model.summary)
        assertEquals(Stage.TAKING_OFF, model.stage)
    }

    @Test
    fun nothingGoesOnAfterACrash() {
        val model = flying()
        model.hold(forward = 1f, seconds = 60.0)
        model.run(6.0)
        assertNotNull(model.summary!!.crash)
        assertFalse(model.canKeepFlying)
        model.keepGoing()
        assertNotNull(model.summary)
    }

    @Test
    fun bumpingIntoSomebodyIsFunnyAndHurtsNobody() {
        // From the pad to the first person within reach, at the height of their chest, as fast as it goes.
        val model = flying()
        val said = LinkedHashSet<String>()
        val felt = mutableListOf<Buzz>()
        model.onBuzz = { felt += it }
        var bumps = 0
        model.chase(seconds = 90.0) {
            model.spoken?.let { (text, over) ->
                if (said.add(text)) {
                    bumps++
                    assertTrue(hypot(over.x - model.aircraft.x, over.z - model.aircraft.z) < 2f)
                }
            }
        }
        assertTrue("$said", bumps >= 3)
        assertTrue(said.all { it in BumpLines || it in AgainLines })
        assertTrue(Buzz.LAND in felt)
        assertFalse(Buzz.CRASH in felt)
        assertEquals(Stage.FLYING, model.stage)
        model.run(5.0)
        assertNull("nobody talks forever", model.spoken)
    }

    /** Flies at whoever is closest, over the roofs first and then straight at them. */
    private fun YardViewModel.chase(seconds: Double, look: () -> Unit) {
        val life = Life.of(map, Activity.FREE)
        repeat((seconds / 0.05).toInt()) {
            val here = aircraft
            val people = life.movers.filter { it.being == Being.WALKER }.map { it.at(lifeSeconds) }
            val goal = people.minBy { hypot(it.x - here.x, it.z - here.z) }
            // Where they are, less the way that the drone still coasts.
            val east = goal.x - here.x - 0.4f * here.vx
            val north = goal.z - here.z - 0.4f * here.vz
            val away = hypot(goal.x - here.x, goal.z - here.z)
            val height = if (away > 8f) 14f else if (away > 2f && here.y > 3f) 3f else 1.4f
            val yaw = Math.toRadians(here.yawDeg.toDouble())
            val ahead = (north * kotlin.math.cos(yaw) + east * kotlin.math.sin(yaw)).toFloat()
            val side = (east * kotlin.math.cos(yaw) - north * kotlin.math.sin(yaw)).toFloat()
            val go = if (away < 3f) 1f else if (away < 8f || here.y > 12f) 0.4f else 0f
            onTouch(Axes.center().copy(leftY = ((height - here.y) * 0.5f).coerceIn(-1f, 1f), rightX = (side * go).coerceIn(-1f, 1f), rightY = (ahead * go).coerceIn(-1f, 1f)))
            run(0.05)
            look()
        }
        onTouch(Axes.center())
    }

    @Test
    fun landingStopsTheMotorsAndSumsUpTheFlight() {
        val model = flying()
        model.hold(climb = 1f, seconds = 2.0)
        model.hold(forward = 0.5f, seconds = 1.5)
        model.hold(climb = -1f, seconds = 12.0)
        val flight = model.summary!!
        assertEquals(Stage.PARKED, model.stage)
        assertNull(flight.crash)
        assertTrue("$flight", flight.seconds in 10f..19f)
        assertTrue("$flight", flight.meters in 2f..15f)
        assertTrue("$flight", flight.highest in 4f..9f)
        assertTrue("$flight", flight.topSpeed in 2f..6f)
        assertTrue("$flight", flight.batteryUsed in 0.005f..0.03f)
        assertTrue(flight.isLongest)
        assertEquals("Your longest flight so far", longestLine(flight))

        // The stick that brought it down, or one still held up, does not start another flight.
        model.hold(climb = 1f, seconds = 3.0)
        assertEquals(0f, model.aircraft.y, 0f)
        model.onTouch(Axes.center().copy(leftY = 1f))
        model.reset()
        model.onTouch(Axes.center().copy(leftY = 1f))
        model.run(3.0)
        assertEquals(Stage.PARKED, model.stage)

        // A shorter flight leaves the longest one as it was.
        val next = flying()
        next.hold(climb = -1f, seconds = 6.0)
        assertFalse(next.summary!!.isLongest)
        assertEquals(flight.seconds, next.summary!!.longestSeconds, 0f)
        assertTrue(next.summary!!.batteryUsed < flight.batteryUsed)
    }

    @Test
    fun aCrashEndsTheFlightAndIsNeverTheLongest() {
        val model = flying(FlightMap.CITY)
        model.onTouch(Axes.center().copy(rightY = 1f))
        model.run(10.0) { model.summary != null }
        val flight = model.summary!!
        assertEquals(ObstacleKind.BUILDING, flight.crash)
        assertFalse(flight.isLongest)
        assertEquals("You hit a building", summaryTitle(flight, "Sam"))
        assertTrue(store.keys.none { it.startsWith("longest") })
        model.reset()
        assertNull(model.summary)
        assertEquals(0f, hypot(model.aircraft.x, model.aircraft.z) + model.aircraft.y, 0f)
        model.takeOff()
        model.run(6.0)
        assertEquals(1.2f, model.aircraft.y, 0.15f)
    }

    @Test
    fun aHitDroneFallsBeforeTheSummaryComesUp() {
        val model = flying(FlightMap.CITY)
        model.hold(climb = 1f, seconds = 4.0)
        model.onTouch(Axes.center().copy(rightY = 1f, rightX = 0.4f))
        model.run(20.0) { model.stage == Stage.CRASHED }
        assertEquals(Stage.CRASHED, model.stage)
        val hitAt = model.aircraft.y
        assertNull(model.summary)
        assertTrue(model.flash > 0.8f)
        model.takeOff()
        model.toggleReturnHome()
        model.run(0.4)
        assertTrue(model.aircraft.y < hitAt - 0.4f)
        assertTrue(model.eye.leanDeg > 20f)
        model.run(6.0) { model.summary != null }
        assertEquals(Stage.PARKED, model.stage)
        assertTrue(model.aircraft.y < hitAt - 5f)
        model.reset()
        assertEquals(0f, model.eye.leanDeg, 0f)
        assertEquals(0f, model.flash, 0f)
    }

    /** Flies toward a spot with the touch sticks, nose north. */
    private fun YardViewModel.steerTo(x: Float, y: Float, z: Float) {
        val a = aircraft
        fun stick(off: Float, speed: Float) = (0.16f * off - 0.1f * speed).coerceIn(-0.75f, 0.75f)
        onTouch(Axes.center().copy(rightX = stick(x - a.x, a.vx), rightY = stick(z - a.z, a.vz), leftY = (1.2f * (y - a.y)).coerceIn(-1f, 1f)))
        run(0.05)
    }

    @Test
    fun aRaceIsTimedAndTheBestTimeOfTheMapIsKept() {
        val model = yard()
        model.selectMap(FlightMap.COAST)
        model.selectActivity(Activity.GATES)
        model.openFlight()
        assertEquals("10 gates against the clock. No time set here yet.", mapLine(model.map, model.activity, model.best(model.activity)))
        model.takeOff()
        var steps = 0
        while (model.summary == null) {
            val gate = courseOf(model.map).gates[model.nextGoal]
            val yaw = Math.toRadians(gate.yawDeg.toDouble())
            // Aim a little past the gate, so that the drone goes through it.
            model.steerTo(gate.at.x + kotlin.math.sin(yaw).toFloat(), gate.at.y, gate.at.z + kotlin.math.cos(yaw).toFloat())
            check(++steps < 8_000) { "stuck at gate ${model.nextGoal + 1}, ${model.aircraft}" }
        }
        val flight = model.summary!!
        assertNull(flight.crash)
        assertTrue(flight.challenge!!.isBest)
        assertEquals(model.raceSeconds, flight.challenge!!.value, 0f)
        assertEquals("All gates in ${raceClock(model.raceSeconds)}", summaryTitle(flight, "Sam"))
        assertEquals(flight.challenge!!.value, yard().also { it.selectMap(FlightMap.COAST) }.best(Activity.GATES)!!, 0f)
        assertNull(model.best(Activity.LANDING))
        // The drone waits in the air until the pilot has read it.
        val y = model.aircraft.y
        model.run(3.0)
        assertEquals(y, model.aircraft.y, 1f)
        model.reset()
        assertEquals(0, model.nextGoal)
        assertEquals(0f, model.raceSeconds, 0f)
        assertEquals(Activity.GATES, yard().activity)
    }

    @Test
    fun threeLandingsMakeALandingRun() {
        for (map in FlightMap.entries) {
            val model = yard()
            model.selectMap(map)
            model.selectActivity(Activity.LANDING)
            model.openFlight()
            model.takeOff()
            model.run(5.0)
            // Above every tower.
            val high = builtWorld(map).obstacles.maxOf { it.extent.maxUp }.toFloat() + 4f
            for ((i, target) in courseOf(map).targets.withIndex()) {
                repeat(1_500) { model.steerTo(model.aircraft.x, high, model.aircraft.z).also { if (model.aircraft.y > high - 1f) return@repeat } }
                repeat(1_200) { model.steerTo(target.x, high, target.z) }
                var steps = 0
                while (model.nextGoal == i) {
                    model.steerTo(target.x, target.y - 2f, target.z)
                    check(++steps < 3_000) { "$map target ${i + 1}: ${model.aircraft} ${model.summary}" }
                }
                if (i < 2) {
                    assertEquals(Stage.FLYING, model.stage)
                    // Staying on the target neither ends the flight nor scores again.
                    val points = model.landingPoints
                    model.onTouch(Axes.center())
                    model.run(6.0)
                    assertNull(model.summary)
                    assertEquals(points, model.landingPoints)
                }
            }
            val flight = model.summary!!
            assertNull(flight.crash)
            assertEquals(3, model.nextGoal)
            assertTrue("$map ${flight.challenge}", flight.challenge!!.value in 150f..300f)
            assertEquals(flight.challenge!!.value, model.best(Activity.LANDING)!!, 0f)
        }
    }

    @Test
    fun aMissedTargetLeavesTimeToLiftOffAgain() {
        val model = yard()
        model.selectActivity(Activity.LANDING)
        model.openFlight()
        model.takeOff()
        model.run(5.0)
        model.hold(climb = -1f, seconds = 4.0)
        assertEquals("Not on the target. Lift off and try again.", model.notice)
        assertNull(model.summary)
        model.hold(climb = 1f, seconds = 2.0)
        assertEquals(0, model.nextGoal)
        assertTrue(model.aircraft.y > 1f)
        model.hold(climb = -1f, seconds = 12.0)
        assertNull(model.summary!!.challenge)
    }

    @Test
    fun returnHomeEndsOnThePadWithTheMotorsOff() {
        val model = flying()
        model.hold(climb = 1f, seconds = 3.0)
        model.hold(forward = -1f, seconds = 5.0)
        assertTrue(model.aircraft.z < -20f)
        model.toggleReturnHome()
        model.run(90.0) { model.summary != null }
        assertNull(model.summary!!.crash)
        assertFalse(model.returnHome)
        assertTrue(hypot(model.aircraft.x, model.aircraft.z) < 1f)
    }

    /** A short press of a button on the DJI remote. */
    private fun YardViewModel.press(code: Int) {
        onRemoteButton(code, true)
        run(0.1)
        onRemoteButton(code, false)
        run(0.5)
    }

    @Test
    fun holdingTheReturnButtonFliesHomeAndAShortPressStopsTheDrone() {
        val model = flying()
        model.hold(climb = 1f, seconds = 3.0)
        model.hold(forward = -1f, seconds = 3.0)
        model.onRemoteButton(RemoteButton.PAUSE, true)
        model.run(0.8)
        assertFalse(model.returnHome)
        model.run(0.4)
        assertTrue(model.returnHome)
        model.onRemoteButton(RemoteButton.PAUSE, false)
        model.run(1.0)
        assertTrue("letting go does not stop it", model.returnHome)
        model.press(RemoteButton.PAUSE)
        assertFalse(model.returnHome)

        // With the stick held, the drone stops all the same, until the stick has been let go.
        model.onTouch(Axes.center().copy(rightY = -1f))
        model.run(2.0)
        assertTrue(hypot(model.aircraft.vx, model.aircraft.vz) > 3f)
        model.press(RemoteButton.PAUSE)
        model.run(3.0)
        assertEquals(0f, hypot(model.aircraft.vx, model.aircraft.vz), 0.6f)
        model.onTouch(Axes.center())
        model.run(0.5)
        model.onTouch(Axes.center().copy(rightY = -1f))
        model.run(2.0)
        assertTrue(hypot(model.aircraft.vx, model.aircraft.vz) > 5f)
    }

    @Test
    fun theRemotesButtonsFilmLookDownAndOpenTheMap() {
        val model = flying()
        model.press(RemoteButton.SHUTTER)
        assertEquals(1, model.photosAsked)
        model.press(RemoteButton.MODE)
        assertEquals(Capture.VIDEO, model.capture)
        model.press(RemoteButton.SHUTTER)
        assertTrue(model.filming)
        model.press(RemoteButton.SHUTTER)
        assertFalse(model.filming)
        model.press(RemoteButton.FN)
        model.run(1.0)
        assertEquals(-90f, model.aircraft.gimbalDeg, 0f)
        model.press(RemoteButton.FN)
        model.run(1.0)
        assertEquals(0f, model.aircraft.gimbalDeg, 0f)
        repeat(2) {
            repeat(2) {
                model.onRemoteButton(RemoteButton.FN, true)
                model.onRemoteButton(RemoteButton.FN, false)
                model.run(0.1)
            }
            assertEquals(it == 0, model.mapOpen)
        }
        assertEquals("two presses do not also tilt the camera", 0f, model.aircraft.gimbalDeg, 0f)
    }

    @Test
    fun theSameButtonTakesOffAndLands() {
        val model = flying()
        val felt = mutableListOf<Buzz>()
        model.onBuzz = { felt += it }
        model.hold(climb = 1f, seconds = 3.0)
        model.hold(forward = 1f, seconds = 2.0)
        model.toggleLandMenu()
        assertTrue(model.landMenu)
        model.run(7.0)
        assertFalse("it goes away by itself", model.landMenu)
        model.landHere()
        assertEquals(Stage.LANDING, model.stage)
        model.run(1.0)
        assertTrue(model.aircraft.vy < -0.5f)
        // The left stick up stops it, and so does the button.
        model.hold(climb = 1f, seconds = 0.5)
        assertEquals(Stage.FLYING, model.stage)
        model.landHere()
        model.stopLanding()
        assertEquals(Stage.FLYING, model.stage)
        model.landHere()
        val at = model.aircraft
        model.run(60.0) { model.summary != null }
        assertNull(model.summary!!.crash)
        assertEquals(at.z, model.aircraft.z, 2f)
        assertEquals(listOf(Buzz.LAND), felt)
        model.reset()
        assertFalse(model.landsHere)
        model.selectVibration(false)
        model.press(RemoteButton.MODE)
        assertEquals(1, felt.size)
    }

    @Test
    fun aChosenLandingTurnsIntoAReturnAndTheEmptyBatteryTakesOver() {
        val model = flying()
        model.hold(climb = 1f, seconds = 5.0)
        model.hold(forward = -1f, seconds = 2.0)
        model.landHere()
        model.toggleReturnHome()
        assertTrue(model.returnHome)
        assertFalse(model.landsHere)
        assertEquals(Stage.FLYING, model.stage)
        model.toggleReturnHome()
        model.run(2400.0) { model.returnsInSeconds != null }
        model.keepFlying()
        model.run(400.0) { model.stage == Stage.LANDING }
        assertFalse("this one is the battery's", model.landsHere)
        model.stopLanding()
        model.landHere()
        assertEquals(Stage.LANDING, model.stage)
        assertFalse(model.landsHere)
    }

    @Test
    fun nobodyLandsOnTheLakeByAccident() {
        val model = flying(FlightMap.LAKESIDE)
        model.hold(climb = 1f, seconds = 4.0)
        model.hold(forward = 1f, seconds = 9.0)
        assertTrue(builtWorld(FlightMap.LAKESIDE).terrain.isWater(model.aircraft.x.toDouble(), model.aircraft.z.toDouble()))
        model.landHere()
        assertEquals(Stage.FLYING, model.stage)
        assertTrue("water" in model.notice!!)
    }

    @Test
    fun theMenuHoldsTheFlightStill() {
        val model = flying()
        model.onTouch(Axes.center().copy(rightY = 1f))
        model.run(1.0)
        model.openSidebar()
        val before = model.aircraft
        model.run(5.0)
        assertEquals(before, model.aircraft)
        model.closeSidebar()
        model.run(1.0)
        assertTrue(model.aircraft.z > before.z + 2f)

        model.onHidden()
        assertTrue(model.paused)
        model.reset()
        assertFalse(model.paused)
        model.onHidden()
        assertFalse(model.paused)
    }

    @Test
    fun aLowBatteryWarnsAndThenBringsTheDroneHome() {
        val model = flying()
        model.hold(climb = 1f, seconds = 3.0)
        model.hold(forward = -1f, seconds = 5.0)
        model.run(2000.0) { model.notice != null }
        assertEquals(0.2f, model.charge, 0.001f)
        model.run(400.0) { model.returnsInSeconds != null }
        assertEquals(10, model.returnsInSeconds)
        assertTrue("${model.charge}", model.charge in 0.1f..0.16f)
        model.run(11.0) { model.returnHome }
        assertTrue(model.returnHome)
        model.run(90.0) { model.summary != null }
        assertNull(model.summary!!.crash)
        assertTrue(hypot(model.aircraft.x, model.aircraft.z) < 1f)
    }

    @Test
    fun aPilotWhoFliesOnLandsWhereTheDroneIs() {
        val model = flying()
        model.hold(climb = 1f, seconds = 5.0)
        model.hold(forward = -1f, seconds = 2.0)
        model.run(2400.0) { model.returnsInSeconds != null }
        model.keepFlying()
        model.run(20.0)
        assertNull(model.returnsInSeconds)
        assertFalse(model.returnHome)
        model.run(400.0) { model.stage == Stage.LANDING }
        assertTrue("${model.charge}", model.charge in 0.03f..0.08f)
        // Neither the left stick nor Return home can stop it.
        model.toggleReturnHome()
        assertFalse(model.returnHome)
        model.hold(climb = 1f, seconds = 30.0)
        assertNotNull(model.summary)
        assertNull(model.summary!!.crash)
        assertTrue(model.charge > 0f)
    }

    @Test
    fun aFartherDroneTurnsBackEarlier() {
        val params = Presets.of(PhysicsMode.NORMAL)
        assertTrue(Battery.neededForReturn(2000.0, 50.0, params) > Battery.neededForReturn(20.0, 10.0, params) + 0.1)
        for (height in listOf(1.0, 100.0, 400.0)) {
            assertTrue(Battery.neededForReturn(0.0, height, params) > Battery.neededToLand(height, params))
        }
    }

    @Test
    fun theSliderAndTheWheelTiltTheSameCamera() {
        val model = flying()
        assertEquals(0f, model.aircraft.gimbalDeg, 0f)
        model.tiltCamera(-45f)
        model.run(1.0)
        assertEquals(-45f, model.aircraft.gimbalDeg, 0f)
        model.tiltCamera(-200f)
        assertEquals(-90f, model.aircraft.gimbalDeg, 0f)
        repeat(10) {
            model.onLink(LinkPhase.Connected, Axes.center().copy(wheel = 1f), now + 50L)
            model.run(0.05)
        }
        assertEquals(-60f, model.aircraft.gimbalDeg, 1f)

        assertEquals(0f, tiltAt(14f, 170f, 14f), 0.001f)
        assertEquals(0f, tiltAt(-50f, 170f, 14f), 0.001f)
        assertEquals(-45f, tiltAt(85f, 170f, 14f), 0.001f)
        assertEquals(-90f, tiltAt(300f, 170f, 14f), 0.001f)
    }

    @Test
    fun theViewBehindTheStartScreensMeetsNothingAndLooksAtThePad() {
        val body = Presets.of(PhysicsMode.NORMAL).bodyRadius()
        for (map in FlightMap.entries) {
            val near = ObstacleGrid(builtWorld(map).obstacles)
            for (second in 0 until 120) {
                val eye = tourView(map, second * 1_000_000_000L)
                val gap = near.at(eye.x.toDouble(), eye.z.toDouble())
                    .minOfOrNull { it.distance(eye.x.toDouble(), eye.z.toDouble(), eye.y.toDouble()) } ?: 99.0
                assertTrue("$map at $second s is $gap from something", gap > body)
                val pad = cameraPoint(0f, 0f, 0f, eye.x, eye.y, eye.z, eye.yawDeg, eye.gimbalDeg)!!
                assertEquals(0f, pad.x, 0.1f)
                assertTrue(pad.z > 30f)
            }
        }
    }

    @Test
    fun theClockReadsMinutesAndSeconds() {
        assertEquals("0:07", clock(7.9f))
        assertEquals("12:30", clock(750f))
    }
}
