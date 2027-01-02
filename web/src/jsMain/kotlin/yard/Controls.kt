package yard.drone.web

import android.app.Application
import android.content.Context
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.events.KeyboardEvent
import yard.drone.app.input.PadJob
import yard.drone.app.ui.YardViewModel

/** Shows how to fly with what the pilot has in hand. It changes along when they pick up something else. */
internal class Controls(private val model: YardViewModel, private val device: () -> Device) {
    private val memory = Application().getSharedPreferences("controls", Context.MODE_PRIVATE)
    private val page = Part("controls")
    private val done = Part("controls-on")
    private val sticks = Part("by-sticks")
    private val keys = Part("by-keys")
    private val also = mapOf(Device.KEYS to Part("also-keys"), Device.TOUCH to Part("also-touch"), Device.PAD to Part("also-pad"))
    private val sideways = Part("sideways")
    private var then: (() -> Unit)? = null
    private var listed: String? = null

    var isOpen = false
        private set

    /** Whether this browser has shown the page before. */
    val seen: Boolean get() = memory.getBoolean(SEEN, false)

    init {
        done.tap(::close)
        window.addEventListener("keydown", {
            if (!isOpen || (it as KeyboardEvent).code != "Escape") return@addEventListener
            // Only the page goes away, and not the menu under it as well.
            it.stopImmediatePropagation()
            isOpen = false
            then = null
        }, true)
    }

    /** [then] is what comes after it. Without one it goes back to where it was opened. */
    fun open(then: (() -> Unit)? = null) {
        this.then = then
        isOpen = true
        done.say(if (then != null) "Fly" else "Back")
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        memory.edit().putBoolean(SEEN, true).apply()
        then?.invoke()
        then = null
    }

    fun frame() {
        page.show(isOpen)
        if (!isOpen) return
        val now = device()
        keys.show(now == Device.KEYS)
        sticks.show(now != Device.KEYS)
        sideways.show(now == Device.TOUCH)
        also.forEach { (one, part) -> part.show(one == now) }
        if (now == Device.PAD) listButtons()
    }

    /** The buttons have other names on other gamepads. */
    private fun listButtons() {
        val name = model.controller.pad?.name ?: return
        if (name == listed) return
        listed = name
        val list = also.getValue(Device.PAD).at
        list.textContent = ""
        for ((jobs, words) in BUTTONS) {
            val line = document.createElement("div")
            for (name in jobs.mapNotNull(model.controller::buttonOf)) line.appendChild(document.createElement("kbd")).textContent = name
            line.appendChild(document.createTextNode(words))
            list.appendChild(line)
        }
    }

    private companion object {
        const val SEEN = "seen"
        val BUTTONS = listOf(
            listOf(PadJob.TAKE_OFF) to "Take off, or return home",
            listOf(PadJob.LAND) to "Land here",
            listOf(PadJob.TILT_DOWN, PadJob.TILT_UP) to "Tilt the camera",
            listOf(PadJob.SLOWER, PadJob.FASTER) to "Fly slower or faster",
            listOf(PadJob.VIEW) to "Change the view",
            listOf(PadJob.PHOTO) to "Photo, or start and stop a video",
            listOf(PadJob.CAPTURE) to "Switch photo and video",
            listOf(PadJob.ZOOM) to "Zoom",
            listOf(PadJob.MAP) to "Big map",
            listOf(PadJob.SETTINGS) to "Settings",
            listOf(PadJob.MENU) to "Pause",
        )
    }
}
