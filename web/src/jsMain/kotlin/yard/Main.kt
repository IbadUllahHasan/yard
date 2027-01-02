package yard.drone.web

import android.app.Application
import android.content.Context
import kotlin.js.Json
import kotlin.js.Promise
import kotlin.math.roundToInt
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.get
import yard.drone.app.physics.Wind
import yard.drone.app.sim.Activity
import yard.drone.app.ui.Daylight
import yard.drone.app.ui.FlightMap
import yard.drone.app.ui.FlightPicture
import yard.drone.app.ui.Mission
import yard.drone.app.ui.Screen
import yard.drone.app.ui.SpeedLevel
import yard.drone.app.ui.ViewFrom
import yard.drone.app.ui.Weather
import yard.drone.app.ui.YardViewModel
import yard.drone.app.ui.tourView

fun main() {
    val sizes = JSON.parse<Json>(document.body!!.dataset["files"]!!)
    Yard(Files(js("Object").keys(sizes).unsafeCast<Array<String>>().associateWith { sizes[it].unsafeCast<Int>() })).start()
}

/** Loads everything while a bar fills, and then flies. */
private class Yard(private val files: Files) {
    /** For trying things out: what stands behind the # in the address, such as #coast-sunset-light. */
    private val wishes = window.location.hash.removePrefix("#").lowercase().split('-').toSet()
    private val bar = Part("bar")
    private var done = 0
    private var count = 1

    fun start() {
        val watch = window.setInterval({ showShare() }, 100)
        files.load().then { startFilament() }.then { it }.then {
            window.clearInterval(watch)
            build()
        }.catch { fail("Yard could not be loaded. Check your connection, then reload the page.", it) }
    }

    /** The files are the first half of the bar, and what is made of them is the second. */
    private fun showShare() = bar.style("transform", "scaleX(${files.share * 0.5f + 0.5f * done / count})")

    private fun fail(words: String, why: Throwable) {
        console.error(why)
        find("loading-text").textContent = words
        find("track").hidden = true
    }

    /** Filament's script would fetch its own code. It is here already, so it gets that. */
    private fun startFilament(): Promise<Unit> = Promise { ready, failed ->
        val page: dynamic = window
        val original = page.Filament
        page.Filament = js("Object").assign({ config: dynamic ->
            config.instantiateWasm = { imports: dynamic, got: dynamic ->
                js("WebAssembly").instantiate(files.memory("filament.wasm"), imports).then(
                    { made: dynamic ->
                        files.drop("filament.wasm")
                        got(made.instance, made.module)
                    },
                    { why: dynamic -> failed(why.unsafeCast<Throwable>()) },
                )
                js("({})")
            }
            original(config)
        }, original)
        page.Filament.init(emptyArray<String>()) { ready(Unit) }
    }

    /** One after the other, with a moment in between in which the bar moves. */
    private fun build() {
        val app = Application()
        // Before the model starts, so that it does not make a map that nobody will see.
        val saved = app.getSharedPreferences("yard", Context.MODE_PRIVATE)
        val wished = FlightMap.entries.firstOrNull { it.label.lowercase() in wishes || it.name.lowercase() in wishes }
        if (wished != null || !saved.contains("map")) saved.edit().putString("map", (wished ?: FlightMap.CITY).name).apply()
        if (wished != null) saved.edit().putString("activity", Activity.FREE.name).apply()
        lateinit var model: YardViewModel
        lateinit var flight: Flight
        lateinit var picture: FlightPicture
        val steps = arrayListOf<() -> Unit>(
            {
                model = YardViewModel(app)
                Daylight.entries.firstOrNull { it.name.lowercase() in wishes }?.let(model::selectLight)
                Weather.entries.firstOrNull { it.name.lowercase() in wishes }?.let(model::selectWeather)
                Wind.entries.firstOrNull { it.name.lowercase() in wishes }?.let(model::selectWind)
            },
            {
                val canvas = find("picture") as HTMLCanvasElement
                picture = FlightPicture.create(app, canvas) { files[it] } ?: throw NoPicture()
                picture.forced = SpeedLevel.entries.firstOrNull { it.name.lowercase() in wishes }?.sharpness
                canvas.addEventListener("webglcontextlost", { fail("The browser took the 3D picture away. Reload the page to go on.", Exception("context lost")); find("loading").hidden = false })
                flight = Flight(model, picture, measures = "fps" in wishes)
            },
        )
        // The picture adds its own once it is there. A sky, a map, its goals and two pictures.
        count = steps.size + 5
        fun next(at: Int) {
            if (at == steps.size) return flight.start()
            try {
                val from = window.performance.now()
                steps[at]()
                if (at == 1) steps += flight.backdrop.steps()
                console.log("Step ${at + 1}: ${(window.performance.now() - from).roundToInt()} ms")
            } catch (why: NoPicture) {
                return fail("This browser cannot show the 3D picture. It needs WebGL 2.", why)
            } catch (why: Throwable) {
                return fail("Yard could not start here. Reload the page to try once more.", why)
            }
            done = at + 1
            showShare()
            window.setTimeout({ next(at + 1) }, 20)
        }
        next(0)
    }

