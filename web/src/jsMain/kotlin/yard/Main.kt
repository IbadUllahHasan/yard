package yard.drone.web

import android.app.Application
import android.content.Context
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.get
import yard.drone.app.physics.Wind
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.Activity
import yard.drone.app.ui.Daylight
import yard.drone.app.ui.FlightMap
import yard.drone.app.ui.FlightPicture
import yard.drone.app.ui.ScenePainter
import yard.drone.app.ui.Screen
import yard.drone.app.ui.Sky
import yard.drone.app.ui.SpeedLevel
import yard.drone.app.ui.ViewFrom
import yard.drone.app.ui.Weather
import yard.drone.app.ui.YardViewModel
import yard.drone.app.ui.airOf
import yard.drone.app.ui.builtWorld
import yard.drone.app.ui.lampParts
import yard.drone.app.ui.meshParts
import yard.drone.app.ui.tourView
import yard.drone.app.ui.waterParts
import kotlin.js.Json
import kotlin.js.Promise
import kotlin.math.roundToInt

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
        val make = page.Filament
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
            make(config)
        }, make)
        page.Filament.init(emptyArray<String>()) { ready(Unit) }
    }

    /** One after the other, with a moment in between in which the bar moves. */
    private fun build() {
        val app = Application()
        val model = YardViewModel(app)
        model.selectActivity(Activity.FREE)
        model.selectMap(FlightMap.entries.firstOrNull { it.label.lowercase() in wishes || it.name.lowercase() in wishes } ?: FlightMap.CITY)
        model.selectLight(Daylight.entries.firstOrNull { it.name.lowercase() in wishes } ?: Daylight.DAY)
        model.selectWeather(Weather.entries.firstOrNull { it.name.lowercase() in wishes } ?: Weather.CLEAR)
        model.selectWind(Wind.entries.firstOrNull { it.name.lowercase() in wishes } ?: Wind.CALM)
        val air = airOf(model.lightNow, model.weatherNow)
        val world = builtWorld(model.map)
        lateinit var flight: Flight
        lateinit var picture: FlightPicture
        val steps = listOf<() -> Unit>(
            {
                val canvas = find("picture") as HTMLCanvasElement
                picture = FlightPicture.create(app, canvas) { files[it] } ?: throw NoPicture()
                picture.forced = SpeedLevel.entries.firstOrNull { it.name.lowercase() in wishes }?.sharpness
                canvas.addEventListener("webglcontextlost", { fail("The browser took the 3D picture away. Reload the page to go on.", Exception("context lost")); find("loading").hidden = false })
            },
            { picture.painter.showSky(air, Sky.picture(ScenePainter.SKY_SIZE, air), Sky.picture(ScenePainter.REFLECTION_SIZE, air)) },
            { picture.painter.show(meshParts(world), waterParts(world), lampParts(world), world.waterLevel, world.mirrorHeight) },
            { flight = Flight(model, picture, measures = "fps" in wishes).also { it.hud.see(world) } },
            // The first pictures take the longest, so they are drawn while nobody can see them.
            { flight.draw(window.performance.now()) },
            { flight.draw(window.performance.now() + 50) },
        )
        count = steps.size
        fun next(at: Int) {
            if (at == steps.size) return flight.start()
            try {
                val from = window.performance.now()
                steps[at]()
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
    private val meter = Part("meter")
    private val controls = Controls(model) { hands.device }
    private val hands: Hands = Hands(model, find("left"), find("right"), onMain = ::pressMain)
    private val calm = CalmCamera()
    private val edges = Part("edges")
    private val edgesButton = Part("menu-edges")
    private val memory = Application().getSharedPreferences("view", Context.MODE_PRIVATE)
    private var edgesOn = memory.getBoolean(EDGES, true)

    /** What the pilot sees from. It is the model's own, only calmer. */
    private var eye: AircraftState = model.eye
    val hud = Hud(model, { eye }) { hands }
    private var last = 0.0
    private var counted = 0
    private var countedAt = 0.0

    fun start() {
        // Nobody should have to guess on their first flight. After that, the menu has it.
        Part("fly").tap { if (controls.seen) fly() else controls.open(then = ::fly) }
        Part("menu-controls").tap { controls.open() }
        edgesButton.tap {
            edgesOn = !edgesOn
            memory.edit().putBoolean(EDGES, edgesOn).apply()
        }
        meter.show(measures)
        document.addEventListener("visibilitychange", {
            if (document.asDynamic().hidden.unsafeCast<Boolean>()) {
                hands.letGo()
                model.onHidden()
            } else model.onVisible()
        })
        find("loading").hidden = true
        find("veil").classList.add("open")
        window.requestAnimationFrame(::frame)
    }

    private fun fly() {
        model.openFlight()
        if (hands.device == Device.KEYS) return
        // On a phone every bit of the screen counts. Not every browser allows this, and then it stays as it is.
        try {
            val page: dynamic = document.documentElement
            page.requestFullscreen?.call(page)?.then({ window.screen.asDynamic().orientation?.lock?.call(window.screen.asDynamic().orientation, "landscape")?.catch { } }, { })
        } catch (_: Throwable) {
        }
    }

    /** What the lowest button of a gamepad does where there is something to choose. */
    private fun pressMain() {
        if (controls.isOpen) controls.close() else if (model.screen != Screen.FLIGHT) model.openFlight() else if (model.homeMenu) model.closeHomeMenu()
    }

    private fun frame(ms: Double) {
        window.requestAnimationFrame(::frame)
        val dt = if (last == 0.0) 0f else ((ms - last) / 1000).toFloat()
        last = ms
        hands.frame(dt.coerceIn(0f, 0.05f))
        model.frame(dt)
        // The trial has no settings and no big map. What would open them pauses instead.
        if (model.sidebarOpen || model.mapOpen) model.openHomeMenu()
        look(dt)
        draw(ms)
        controls.frame()
        welcome.show(model.screen != Screen.FLIGHT && !controls.isOpen)
        hud.frame()
        count(ms)
    }

    /** Only the drone's own camera needs this. The one behind it swings softly already. */
    private fun look(dt: Float) {
        val through = model.screen == Screen.FLIGHT && model.viewFrom == ViewFrom.CAMERA
        if (!through) calm.forget()
        if (!through) eye = model.eye else if (!model.paused || calm.isNew) eye = calm.follow(dt.coerceIn(0f, 0.05f), model.eye)
        val dark = if (edgesOn && through) calm.edges else 0f
        edges.show(dark > 0f)
        edges.style("opacity", "${(dark * 50).roundToInt() / 50f}")
        edgesButton.say("Darker edges in turns: ${if (edgesOn) "On" else "Off"}")
    }

    fun draw(ms: Double) {
        val nanos = (ms * 1_000_000).toLong()
        val flying = model.screen == Screen.FLIGHT
        val eye = if (flying) this.eye else tourView(model.map, nanos)
        // From its own camera the drone is not in the picture.
        val drone = model.aircraft.takeIf { !flying || model.viewFrom == ViewFrom.BEHIND }
        picture.draw(
            nanos, eye, model.windSpeed, model.windTowardDeg, drone, model.propSpeed,
            zoom = if (flying) model.zoom else 1f, life = model.lifeAround(eye), held = model.paused,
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

    private companion object {
        const val EDGES = "dark_edges"
    }
}
