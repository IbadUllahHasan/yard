package yard.drone.web

import android.app.Application
import android.content.Context
import kotlinx.browser.window
import yard.drone.app.physics.ParamId
import yard.drone.app.ui.CAMERA_FOV_H_DEGREES
import yard.drone.app.ui.ViewFrom
import yard.drone.app.ui.YardViewModel
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.tan

/** What the pilot can change about the view so that it is easy on their eyes. It is a page of the house menu. */
internal class Comfort(private val model: YardViewModel) {
    private val memory = Application().getSharedPreferences("view", Context.MODE_PRIVATE)
    private val mainPage = Part("menu-main")
    private val page = Part("menu-view")
    private var open = false

    /** How wide the view is along the longer side of the screen, in degrees. A real small drone's camera has 83. */
    private val width = Choice("width", listOf(58f, 70f, CAMERA_FOV_H_DEGREES.toFloat()), usual = 1)

    /** The share of the drone's own turning speed. */
    private val turn = Choice("turn", listOf(0.45f, 0.7f, 1f), usual = 2)
    private val edges = Choice("edges", listOf(false, true), usual = 1)
    private var givenTurn: Double? = null
    private var ownTurn = 0.0

    val darkEdges: Boolean get() = edges.value

    /** What the pilot's own zoom has to be multiplied by to see that wide. */
    val zoom: Float
        get() {
            val own = tan(CAMERA_FOV_H_DEGREES * PI / 360)
            // Held upright, a phone's longer side goes up. Without this, the picture is stretched far out at the top and bottom.
            val across = tan(width.value * PI / 360) * min(1.0, window.innerWidth.toDouble() / window.innerHeight.coerceAtLeast(1))
            return (own / across).toFloat()
        }

    init {
        Part("menu-look").tap { open = true }
        Part("menu-back").tap { open = false }
        // From behind there is something that stays still on the screen, which is easier for everyone at first.
        if (!memory.getBoolean(STARTED, false)) {
            model.selectView(ViewFrom.BEHIND)
            memory.edit().putBoolean(STARTED, true).apply()
        }
    }

    fun frame() {
        // The app's settings are loaded anew with each flight mode, and then they are the drone's own again.
        val params = model.physicsParams
        val now = params.get(ParamId.YAW_RATE)
        if (now != givenTurn) ownTurn = now
        val wanted = ownTurn * turn.value
        if (now != wanted) params.set(ParamId.YAW_RATE, wanted)
        givenTurn = params.get(ParamId.YAW_RATE)

        if (!model.homeMenu) open = false
        mainPage.show(!open)
        page.show(open)
    }

    /** A row of buttons of which one is on. Their ids are the name and their number. */
    private inner class Choice<T>(private val name: String, private val values: List<T>, usual: Int) {
        private val buttons = values.indices.map { Part("$name-$it") }
        private var at = memory.getInt(name, usual).coerceIn(values.indices)
        val value: T get() = values[at]

        init {
            buttons.forEachIndexed { i, it -> it.tap { choose(i) } }
            mark()
        }

        private fun choose(next: Int) {
            at = next
            memory.edit().putInt(name, next).apply()
            mark()
        }

        private fun mark() = buttons.forEachIndexed { i, it ->
            it.mark("on", i == at)
            it.at.setAttribute("aria-pressed", "${i == at}")
        }
    }

    private companion object {
        const val STARTED = "started_behind"
    }
}
