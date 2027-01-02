package yard.drone.web

import android.app.Application
import android.content.Context
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import yard.drone.app.physics.Wind
import yard.drone.app.sim.Activity
import yard.drone.app.ui.Daily
import yard.drone.app.ui.Daylight
import yard.drone.app.ui.FlightMap
import yard.drone.app.ui.Grade
import yard.drone.app.ui.Mission
import yard.drone.app.ui.Screen
import yard.drone.app.ui.Weather
import yard.drone.app.ui.YardViewModel
import yard.drone.app.ui.mapLine
import yard.drone.app.ui.starLine
import yard.drone.app.ui.stars

/** The second screen: what to fly, where, and in which weather. */
internal class Choose(private val model: YardViewModel, private val backdrop: Backdrop, private val words: Words, private val device: () -> Device, onFly: () -> Unit) {
    private val page = Part("choose")
    private val tabs = Redrawn(find("choose-tabs"), ::fillTabs)
    private val body = Redrawn(find("choose-body"), ::fill)
    private val settings = Application().getSharedPreferences("yard", Context.MODE_PRIVATE)

    init {
        Part("choose-back").tap(model::openWelcome)
        Part("choose-fly").tap(onFly)
    }

    fun frame() {
        page.show(model.screen == Screen.CHOOSE)
        if (model.screen != Screen.CHOOSE) return
        tabs.show(model.activity)
        body.show(
            listOf(
                model.activity, model.map, model.wind, model.light, model.weather, model.mission, model.starCount(), model.daily.day, model.dailyBest, model.dailyStreak,
                device(), model.best(model.activity), model.activity == Activity.DAILY && backdrop.map == model.daily.map,
            ),
        )
    }

    private fun fillTabs(at: HTMLElement) {
        for (activity in listOf(Activity.DAILY, Activity.SCHOOL, Activity.FREE, Activity.GATES, Activity.LANDING)) {
            val on = activity == model.activity
            button(at, if (on) "on" else "", if (activity == Activity.LANDING) "Landing" else activity.label) {
                backdrop.to(mapOf(activity)) { model.selectActivity(activity) }
            }.setAttribute("aria-pressed", "$on")
        }
    }

    /** Where the model will go for this. It has to be known before, because a new map takes a moment. */
    private fun mapOf(activity: Activity): FlightMap = when (activity) {
        model.activity -> model.map
        Activity.SCHOOL -> (Mission.entries.firstOrNull { model.isOpen(it) && !model.isDone(it) } ?: Mission.TUTORIAL).map
        Activity.DAILY -> model.daily.map
        else -> settings.getString("map", null).let { name -> FlightMap.entries.firstOrNull { it.name == name } } ?: FlightMap.NEIGHBOURHOOD
    }

    private fun fill(at: HTMLElement) = when (model.activity) {
        Activity.SCHOOL -> school(at)
        Activity.DAILY -> today(at)
        else -> places(at)
    }

    private fun places(at: HTMLElement) {
        val cards = make("div", "maps", into = at)
        for (map in FlightMap.entries) {
            val card = button(cards, if (map == model.map) "map on" else "map", "", map.label) { backdrop.to(map) { model.selectMap(map) } }
            card.setAttribute("aria-pressed", "${map == model.map}")
            val picture = make("img", into = card)
            picture.setAttribute("src", "${map.label.lowercase()}.webp")
            picture.setAttribute("alt", "")
            make("span", "", map.label, card)
        }
        make("p", "line", mapLine(model.map, model.activity, model.best(model.activity)), at)
        choice(at, "Wind", Wind.entries, model.wind, { it.label }, model::selectWind)
        choice(at, "Light", Daylight.entries, model.light, { it.label }, model::selectLight)
        choice(at, "Weather", Weather.entries, model.weather, { it.label }, model::selectWeather)
    }

    private fun today(at: HTMLElement) {
        val daily = model.daily
        val best = model.dailyBest
        val card = make("div", "today", into = at)
        val map = make("canvas", into = card) as HTMLCanvasElement
        map.width = MAP_SIDE
        map.height = MAP_SIDE
        if (backdrop.map == daily.map) drawCourse(map.pen(), daily, MAP_SIDE.toDouble())
        val text = make("div", into = card)
        make("h3", "", daily.title, text)
        make("p", "", "${daily.about}.", text)
        make("p", "quiet", "${Daily.GATES} gates, then a landing on the pad. Everyone gets the same flight today, and a new one tomorrow.", text)
        make("p", "gold", if (best == null) "Not flown yet today." else "Your best today: $best points", text)
        if (model.dailyStreak > 1) make("p", "", "${model.dailyStreak} days in a row", text)
    }

    private fun school(at: HTMLElement) {
        val total = model.starCount()
        make("p", "line", "${model.mission.title}. ${words.of(model.mission.about)}", at)
        if (model.mission.graded) make("p", "quiet", words.of(starLine(model.mission)), at)
        for (grade in Grade.entries) {
            make("h3", "", if (grade == Grade.EMERGENCY || grade == Grade.JOB) "${grade.label}: you have $total ★" else grade.label, at)
            val list = make("div", "missions", into = at)
            for (mission in Mission.entries.filter { it.grade == grade }) {
                val open = model.isOpen(mission)
                val on = mission == model.mission
                val row = button(list, if (on) "chip on" else "chip", "", mission.name) { backdrop.to(mission.map) { model.selectMission(mission) } }
                if (!open) row.setAttribute("disabled", "")
                row.setAttribute("aria-pressed", "$on")
                make("span", "", mission.title, row)
                make("small", "", when {
                    !open -> "needs ${mission.needs} ★"
                    mission.graded -> stars(model.starsOf(mission))
                    model.isDone(mission) -> "Done"
                    else -> ""
                }, row)
            }
        }
    }

    private companion object {
        /** Twice as many pixels as it takes up. */
        const val MAP_SIDE = 320
    }
}
