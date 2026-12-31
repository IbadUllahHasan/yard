package yard.drone.app.ui

import android.app.Application
import android.content.SharedPreferences
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import yard.drone.app.physics.PhysicsMode
import yard.drone.app.physics.PhysicsParams
import yard.drone.app.physics.ObstacleKind
import yard.drone.app.physics.Simulator
import yard.drone.app.physics.Sticks
import yard.drone.app.physics.Wind
import yard.drone.app.protocol.Axes
import yard.drone.app.sim.Activity
import yard.drone.app.sim.AutoShot
import yard.drone.app.sim.Place
import yard.drone.app.sim.ShotPath
import yard.drone.app.sim.ShotPilot
import java.util.Date
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

class CameraTest {
    private val store = HashMap<String, Any?>()
    private var now = 0L

    private fun yard(map: FlightMap = FlightMap.NEIGHBOURHOOD) = YardViewModel(object : Application() {
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = FlightSettingsTest.MapPrefs(store)
    }).also {
        it.selectMap(map)
        it.openFlight()
    }

    private fun YardViewModel.run(seconds: Double, until: () -> Boolean = { false }) {
        repeat((seconds / 0.05).toInt()) {
            if (until()) return
            now += 50L
            frame(0.05f, now)
        }
    }

    /** In the air over the pad, with the camera on the ground ahead. */
    private fun up(map: FlightMap = FlightMap.NEIGHBOURHOOD, height: Float = 25f, tilt: Float = -50f) = yard(map).also { model ->
        model.takeOff()
        model.run(5.0)
        model.onTouch(Axes.center().copy(leftY = 1f))
        model.run(30.0) { model.aircraft.y > height }
        model.onTouch(Axes.center())
        model.run(3.0)
        model.tiltCamera(tilt)
        assertEquals(Stage.FLYING, model.stage)
    }

    @Test
    fun eachShotFliesItsPathWithTheSubjectInTheMiddleInEveryModeAndWind() {
        for (mode in listOf(PhysicsMode.CINE, PhysicsMode.NORMAL, PhysicsMode.SPORT)) for (wind in Wind.entries) for (shot in AutoShot.entries) {
            val params = PhysicsParams(mode)
            wind.applyTo(params)
            val simulator = Simulator(params)
            simulator.adoptCamera(0f, 20f, 0f, 0f)
            val path = ShotPath.plan(shot, Place(0.0, 18.0, 2.0), simulator.state, params) { true }!!
            val pilot = ShotPilot(path)
            val sticks = Sticks()
            var tilt = -45f
            while (!pilot.done) {
                tilt = pilot.steer(0.02, simulator.state, params, tilt, sticks)
                simulator.step(0.02, sticks)
                val state = simulator.state
                val at = path.at(pilot.time)
                val off = sqrt(square(state.x - at.east) + square(state.y - at.north) + square(state.z - at.up))
                assertTrue("$mode $wind $shot is $off m off at ${pilot.time}", off < if (mode == PhysicsMode.CINE) 1.5 else 1.0)
                val way = Math.toDegrees(atan2(0.0 - state.x, 18.0 - state.y) - state.psi)
                val aside = abs(Math.toDegrees(atan2(sin(Math.toRadians(way)), cos(Math.toRadians(way)))))
                assertTrue("$mode $wind $shot looks $aside degrees past it at ${pilot.time}", aside < 6.0)
                val down = Math.toDegrees(atan2(2.0 - state.z, hypot(state.x, state.y - 18.0)))
                assertTrue("$mode $wind $shot tilts $tilt, not $down", abs(tilt - down) < 5.0)
            }
            val end = path.at(path.seconds)
            when (shot) {
                AutoShot.CIRCLE -> assertEquals(0.0, hypot(end.east, end.north), 1e-6)
                AutoShot.ROCKET -> assertEquals(55.0, end.up, 1e-6)
                AutoShot.PULL_AWAY -> assertTrue(end.north < -29.0 && end.up > 39.0)
                AutoShot.SPIRAL -> assertTrue(end.north < -13.0 && end.up > 31.0)
            }
        }
    }

    private fun square(value: Double) = value * value

