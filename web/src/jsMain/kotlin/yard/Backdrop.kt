package yard.drone.web

import kotlinx.browser.window
import yard.drone.app.sim.Activity
import yard.drone.app.ui.BuiltWorld
import yard.drone.app.ui.Course
import yard.drone.app.ui.Daylight
import yard.drone.app.ui.FlightMap
import yard.drone.app.ui.FlightPicture
import yard.drone.app.ui.Mission
import yard.drone.app.ui.ScenePainter
import yard.drone.app.ui.Sky
import yard.drone.app.ui.Weather
import yard.drone.app.ui.YardViewModel
import yard.drone.app.ui.airOf
import yard.drone.app.ui.builtWorld
import yard.drone.app.ui.goalParts
import yard.drone.app.ui.lampParts
import yard.drone.app.ui.meshParts
import yard.drone.app.ui.waterParts

/**
 * Keeps the 3D picture in step with the map, the light and the goals that the model has. A browser works out a map on the
 * same thread that draws, so the picture goes dark and says so first. Only the maps that somebody picks are made.
 */
internal class Backdrop(private val model: YardViewModel, private val picture: FlightPicture, private val draw: () -> Unit) {
    private data class Goals(val map: FlightMap, val course: Course, val activity: Activity, val mission: Mission?)

    private val veil = Part("veil")
    private val words = Part("busy")
    private val waiting = ArrayList<() -> Unit>()
    private var air: Pair<Daylight, Weather>? = null
    private var goals: Goals? = null
    private var goal = -1

    /** What is on the screen, or null before the first one. */
    var map: FlightMap? = null
        private set
    var busy = false
        private set

    /** Hears about each map that comes up. */
    var onWorld: (BuiltWorld) -> Unit = {}

    private val wantedAir get() = model.lightNow to model.weatherNow

    /** The work that is still to do, in pieces. The page can show in between that it goes on. */
    fun steps(): List<() -> Unit> = buildList {
        if (air != wantedAir) add {
            val (light, weather) = wantedAir
            val next = airOf(light, weather)
            picture.painter.showSky(next, Sky.picture(ScenePainter.SKY_SIZE, next), Sky.picture(ScenePainter.REFLECTION_SIZE, next))
            air = light to weather
        }
        if (map != model.map) add {
            val world = builtWorld(model.map)
            picture.painter.show(meshParts(world), waterParts(world), lampParts(world), world.waterLevel, world.mirrorHeight)
            map = model.map
            onWorld(world)
        }
        add(::showGoals)
        // The first pictures take the longest, so they are drawn while nobody can see them.
        add { draw() }
        add { draw() }
    }

    private fun showGoals() {
        val wanted = Goals(model.map, model.course, model.activity, model.mission.takeIf { model.activity == Activity.SCHOOL })
        if (wanted != goals) {
            picture.painter.showGoals(goalParts(model.map, model.course, model.activity, model.mission))
            goals = wanted
            goal = -1
        }
        if (goal == model.nextGoal) return
        goal = model.nextGoal
        picture.painter.markGoal(goal)
    }

    /** Does [act], which goes on to [next]. */
    fun to(next: FlightMap, act: () -> Unit) {
        if (busy) return Unit.also { waiting += { to(next, act) } }
        if (next == map) return act()
        close("Getting the ${placeName(next)} ready", act)
    }

    /** Does [act] once the picture is there. */
    fun whenReady(act: () -> Unit) {
        if (busy) waiting += act else act()
    }

    fun frame() {
        if (busy) return
        if (map != model.map || air != wantedAir) close(if (map != model.map) "Getting the ${placeName(model.map)} ready" else "") {} else showGoals()
    }

    private fun close(what: String, act: () -> Unit) {
        busy = true
        words.say(what)
        words.show(what.isNotEmpty())
        veil.mark("open", false)
        window.setTimeout({
            attempt(act)
            next(steps())
        }, CLOSES_MS)
    }

    private fun next(steps: List<() -> Unit>) {
        if (steps.isNotEmpty()) {
            attempt(steps.first())
            window.setTimeout({ next(steps.drop(1)) }, BREATH_MS)
            return
        }
        busy = false
        words.show(false)
        veil.mark("open", true)
        while (!busy && waiting.isNotEmpty()) waiting.removeAt(0)()
    }

    /** Whatever goes wrong in one of them, the page has to come back. */
    private fun attempt(act: () -> Unit) = try {
        act()
    } catch (why: Throwable) {
        console.error(why)
    }

    private companion object {
        /** As long as the veil takes, and a moment for the words to be seen. */
        const val CLOSES_MS = 220
        const val BREATH_MS = 20
    }
}

internal fun placeName(map: FlightMap) = if (map == FlightMap.NEIGHBOURHOOD) "houses" else map.label.lowercase()
