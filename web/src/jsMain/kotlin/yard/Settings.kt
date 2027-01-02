package yard.drone.web

import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.asList
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.FileReader
import yard.drone.app.audio.Loudness
import yard.drone.app.physics.PhysicsMode
import yard.drone.app.physics.StickFeel
import yard.drone.app.physics.Wind
import yard.drone.app.sim.Activity
import yard.drone.app.ui.Daylight
import yard.drone.app.ui.Progress
import yard.drone.app.ui.Stage
import yard.drone.app.ui.Units
import yard.drone.app.ui.Weather
import yard.drone.app.ui.YardViewModel

/** Slides in over the right side of the flight, which waits. What belongs to the flight itself is behind the house, and only there. */
internal class Settings(private val model: YardViewModel) {
    private enum class Tab(val label: String) { WORLD("World"), FLYING("Flying"), APP("App") }

    private val page = Part("settings")
    private val waits = Part("settings-waits")
    private val tabs = Redrawn(find("settings-tabs"), ::fillTabs)
    private val body = Redrawn(find("settings-body"), ::fill)
    private val file = document.createElement("input") as HTMLInputElement
    private var tab = Tab.WORLD

    /** What became of the progress file. */
    private var said: String? = null

    init {
        Part("settings-back").tap(::close)
        // A tap beside it closes it too.
        page.at.addEventListener("click", { if (it.target === page.at) close() })
        file.type = "file"
        file.accept = ".txt,text/plain"
        file.addEventListener("change", { load() })
    }

    private fun close() {
        said = null
        model.closeSidebar()
    }

    fun frame() {
        page.show(model.sidebarOpen)
        if (!model.sidebarOpen) return
        waits.show(model.stage != Stage.PARKED)
        tabs.show(tab)
        body.show(listOf(tab, model.activity, model.wind, model.light, model.weather, model.stickFeel, model.ghosts, model.physicsMode, model.loudness, model.units, said))
    }

    private fun fillTabs(at: HTMLElement) {
        for (one in Tab.entries) button(at, if (one == tab) "on" else "", one.label) { tab = one }
    }

    private fun fill(at: HTMLElement) = when (tab) {
        Tab.WORLD -> world(at)
        Tab.FLYING -> flying(at)
        Tab.APP -> app(at)
    }

    private fun world(at: HTMLElement) {
        // A lesson brings its own wind, and today's challenge its light too.
        if (model.activity != Activity.DAILY) choice(at, "Light", Daylight.entries, model.light, { it.label }, model::selectLight)
        if (model.setsItsOwnScene) {
            val whose = if (model.activity == Activity.DAILY) "Today's challenge brings its own light, wind and weather, the same for everyone." else "Each lesson brings its own wind, and is flown in clear air."
            make("p", "quiet", whose, at)
            return
        }
        choice(at, "Weather", Weather.entries, model.weather, { it.label }, model::selectWeather)
        choice(at, "Wind", Wind.entries, model.wind, { it.label }, model::selectWind)
    }

    private fun flying(at: HTMLElement) {
        choice(at, "Stick feel", StickFeel.entries, model.stickFeel, { it.label }, model::selectStickFeel)
        if (model.activity == Activity.GATES || model.activity == Activity.DAILY) {
            choice(at, "Your best race", listOf(true, false), model.ghosts, { if (it) "Flies along" else "Hidden" }, model::selectGhosts)
        }
        choice(at, "ATTI mode", listOf(false, true), model.physicsMode == PhysicsMode.ATTI, { if (it) "On" else "Off" }, model::allowCoasting)
        make("p", "quiet", "ATTI has no position hold. The drone coasts, and drifts with the wind.", at)
    }

    private fun app(at: HTMLElement) {
        choice(at, "Sound", Loudness.entries, model.loudness, { it.label }, model::selectLoudness)
        choice(at, "Units", Units.entries, model.units, { it.label }, model::selectUnits)
        val row = make("div", "choice", into = at)
        make("span", "", "Stars and best results", row)
        button(row, "chip", "Save to a file") {
            Saving.save(Blob(arrayOf(model.progress()), BlobPropertyBag("text/plain")), "yard-progress.txt") { said = if (it) "Saved in your downloads." else "The file was not saved." }
        }
        button(row, "chip", "Load a file") { file.click() }
        make("p", "quiet", said ?: "They stay in this browser. A file keeps them safe, or takes them to another device or the Android app.", at)
    }

    private fun load() {
        val picked = file.files?.asList()?.firstOrNull() ?: return
        val reader = FileReader()
        reader.onload = {
            said = if (model.addProgress(reader.result.unsafeCast<String>())) "Loaded. The better results were kept." else "That is not a Yard progress file."
            file.value = ""
            Unit
        }
        // No longer than a file of Yard's can be.
        reader.readAsText(picked.slice(0, Progress.MOST_CHARS))
    }
}