    @Test
    fun aShotFilmsItselfAndLeavesTheDroneHovering() {
        val model = up()
        assertTrue(model.canShoot)
        model.toggleShotMenu()
        assertTrue(model.shotMenu)
        model.startShot(AutoShot.CIRCLE)
        assertEquals(AutoShot.CIRCLE, model.autoShot)
        assertFalse(model.shotMenu)
        assertTrue(model.filming)
        val length = model.shotSeconds
        model.run(90.0) { model.autoShot == null }
        assertNull(model.autoShot)
        assertFalse(model.filming)
        assertEquals(length.toFloat(), model.filmSeconds, 1.5f)
        model.run(3.0)
        assertEquals(Stage.FLYING, model.stage)
        assertTrue(hypot(model.aircraft.vx, model.aircraft.vz) < 0.3f)
    }

    @Test
    fun movingAStickTakesOverAndKeepsTheFilmSoFar() {
        val model = up()
        model.startShot(AutoShot.ROCKET)
        model.run(3.0)
        assertNotNull(model.autoShot)
        model.onTouch(Axes.center().copy(rightY = -0.6f))
        model.run(0.1)
        assertNull(model.autoShot)
        assertFalse(model.filming)
        // A film that was running before goes on.
        model.onTouch(Axes.center())
        model.run(2.0)
        model.selectCapture(Capture.VIDEO)
        model.pressShutter()
        model.startShot(AutoShot.PULL_AWAY)
        model.toggleReturnHome()
        assertNull(model.autoShot)
        assertTrue(model.filming)
    }

    @Test
    fun shotsNeedSomethingToFilmAndRoomToFly() {
        val model = up(height = 6f, tilt = 0f)
        // Level, and over the roofs: only sky.
        model.tiltCamera(0f)
        model.startShot(AutoShot.CIRCLE)
        val sky = model.notice
        // Straight down is too close to circle.
        model.tiltCamera(-90f)
        model.startShot(AutoShot.CIRCLE)
        assertNull(model.autoShot)
        assertEquals("Too close to fly around that. Back off a little.", model.notice)
        assertFalse(model.filming)
        assertTrue(sky == null || sky.startsWith("Point the camera") || sky.startsWith("Something"))
        model.allowCoasting(true)
        model.startShot(AutoShot.ROCKET)
        assertNull(model.autoShot)
        assertTrue(model.notice!!.contains("ATTI"))
    }

    @Test
    fun aMessageStaysUpWhileThePhoneStalls() {
        val model = yard()
        model.takeOff()
        model.run(8.0)
        model.tiltCamera(0f)
        var now = 1_000_000L
        model.frame(0.02f, now)
        model.startShot(AutoShot.CIRCLE)
        assertTrue(model.notice != null)
        now += 9_000
        model.frame(0.02f, now)
        assertTrue("gone before anyone saw it", model.notice != null)
        repeat(400) { now += 20; model.frame(0.02f, now) }
        assertNull(model.notice)
    }

    @Test
    fun noShotEverFliesIntoAnythingOnAnyMap() {
        var flown = 0
        for (map in FlightMap.entries) {
            val model = yard(map)
            model.selectWind(Wind.GUSTY)
            for (way in 0 until 4) for (shot in AutoShot.entries) {
                model.reset()
                model.takeOff()
                model.run(4.0)
                // Up over the trees, a turn, and some way out.
                model.onTouch(Axes.center().copy(leftY = 1f))
                model.run(30.0) { model.aircraft.y > 14f + 5f * way }
                model.onTouch(Axes.center().copy(leftX = 0.7f))
                model.run(0.6 + 1.9 * way)
                model.onTouch(Axes.center().copy(rightY = 0.7f))
                model.run(5.0) { model.stage == Stage.CRASHED }
                model.onTouch(Axes.center())
                model.run(2.0)
                if (model.stage != Stage.FLYING) continue
                model.tiltCamera(-32f)
                model.startShot(shot)
                if (model.autoShot == null) continue
                model.run(120.0) { model.autoShot == null }
                assertNull(model.autoShot)
                assertEquals("$map $way $shot", Stage.FLYING, model.stage)
                assertNull("$map $way $shot", model.notice)
                flown++
            }
        }
        assertTrue("only $flown shots had room", flown >= 30)
    }

    @Test
    fun theMiddleOfAHouseIsFilmedAndNotItsWall() {
        val world = builtWorld(FlightMap.NEIGHBOURHOOD)
        val house = world.obstacles.first { it.kind == ObstacleKind.HOUSE }
        val east = (house.extent.minEast + house.extent.maxEast) / 2.0
        val north = (house.extent.minNorth + house.extent.maxNorth) / 2.0
        val eye = Place(east + 1.0, north - 25.0, house.extent.maxUp + 12.0)
        val tilt = Math.toDegrees(atan2(house.extent.maxUp - 0.5 - eye.up, 25.0))
        val subject = ShotPath.subject(eye, 0.0, tilt, listOf(house), world.terrain)!!
        assertEquals(east, subject.east, 1e-6)
        assertEquals(north, subject.north, 1e-6)
    }