    private class NoPicture : Exception()
}

/** The flight once everything is there: what the pilot does, the model that flies, the picture and the readouts. */
private class Flight(private val model: YardViewModel, private val picture: FlightPicture, private val measures: Boolean) {
    private val welcome = Part("welcome")
    private val newcomer = Part("newcomer")
    private val starts = Part("start")
    private val meter = Part("meter")
    private val controls = Controls(model) { hands.device }
    private val hands = Hands(model, find("left"), find("right"))
    private val words = Words(model) { hands.device }
    val backdrop: Backdrop = Backdrop(model, picture) { draw(window.performance.now()) }
    private val camera = CameraWork(model, picture)
    private val hud = Hud(model, backdrop, camera, words) { hands }
    private val choose = Choose(model, backdrop, words, { hands.device }) { fly { backdrop.whenReady(model::openFlight) } }
    private val settings = Settings(model)
    private val speaker = Speaker(model)
    private var last = 0.0
    private var counted = 0
    private var countedAt = 0.0

    init {
        backdrop.onWorld = MapSheet::see
    }

    fun start() {
        Part("start").tap(model::openChoice)
        Part("known").tap { model.meetPilot(isNew = false) }
        Part("learn").tap { fly { backdrop.to(Mission.TUTORIAL.map) { model.meetPilot(isNew = true) } } }
        Part("menu-controls").tap { controls.open() }
        meter.show(measures)
        document.addEventListener("visibilitychange", {
            if (document.asDynamic().hidden.unsafeCast<Boolean>()) {
                hands.letGo()
                model.onHidden()
                // The app shows its settings then. Here the way on is easier to find.
                if (model.sidebarOpen) model.openHomeMenu()
            } else model.onVisible()
        })
        find("loading").hidden = true
        find("veil").classList.add("open")
        window.requestAnimationFrame(::frame)
    }

    /** Nobody should have to guess on their first flight. After that, the menu has the controls. */
    private fun fly(begin: () -> Unit) {
        if (!controls.seen) return controls.open { takeScreen(); begin() }
        takeScreen()
        begin()
    }

    private fun takeScreen() {
        if (hands.device == Device.KEYS) return
        // On a phone every bit of the screen counts. Not every browser allows this, and then it stays as it is.
        try {
            val page: dynamic = document.documentElement
            page.requestFullscreen?.call(page)?.then({ window.screen.asDynamic().orientation?.lock?.call(window.screen.asDynamic().orientation, "landscape")?.catch { } }, { })
        } catch (_: Throwable) {
        }
    }

    private fun frame(ms: Double) {
        window.requestAnimationFrame(::frame)
        val dt = if (last == 0.0) 0f else ((ms - last) / 1000).toFloat()
        last = ms
        hands.frame(dt.coerceIn(0f, 0.05f))
        backdrop.frame()
        // While another map is made, the flight waits for it.
        if (!backdrop.busy) {
            model.frame(dt)
            camera.frame()
            draw(ms)
        }
        speaker.frame()
        controls.frame()
        welcome.show(model.screen == Screen.WELCOME && !controls.isOpen)
        newcomer.show(!model.knowsPilot)
        starts.show(model.knowsPilot)
        choose.frame()
        settings.frame()
        hud.frame()
        count(ms)
    }

    fun draw(ms: Double) {
        val nanos = (ms * 1_000_000).toLong()
        val flying = model.screen == Screen.FLIGHT
        val above = flying && model.mapOpen
        val eye = if (above) viewOfMap(model) else if (flying) model.eye else tourView(model.map, nanos)
        // From its own camera the drone is not in the picture.
        val drone = model.aircraft.takeIf { !flying || model.viewFrom == ViewFrom.BEHIND }
        picture.draw(
            nanos, eye, model.windSpeed, model.windTowardDeg, drone, model.propSpeed,
            zoom = if (flying && !above) model.zoom else 1f, life = model.lifeAround(eye), held = model.paused,
            ghost = model.ghostFor(eye), hazy = !above,
        )
    }

    /** How smooth it is, for tests. */
    private fun count(ms: Double) {
        if (!measures || ms - countedAt < 1_000) return
        val fps = ((picture.drawn - counted) * 1000 / (ms - countedAt)).roundToInt()
        if (countedAt > 0) meter.say("$fps fps, picture ${picture.step} of ${picture.steps}" + if (picture.now.plain) " (light)" else "")
        counted = picture.drawn
        countedAt = ms
    }
}
