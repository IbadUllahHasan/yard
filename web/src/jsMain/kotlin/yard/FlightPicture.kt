package yard.drone.app.ui

import android.content.Context
import com.google.android.filament.Engine
import com.google.android.filament.SwapChain
import kotlinx.browser.window
import org.w3c.dom.HTMLCanvasElement
import yard.drone.app.sim.AircraftState
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * Shows the flight picture on a canvas that lies under the readouts, and keeps an eye on how fast it goes.
 * This is what FlightScene is in the app.
 */
internal class FlightPicture private constructor(context: Context, private val engine: Engine, private val canvas: HTMLCanvasElement, load: (String) -> ByteBuffer) {
    val painter = ScenePainter(engine, load)
    private val chain: SwapChain = engine.createSwapChain()

    /** Where Auto was the last time, so that it does not start with a struggle. */
    private val memory = context.getSharedPreferences("picture", Context.MODE_PRIVATE)
    private val auto = AutoSharpness(AutoSharpness.STEPS, memory.getInt(AUTO_STEP, 0))

    /** For tests, whatever Auto thinks. */
    var forced: Sharpness? = null
        set(value) {
            field = value
            apply()
        }

    /** How the picture is drawn now. */
    var now = auto.now
        private set

    /** Which of Auto's pictures this is, from 1, and how many there are. */
    val step: Int get() = auto.step + 1
    val steps: Int get() = AutoSharpness.STEPS.size
    private var lastNanos = 0L
    private var firstNanos = 0L

    /** Counts what has been put on the screen. */
    var drawn = 0
        private set

    init {
        apply()
    }

    private fun apply() {
        now = forced ?: auto.now
        painter.use(now)
        lastNanos = 0L
    }

    private fun watch(gapMs: Float) {
        if (forced != null || !auto.frame(gapMs)) return
        memory.edit().putInt(AUTO_STEP, auto.step).apply()
        apply()
    }

    /** See FlightScene.draw in the app. */
    fun draw(
        frameNanos: Long, eye: AircraftState, windSpeed: Float, windTowardDeg: Float, drone: AircraftState?, propSpeed: Float,
        zoom: Float, life: List<Pose>, held: Boolean,
    ) {
        val gapMs = (frameNanos - lastNanos) / 1_000_000f
        if (gapMs < if (now.fps <= 30) SLOW_GAP_MS else GAP_MS) return
        val dense = window.devicePixelRatio
        val wide = (canvas.clientWidth * dense).roundToInt()
        val high = (canvas.clientHeight * dense).roundToInt()
        if (wide < 1 || high < 1) return
        // Held upright, a phone is far higher than it is wide, and the lines that count are the other ones.
        val size = if (high <= wide) drawnSize(wide, high, if (now.plain) now.scale else 1f)
        else drawnSize(high, wide, if (now.plain) now.scale else 1f).let { PictureSize(it.height, it.width) }
        if (canvas.width != size.width) canvas.width = size.width
        if (canvas.height != size.height) canvas.height = size.height
        if (firstNanos == 0L) firstNanos = frameNanos
        val clock = ((frameNanos - firstNanos) / 1_000_000L % 600_000L) / 1000f
        val shot = Shot(eye, size.width, size.height, windSpeed, windTowardDeg, drone, propSpeed, true, zoom, life, held = held)
        if (!painter.draw(chain, frameNanos, shot, (gapMs / 1000f).coerceIn(0f, 0.1f), clock)) return
        painter.renderer.endFrame()
        drawn++
        val first = lastNanos == 0L
        lastNanos = frameNanos
        if (!first) watch(gapMs)
    }

    companion object {
        // The number goes up when the steps change, because then the old ones mean something else.
        private const val AUTO_STEP = "auto_step_2"
        private const val GAP_MS = 10f
        private const val SLOW_GAP_MS = 30f

        /** Null when the browser cannot draw in 3D. */
        fun create(context: Context, canvas: HTMLCanvasElement, load: (String) -> ByteBuffer): FlightPicture? =
            Engine.create(canvas)?.let { FlightPicture(context, it, canvas, load) }
    }
}