    @Test
    fun theShutterTakesPhotosAndStartsAndStopsVideos() {
        val model = yard()
        model.pressShutter()
        assertEquals(1, model.photosAsked)
        assertEquals(1f, model.blink, 0f)
        model.selectCapture(Capture.VIDEO)
        model.pressShutter()
        assertTrue(model.filming)
        assertEquals(1, model.photosAsked)
        model.run(2.0)
        assertEquals(2f, model.filmSeconds, 0.01f)
        // The open settings hold it, and nothing is taken there.
        model.openSidebar()
        model.run(2.0)
        assertEquals(2f, model.filmSeconds, 0.01f)
        model.pressShutter()
        assertTrue(model.filming)
        model.closeSidebar()
        model.pressShutter()
        assertFalse(model.filming)
        model.pressShutter()
        model.onHidden()
        assertFalse(model.filming)
        model.onVisible()
        model.pressShutter()
        model.reset()
        assertFalse(model.filming)
    }

    @Test
    fun aCrashStaysOnTheFilm() {
        val model = up(height = 4f)
        model.selectCapture(Capture.VIDEO)
        model.pressShutter()
        model.onTouch(Axes.center().copy(rightX = 1f, leftX = 0.2f))
        model.run(60.0) { model.stage == Stage.CRASHED }
        assertEquals(Stage.CRASHED, model.stage)
        assertTrue(model.filming)
        model.run(10.0) { model.summary != null }
        assertFalse(model.filming)
    }

    @Test
    fun zoomGoesToFourAndBackAndTheMarksFollowIt() {
        val model = yard()
        val seen = (0..3).map { model.zoomTo.also { model.nextZoom() } }
        assertEquals(listOf(1f, 2f, 4f, 1f), seen)
        model.run(2.0)
        assertEquals(2f, model.zoom, 0.01f)
        assertEquals(CAMERA_FOV_H_RADIANS, fovAt(1f), 1e-9)
        // Twice as large: what was a quarter of the way to the edge is now halfway.
        assertEquals(kotlin.math.tan(fovAt(1f) / 2) / 2, kotlin.math.tan(fovAt(2f) / 2), 1e-9)
        assertEquals(WaterMirror.lens(2.0)[0] * 4, WaterMirror.lens(2.0, 4.0)[0], 1e-9)
        model.reset()
        assertEquals(1f, model.zoom, 0f)
    }

    @Test
    fun lessonsAndRacesHaveNoAutomaticShots() {
        val model = yard()
        model.selectActivity(Activity.GATES)
        model.takeOff()
        model.run(5.0)
        assertFalse(model.canShoot)
        model.startShot(AutoShot.ROCKET)
        assertNull(model.autoShot)
    }

    @Test
    fun picturesKeepTheShapeOfTheScreen() {
        assertEquals(PictureSize(1920, 896), filmSize(3088, 1440))
        assertEquals(PictureSize(1920, 1088), filmSize(1920, 1080))
        for ((w, h) in listOf(3088 to 1440, 2340 to 1080, 1170 to 540, 2176 to 1812, 800 to 480)) {
            val film = filmSize(w, h)
            assertTrue("$film", film.width % 16 == 0 && film.height % 16 == 0 && film.width <= 1920 && film.height <= 1088)
            assertEquals(w.toFloat() / h, film.width.toFloat() / film.height, 0.06f)
            val photo = photoSize(w, h)
            assertTrue("$photo", photo.width.toLong() * photo.height <= 10_010_000L && photo.width >= 3000)
            assertEquals(w.toFloat() / h, photo.width.toFloat() / photo.height, 0.002f)
            val (left, top, wide, high) = middleOf(w, h, film)
            assertTrue(left >= 0 && top >= 0 && left + wide <= w && top + high <= h)
            assertEquals(film.width.toFloat() / film.height, wide.toFloat() / high, 0.01f)
        }
        assertArrayEquals(intArrayOf(0, 0, 1920, 1080), middleOf(1920, 1080, PictureSize(1920, 1080)))
        assertEquals("Yard_", CameraRoll.fileName(true, Date(0)).take(5))
        assertTrue(CameraRoll.fileName(false, Date(0)).endsWith(".jpg"))
    }
}
