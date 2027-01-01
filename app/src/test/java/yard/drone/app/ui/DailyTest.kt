package yard.drone.app.ui

import android.app.Application
import android.content.SharedPreferences
import yard.drone.app.protocol.Axes
import yard.drone.app.sim.Activity
import yard.drone.app.sim.Gate
import yard.drone.app.sim.Spot
import yard.drone.app.sim.Track
import yard.drone.app.sim.TrackPoint
import yard.drone.app.sim.TrackShelf
import java.io.File
import java.time.LocalDate
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyTest {
    private val store = HashMap<String, Any?>()
    private var now = 0L
    private var date = LocalDate.of(2027, 1, 4)

    private val folder = File.createTempFile("yard", "").apply {
        delete()
        mkdirs()
        deleteOnExit()
    }

    private fun yard() = YardViewModel(object : Application() {
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = FlightSettingsTest.MapPrefs(store)
        override fun getFilesDir(): File = folder
    }).apply {
        today = { date }
        openChoice()
    }

    private fun YardViewModel.tick() {
        now += 50L
        frame(0.05f, now)
    }

    /** Flies from mark to mark and lands on the last one. [push] is how far it may push the sticks. */
    private fun YardViewModel.flyAll(push: Float) {
        openFlight()
        takeOff()
        var ticks = 0
        val last = goals().lastIndex
        while (summary == null) {
            assertTrue("Stuck at ${nextGoal + 1}: $aircraft", ticks++ < 8_000)
            val a = aircraft
            val lands = activity == Activity.DAILY && nextGoal == last
            // To the pad, it first flies to a spot above it.
            val goal = goal()?.let { if (lands) it.copy(y = it.y + 6f) else it } ?: break
            // Along the straight line from the last mark, and a little past the gate, so as not to stop in it.
            val from = goals().getOrNull(nextGoal - 1) ?: Spot(0f, 1.2f, 0f)
            val long = goal.distance(from.x, from.y, from.z)
            val along = ((a.x - from.x) * (goal.x - from.x) + (a.y - from.y) * (goal.y - from.y) + (a.z - from.z) * (goal.z - from.z)) / long
            val t = ((along + 12f * push) / long).coerceIn(0f, if (lands) 1f else 1f + 3f / long)
            val east = from.x + (goal.x - from.x) * t - a.x
            val north = from.z + (goal.z - from.z) * t - a.z
            val far = hypot(goal.x - a.x, goal.z - a.z)
            val high = if (lands && far < 0.25f) -9f else from.y + (goal.y - from.y) * t - a.y
            onTouch(
                Axes.center().copy(
                    rightX = (0.25f * east - 0.2f * a.vx).coerceIn(-push, push),
                    rightY = (0.25f * north - 0.2f * a.vz).coerceIn(-push, push),
                    leftY = (0.5f * high).coerceIn(-1f, 1f),
                ),
            )
            tick()
        }
        onTouch(Axes.center())
    }

    @Test
    fun everyDayHasACourseThatCanBeFlownStraightFromGateToGate() {
        val first = LocalDate.of(2026, 12, 31).toEpochDay()
        val rooms = FlightMap.entries.associateWith { Clearance(builtWorld(it)) }
        val seen = HashSet<List<Gate>>()
        for (day in first until first + 400) {
            val daily = Daily.of(LocalDate.ofEpochDay(day))
            val gates = daily.course.gates
            assertEquals("${daily.title} fell back to the map's own race", Daily.GATES, gates.size)
            assertTrue(seen.add(gates))
            val room = rooms.getValue(daily.map)
            var from = Spot(0f, 1.2f, 0f)
            for (gate in gates) {
                assertTrue("${daily.title}: $from to ${gate.at}", room.isOpen(from, gate.at, 0.5f))
                assertTrue("${daily.title}: $gate", room.fits(gate))
                from = gate.at
            }
            assertTrue(from.distance(0f, 1f, 0f) < 76f)
            assertTrue("${daily.par}", daily.par in 30f..90f)
            assertFalse(daily.map == Daily.of(LocalDate.ofEpochDay(day + 1)).map)
        }
    }

    @Test
    fun aDayIsTheSameForEveryone() {
        val one = Daily.of(date)
        val gates = one.course.gates
        Daily.of(date.plusDays(1))
        val again = Daily.of(date)
        assertFalse(one === again)
        assertEquals(gates, again.course.gates)
        assertEquals(one.about, again.about)
        assertEquals("4 January 2027", one.title)
        assertEquals(1000, one.score(one.par, 100))
        assertTrue(one.score(one.par * 2f, 100) == 550)
    }

    @Test
    fun theDailyChallengeIsScoredAndCountsDaysInARow() {
        val model = yard()
        model.selectMap(FlightMap.LAKESIDE)
        model.selectActivity(Activity.DAILY)
        assertEquals(model.daily.map, model.map)
        assertEquals(model.daily.wind, model.windNow)
        assertNull(model.dailyBest)
        model.flyAll(0.6f)
        val first = model.dailyResult!!
        assertNull(model.summary!!.crash)
        assertTrue("$first", first.landing > 60)
        assertEquals(model.daily.score(model.raceSeconds, first.landing), first.score)
        assertTrue("${first.score}", first.score in 200..1300)
        assertEquals(1, first.streak)
        assertTrue(first.isBest)
        assertEquals(first.score, model.dailyBest)

        // The app stays open over midnight.
        date = date.plusDays(1)
        model.openChoice()
        assertNull(model.dailyResult)
        assertNull(model.dailyBest)
        assertEquals(1, model.dailyStreak)
        assertEquals(model.daily.map, model.map)
        model.flyAll(0.6f)
        assertEquals(2, model.dailyResult!!.streak)

        // A day without a flight starts the count again, and the pilot's own map is still there.
        date = date.plusDays(2)
        yard().apply {
            assertEquals(Activity.DAILY, activity)
            assertEquals(0, dailyStreak)
            flyAll(0.6f)
            assertEquals(1, dailyResult!!.streak)
            openChoice()
            selectActivity(Activity.FREE)
            assertEquals(FlightMap.LAKESIDE, map)
            assertNull(dailyResult)
        }
    }

    @Test
    fun theBestRaceFliesAlongNextTime() {
        val model = yard()
        model.selectActivity(Activity.GATES)
        model.flyAll(0.5f)
        val slow = model.raceSeconds
        assertNull(model.split)
        model.reset()
        assertNull(model.ghostFor(model.eye))
        model.openFlight()
        model.takeOff()
        repeat(200) { model.tick() }
        // It left, and this drone still hovers over the pad.
        val ghost = model.ghostFor(model.eye)
        assertNotNull(ghost)
        assertTrue(hypot(ghost!!.x, ghost.z) > 5f)
        model.selectGhosts(false)
        assertNull(model.ghostFor(model.eye))
        model.reset()

        // Quicker than the first, after a restart of the app.
        yard().apply {
            assertFalse(ghosts)
            flyAll(0.8f)
            assertTrue(raceSeconds < slow)
            assertTrue("$split", split!! < 0f)
        }
        // A slower race does not take its place.
        yard().apply {
            flyAll(0.5f)
            assertTrue("$split", split!! > 0f)
            reset()
            flyAll(0.5f)
            assertTrue("$split", split!! > 0f)
        }
    }

    @Test
    fun aTrackSurvivesTheDiskAndBelongsToOneCourse() {
        val track = Track(1.05f, listOf(0.5f, 1.05f), List(11) { TrackPoint(Spot(it.toFloat(), 2f, 0f), if (it < 5) 350f else 10f) })
        TrackShelf(folder).save("daily", 7L, track)
        val back = TrackShelf(folder).load("daily", 7L, 2)!!
        assertEquals(track.gateSeconds, back.gateSeconds)
        assertEquals(3.5f, back.at(0.35f)!!.at.x, 1e-4f)
        // Across north the short way.
        assertEquals(360f, back.at(0.45f)!!.yawDeg, 1e-3f)
        assertNull(back.at(1.2f))
        assertNull(TrackShelf(folder).load("daily", 8L, 2))
        assertNull(TrackShelf(folder).load("daily", 7L, 3))
        assertNull(TrackShelf(folder).load("gates_CITY", 0L, 2))
        File(folder, "daily").writeBytes(byteArrayOf(1, 2, 3))
        assertNull(TrackShelf(folder).load("daily", 7L, 2))
    }

    @Test
    fun theSplitSaysWhoIsAhead() {
        assertEquals("−0.8 s", splitLine(-0.8f))
        assertEquals("+1.3 s", splitLine(1.31f))
    }
}
