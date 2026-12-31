package yard.drone.app.ui

import android.app.Application
import android.content.SharedPreferences
import yard.drone.app.physics.ObstacleGrid
import yard.drone.app.physics.ParamId
import yard.drone.app.physics.Wind
import yard.drone.app.protocol.Axes
import yard.drone.app.sim.Activity
import yard.drone.app.sim.LessonRun
import yard.drone.app.sim.LessonView
import yard.drone.app.sim.Spot
import yard.drone.app.sim.Step
import yard.drone.app.sim.Trouble
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sign
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SchoolTest {
    private val store = HashMap<String, Any?>()
    private var now = 0L

    private fun yard() = YardViewModel(object : Application() {
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = FlightSettingsTest.MapPrefs(store)
    })

    private fun YardViewModel.hold(axes: Axes, seconds: Double) {
        onTouch(axes)
        run(seconds)
        onTouch(Axes.center())
    }

    @Test
    fun aNewPilotGoesStraightToTheFirstLesson() {
        val model = yard()
        assertFalse(model.knowsPilot)
        model.meetPilot(isNew = true)
        assertEquals(Screen.FLIGHT, model.screen)
        assertEquals(Activity.SCHOOL, model.activity)
        assertEquals(Mission.TUTORIAL, model.mission)
        assertEquals(Stage.PARKED, model.stage)
        assertTrue(yard().knowsPilot)
        // Lessons are open from the start. Emergencies and jobs are not.
        assertEquals(Mission.entries.filter { it.grade < Grade.EMERGENCY }, Mission.entries.filter(model::isOpen))
        model.selectMission(Mission.HOUSE)
        assertEquals(Mission.TUTORIAL, model.mission)
    }

    @Test
    fun whoeverAlreadyFliesChoosesAnyFlight() {
        val model = yard()
        model.meetPilot(isNew = false)
        assertEquals(Screen.CHOOSE, model.screen)
        assertEquals(Activity.FREE, model.activity)
        for (activity in listOf(Activity.GATES, Activity.LANDING, Activity.FREE)) {
            model.selectActivity(activity)
            model.openFlight()
            model.takeOff()
            assertEquals(Stage.TAKING_OFF, model.stage)
            model.openChoice()
        }
    }

    @Test
    fun starsOpenJobsAndSurviveARestart() {
        yard().apply {
            flyWell(Mission.HOVER)
            assertEquals(3, starCount())
            assertFalse(isOpen(Mission.HOUSE))
            assertEquals(Mission.entries.filter { it.grade == Grade.EMERGENCY }.map { it.title }, summary!!.lesson!!.opened)
            flyWell(Mission.SQUARE)
            assertEquals(listOf("Film a house", "Check the crane"), summary!!.lesson!!.opened)
        }
        val model = yard()
        assertEquals(6, model.starCount())
        assertTrue(model.isOpen(Mission.HOUSE))
        assertFalse(model.isOpen(Mission.HIKER))
        // The next one to fly is the first that is not finished.
        assertEquals(Mission.TUTORIAL, model.mission)
    }

    @Test
    fun aLessonBringsItsOwnMapWindAndBatteryAndGivesThemBack() {
        val model = yard()
        model.selectMap(FlightMap.CITY)
        model.selectWind(Wind.BREEZE)
        model.selectActivity(Activity.SCHOOL)
        assertEquals(FlightMap.NEIGHBOURHOOD, model.map)
        assertEquals(0.0, model.physicsParams.get(ParamId.WIND_SPEED), 0.0)
        model.selectMission(Mission.WIND)
        assertEquals(FlightMap.LAKESIDE, model.map)
        assertEquals(7.0, model.physicsParams.get(ParamId.WIND_SPEED), 0.0)
        model.selectMission(Mission.BATTERY)
        assertEquals(0.21f, model.charge, 1e-4f)
        model.selectMap(FlightMap.COAST)
        assertEquals(FlightMap.NEIGHBOURHOOD, model.map)
        model.selectActivity(Activity.FREE)
        assertEquals(FlightMap.CITY, model.map)
        assertEquals(4.0, model.physicsParams.get(ParamId.WIND_SPEED), 0.0)
        assertEquals(1f, model.charge, 0f)
        assertEquals(FlightMap.CITY, yard().map)
    }

    @Test
    fun landingTooEarlyIsNotTheEndAtOnce() {
        val model = yard()
        model.meetPilot(isNew = true)
        model.takeOff()
        model.run(5.0)
        model.hold(Axes.center().copy(leftY = -1f), 3.0)
        assertNull(model.summary)
        assertEquals("Not done yet. Lift off and carry on.", model.notice)
        model.hold(Axes.center().copy(leftY = 0.8f), 4.0)
        assertEquals(2, model.nextGoal)
        // Left alone on the ground, it does end, without stars.
        model.hold(Axes.center().copy(leftY = -1f), 12.0)
        assertFalse(model.summary!!.lesson!!.finished)
        assertEquals("First flight: not finished", summaryTitle(model.summary!!, ""))
        assertFalse(model.isDone(Mission.TUTORIAL))
    }

    @Test
    fun aRingThatAsksForTheNoseSaysSo() {
        val run = LessonRun(listOf(Step.Reach("", Spot(0f, 5f, 12f), Spot(0f, 0f, 0f))))
        val there = LessonView(Spot(0.5f, 5f, 12f), 0f, 0f, standing = false)
        assertFalse(run.fly(0.1, there))
        assertEquals("Turn the nose toward it", run.hint)
        assertTrue(run.fly(0.1, there.copy(yawDeg = -170f)))
        assertTrue(run.done)
    }

    @Test
    fun aHoldStartsOverAndALookNeedsTheMiddleOfThePicture() {
        val spot = Spot(0f, 5f, 0f)
        val hold = LessonRun(listOf(Step.Hold("", spot, 2.0)))
        val here = LessonView(spot, 0f, 0f, standing = false)
        repeat(15) { assertFalse(hold.fly(0.1, here)) }
        assertEquals("1 s", hold.hint)
        hold.fly(0.1, here.copy(at = Spot(4f, 5f, 0f)))
        repeat(15) { assertFalse(hold.fly(0.1, here)) }

        val look = LessonRun(listOf(Step.Look("", Spot(0f, 5f, 20f), 1.0, within = 25f)))
        repeat(20) { assertFalse(look.fly(0.1, here.copy(yawDeg = 30f))) }
        repeat(20) { assertFalse(look.fly(0.1, here.copy(gimbalDeg = -30f))) }
        repeat(20) { assertFalse(look.fly(0.1, here.copy(at = Spot(0f, 5f, -10f)))) }
        assertTrue((1..11).any { look.fly(0.1, here) })
    }

    @Test
    fun flicksCountAndEasedSticksDoNot() {
        val run = LessonRun(listOf(Step.Rise("", 99f)))
        for (i in 0..40) run.feel(0.02, i / 40.0, 0.0, 0.0, 0.0)
        for (i in 40 downTo 0) run.feel(0.02, i / 40.0, 0.0, 0.0, 0.0)
        assertEquals(0, run.jolts)
        repeat(10) { run.feel(0.02, 0.0, 1.0, 0.0, 0.0) }
        repeat(10) { run.feel(0.02, 0.0, 0.0, 0.0, 0.0) }
        assertEquals(2, run.jolts)
    }

    @Test
    fun progressGoesThroughAFileAndTheBetterResultStays() {
        val old = yard().apply { flyWell(Mission.HOVER) }
        val text = old.progress()
        assertTrue(text, "stars_HOVER=3" in text)
        assertFalse("settings do not belong in it", "knows_pilot" in text || "activity" in text)
        store.clear()
        store["stars_SQUARE"] = 2
        store["best_GATES_CITY"] = 50f
        val phone = yard()
        assertTrue(phone.addProgress(text + "stars_SQUARE=1\nstars_WIND=9\nbest_GATES_CITY=60.0\nbest_GATES_COAST=NaN\nwind=GUSTY\n"))
        assertEquals(5, phone.starCount())
        assertEquals(50f, store["best_GATES_CITY"])
        assertFalse("best_GATES_COAST" in store || store["wind"] == "GUSTY")
        assertFalse(phone.addProgress("holiday photos"))
        assertFalse(phone.addProgress(""))
    }

    @Test
    fun theBigMapHoldsTheFlightAndOneTapClosesIt() {
        val model = yard()
        model.toggleMap()
        assertFalse(model.mapOpen)
        model.openFlight()
        model.takeOff()
        model.run(6.0)
        model.onTouch(Axes.center().copy(rightY = 0.6f))
        model.run(1.0)
        val before = model.aircraft
        model.toggleMap()
        model.run(3.0)
        assertTrue(model.mapOpen)
        assertEquals(before, model.aircraft)
        model.toggleMap()
        model.run(1.0)
        assertTrue(model.aircraft.z > before.z + 1f)
        // The menu takes the map's place.
        model.toggleMap()
        model.onRemoteFunction()
        assertTrue(model.sidebarOpen)
        assertFalse(model.mapOpen)
    }

    @Test
    fun theBigMapHasNorthUpAndEverythingOnIt() {
        for (map in FlightMap.entries) for ((wide, tall) in listOf(2316f to 1080f, 1280f to 720f)) {
            val far = yard().aircraft.copy(x = -420f, y = 60f, z = 330f)
            for (craft in listOf(yard().aircraft, far)) for (marks in listOf(emptyList(), courseOf(map).stops)) {
                val eye = viewFromAbove(map, craft, wide, tall, marks)
                val pad = onMap(Spot(0f, 0f, 0f), eye, wide, tall)
                assertEquals(wide / 2f, pad.x, 0.5f)
                assertEquals(tall / 2f, pad.y, 0.5f)
                assertTrue(onMap(Spot(50f, 0f, 0f), eye, wide, tall).x > pad.x)
                assertTrue(onMap(Spot(0f, 0f, 50f), eye, wide, tall).y < pad.y)
                // In a race the city comes much closer, so that the numbers do not overlap.
                if (map == FlightMap.CITY && craft !== far) assertEquals(marks.isEmpty(), eye.y > 500f)
                val course = courseOf(map)
                for (spot in course.gates.map { it.at } + course.targets + Spot(craft.x, craft.y, craft.z)) {
                    val at = onMap(spot, eye, wide, tall)
                    assertTrue("$map $spot at $at", at.x in 0f..wide && at.y in 0f..tall)
                }
            }
        }
    }

    private fun YardViewModel.run(seconds: Double) = repeat((seconds / 0.05).toInt()) { tick() }

    private fun YardViewModel.tick() {
        now += 50L
        frame(0.05f, now)
    }

    /** Flies a lesson the way its words say, with careful sticks. Returns the seconds it took. */
    private fun YardViewModel.flyWell(wanted: Mission): Float {
        selectActivity(Activity.SCHOOL)
        selectMission(wanted)
        assertEquals(wanted, mission)
        openFlight()
        takeOff()
        flyTo(wanted, wanted.steps.size)
        return raceSeconds
    }

    /** Flies the steps up to number [until]. */
    private fun YardViewModel.flyTo(wanted: Mission, until: Int) {
        var last = Axes.center()
        var leanEast = 0f
        var leanNorth = 0f
        while (summary == null && nextGoal < until) {
            assertTrue("$wanted is stuck at step ${nextGoal + 1}, ${aircraft.x} ${aircraft.y} ${aircraft.z}", raceSeconds < 400f)
            val step = wanted.steps[nextGoal.coerceAtMost(wanted.steps.lastIndex)]
            if (step is Step.Wait) {
                last = Axes.center()
                onTouch(last)
                tick()
                continue
            }
            if (step is Step.Land && step.onPad && trouble != Trouble.GPS) {
                if (stage == Stage.FLYING && !returnHome) toggleReturnHome()
                last = Axes.center()
                onTouch(last)
                tick()
                continue
            }
            if (step is Step.Tilt) tiltCamera(step.degrees - 5f)
            val a = aircraft
            val look = when (step) {
                is Step.Turn -> step.toward
                is Step.Reach -> step.facing
                is Step.Look -> step.at
                else -> null
            }
            val goal = when (step) {
                is Step.Rise -> Spot(a.x, step.height + 1f, a.z)
                is Step.Turn, is Step.Tilt, is Step.Wait -> Spot(a.x, a.y, a.z)
                is Step.Look -> step.from ?: standoff(step, a.x, a.z)
                is Step.Land -> if (hypot(step.at.x - a.x, step.at.z - a.z) < if (trouble == Trouble.GPS) 1f else 0.3f) step.at.copy(y = step.at.y - 3f) else step.at.copy(y = step.at.y + 6f)
                else -> step.mark!!
            }
            val yaw = Math.toRadians(a.yawDeg.toDouble())
            // Far away, first up and then across, and only then down.
            val far = hypot(goal.x - a.x, goal.z - a.z)
            val searching = step is Step.Look && step.from == null || step is Step.Land
            val high = if (searching && far > 25f) maxOf(goal.y, tallest(wanted.map, a.x, a.z, goal) + 4f) else goal.y
            val across = if (searching && far > 12f && a.y < high - 3f) 0f else 1f
            var east = ((goal.x - a.x) * 0.55f - a.vx * 0.5f) * across / 10f
            var north = ((goal.z - a.z) * 0.55f - a.vz * 0.5f) * across / 10f
            if (trouble == Trouble.GPS) {
                // Without position hold the sticks only lean the drone. The robot learns how much the wind takes.
                val fasterEast = ((goal.x - a.x) * 0.4f).coerceIn(-3f, 3f) - a.vx
                val fasterNorth = ((goal.z - a.z) * 0.4f).coerceIn(-3f, 3f) - a.vz
                leanEast = (leanEast + fasterEast * 0.002f).coerceIn(-0.5f, 0.5f)
                leanNorth = (leanNorth + fasterNorth * 0.002f).coerceIn(-0.5f, 0.5f)
                east = fasterEast * 0.12f + leanEast
                north = fasterNorth * 0.12f + leanNorth
            }
            var turn = 0f
            if (look != null) {
                val off = (Math.toDegrees(atan2((look.x - a.x).toDouble(), (look.z - a.z).toDouble())) - a.yawDeg + 540.0).mod(360.0) - 180.0
                turn = (off / 40.0).toFloat().coerceIn(-0.8f, 0.8f)
                if (step is Step.Look) tiltCamera(Math.toDegrees(atan2((look.y - a.y).toDouble(), hypot(look.x - a.x, look.z - a.z).toDouble())).toFloat())
            }
            val want = Axes(
                leftX = turn,
                leftY = ((high - a.y) * 0.5f).coerceIn(-0.9f, 0.9f),
                rightX = pastDeadzone((east * cos(yaw) - north * sin(yaw)).toFloat()),
                rightY = pastDeadzone((east * sin(yaw) + north * cos(yaw)).toFloat()),
                wheel = 0f,
            )
            fun ease(from: Float, to: Float) = from + (to - from).coerceIn(-0.15f, 0.15f)
            last = Axes(ease(last.leftX, want.leftX), ease(last.leftY, want.leftY), ease(last.rightX, want.rightX), ease(last.rightY, want.rightY), 0f)
            onTouch(last)
            tick()
        }
        onTouch(Axes.center())
    }

    /** The top of the highest thing within 3 m of the straight way there. */
    private fun tallest(map: FlightMap, x: Float, z: Float, to: Spot): Float {
        val near = grids.getOrPut(map) { ObstacleGrid(builtWorld(map).obstacles) }
        return (0..60).maxOf { k ->
            val px = (x + (to.x - x) * k / 60).toDouble()
            val pz = (z + (to.z - z) * k / 60).toDouble()
            near.at(px, pz).filter { px in it.extent.minEast - 3..it.extent.maxEast + 3 && pz in it.extent.minNorth - 3..it.extent.maxNorth + 3 }
                .maxOfOrNull { it.extent.maxUp } ?: builtWorld(map).terrain.height(px, pz)
        }.toFloat()
    }

    private val grids = HashMap<FlightMap, ObstacleGrid>()

    private fun pastDeadzone(want: Float) = (want + 0.03f * sign(want)).coerceIn(-0.9f, 0.9f)

    /** A place to look from, on the side the drone comes from and a little higher. */
    private fun standoff(step: Step.Look, x: Float, z: Float): Spot {
        val away = hypot(x - step.at.x, z - step.at.z).coerceAtLeast(0.1f)
        val out = step.within * 0.6f
        return Spot(step.at.x + (x - step.at.x) / away * out, step.at.y + step.within * 0.35f, step.at.z + (z - step.at.z) / away * out)
    }

    @Test
    fun anEmergencyTakesAwayWhatItSaysAndGivesItBack() {
        val model = yard()
        model.flyWell(Mission.HOVER)
        model.openChoice()
        model.selectMission(Mission.SIGNAL)
        model.openFlight()
        model.takeOff()
        model.flyTo(Mission.SIGNAL, 2)
        assertEquals(Trouble.SIGNAL, model.trouble)
        // The sticks do nothing, and moving them only keeps the pilot waiting.
        val at = model.aircraft
        model.hold(Axes.center().copy(leftY = 1f), 2.0)
        assertEquals(at.y, model.aircraft.y, 1.5f)
        assertEquals("Let go of the sticks", model.lessonHint)
        model.toggleReturnHome()
        assertFalse(model.returnHome)
        model.run(2.0)
        assertTrue(model.returnHome)
        model.run(10.0)
        assertNull(model.trouble)
        assertTrue(model.returnHome)

        model.reset()
        model.selectMission(Mission.FAULT)
        model.takeOff()
        model.flyTo(Mission.FAULT, 2)
        assertTrue(model.charge < 0.08f)
        assertNull(model.returnsInSeconds)
        model.reset()
        assertEquals(1f, model.charge, 0.001f)
        assertNull(model.trouble)

        model.selectMission(Mission.ADRIFT)
        model.takeOff()
        model.flyTo(Mission.ADRIFT, 1)
        assertTrue(model.physicsParams.get(ParamId.VMAX).isNaN())
        model.toggleReturnHome()
        assertFalse(model.returnHome)
        model.reset()
        assertEquals(10.0, model.physicsParams.get(ParamId.VMAX), 0.0)

        model.selectMission(Mission.GUST)
        model.takeOff()
        model.flyTo(Mission.GUST, 1)
        assertEquals(10.0, model.physicsParams.get(ParamId.WIND_SPEED), 0.0)
        model.reset()
        assertEquals(0.0, model.physicsParams.get(ParamId.WIND_SPEED), 0.0)
    }

    @Test
    fun ringsHaveRoomAndAStraightWayFromOneToTheNext() {
        val wrong = ArrayList<String>()
        for (mission in Mission.entries) {
            val room = Clearance(builtWorld(mission.map))
            var from: Spot? = Spot(0f, 1.2f, 0f)
            for ((i, step) in mission.steps.withIndex()) {
                val at = when (step) {
                    is Step.Reach -> step.at
                    is Step.Hold -> step.at
                    is Step.Look -> step.from
                    else -> { if (step.mark != null && step !is Step.Turn) from = null; continue }
                }
                if (at == null) { from = null; continue }
                if (room.at(at) < 2.6f && step !is Step.Reach) wrong += "$mission step ${i + 1} is tight: ${room.at(at)}"
                val start = from
                if (start != null) {
                    val n = (start.distance(at.x, at.y, at.z) / 0.2f).toInt() + 1
                    val way = (0..n).map { k -> val t = k.toFloat() / n; Spot(start.x + (at.x - start.x) * t, start.y + (at.y - start.y) * t, start.z + (at.z - start.z) * t) }
                    val tight = way.minBy(room::at)
                    if (room.at(tight) < 1f) wrong += "$mission to step ${i + 1}: ${room.at(tight)} at $tight"
                }
                from = at
            }
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test
    fun whoeverIsLostCanBeSeenFromTheAir() {
        for (mission in Mission.entries) for (step in mission.steps) {
            if (step !is Step.Look || step.lost == null) continue
            val room = Clearance(builtWorld(mission.map))
            // From every side, 20 m away and 12 m up, nothing is in between.
            for (k in 0 until 8) {
                val a = Math.PI * k / 4
                for (t in 1..9) {
                    val p = Spot(step.at.x + (sin(a) * 16 * t / 10).toFloat(), step.at.y + 12f * t / 10, step.at.z + (cos(a) * 16 * t / 10).toFloat())
                    assertTrue("$mission side $k at $p: ${room.at(p)}", room.at(p) > 0.3f)
                }
            }
        }
    }

    @Test
    fun everyLessonCanBeFinishedWithAllStars() {
        val model = yard()
        val wrong = ArrayList<String>()
        // In order, so the stars of each one have to open the next.
        for (mission in Mission.entries) {
            val seconds = try { model.flyWell(mission) } catch (e: AssertionError) { wrong += "$e"; store["stars_${mission.name}"] = 3; continue }
            val lesson = model.summary!!.lesson!!
            if (!lesson.finished) { wrong += "$mission: ${model.summary}"; store["stars_${mission.name}"] = 3 }
            else if (mission.graded && lesson.stars < 3) wrong += "$mission $seconds: $lesson"
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
        assertNull(model.nextMission())
    }
}
