package yard.drone.app.ui

import android.content.Context
import com.google.android.filament.Engine
import com.google.android.filament.SwapChain
import kotlinx.browser.window
import org.w3c.dom.HTMLCanvasElement
import org.w3c.files.Blob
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

    private var wanted: ((Blob?) -> Unit)? = null

    /** While a video is made, the picture keeps this size. */
    private var filmed: PictureSize? = null

    init {
        apply()
    }

    private fun apply() {
        now = forced ?: auto.now
        painter.use(now)
        lastNanos = 0L
    }

    private fun watch(gapMs: Float) {
        if (forced != null || filmed != null || !auto.frame(gapMs)) return
        memory.edit().putInt(AUTO_STEP, auto.step).apply()
        apply()
    }

    /** See FlightScene.draw in the app. */
    fun draw(
        frameNanos: Long, eye: AircraftState, windSpeed: Float, windTowardDeg: Float, drone: AircraftState?, propSpeed: Float,
        zoom: Float, life: List<Pose>, held: Boolean, ghost: AircraftState? = null, hazy: Boolean = true,
    ) {
        val gapMs = (frameNanos - lastNanos) / 1_000_000f
        if (gapMs < if (now.fps <= 30) SLOW_GAP_MS else GAP_MS) return
        val dense = window.devicePixelRatio
        val wide = (canvas.clientWidth * dense).roundToInt()
        val high = (canvas.clientHeight * dense).roundToInt()
        if (wide < 1 || high < 1) return
        val photo = wanted
        val size = when {
            filmed != null -> filmed!!
            photo != null -> photoSize(wide, high).let { if (fewBytes) PictureSize(it.width / 2, it.height / 2) else it }
            else -> sizeFor(wide, high)
        }
        if (canvas.width != size.width) canvas.width = size.width
        if (canvas.height != size.height) canvas.height = size.height
        if (firstNanos == 0L) firstNanos = frameNanos
        val clock = ((frameNanos - firstNanos) / 1_000_000L % 600_000L) / 1000f
        val shot = Shot(eye, size.width, size.height, windSpeed, windTowardDeg, drone, propSpeed, hazy, zoom, life, ghost, held = held)
        if (photo != null) painter.use(now.copy(scale = 1f))
        if (!painter.draw(chain, frameNanos, shot, (gapMs / 1000f).coerceIn(0f, 0.1f), clock)) return
        painter.renderer.endFrame()
        drawn++
        if (photo != null) {
            wanted = null
            // The browser copies it before anything else is drawn.
            canvas.asDynamic().toBlob({ file: Blob? -> photo(file) }, "image/jpeg", 0.92)
            painter.use(now)
            // That took a moment, which says nothing about how fast the phone is.
            lastNanos = 0L
            return
        }
        val first = lastNanos == 0L
        lastNanos = frameNanos
        // The whole map from above is more work than any flight.
        if (!first && hazy) watch(gapMs)
    }

    private fun sizeFor(wide: Int, high: Int): PictureSize {
        val scale = if (now.plain) now.scale else 1f
        // Held upright, a phone is far higher than it is wide, and the lines that count are the other ones.
        return if (high <= wide) drawnSize(wide, high, scale) else drawnSize(high, wide, scale).let { PictureSize(it.height, it.width) }
    }

    /** The next picture once more, as a file, larger and with nothing on it that lies over the flight. */
    fun photograph(done: (Blob?) -> Unit) {
        wanted = done
    }

    /** What the canvas shows from now on, as a video stream, or null where a browser cannot do that. */
    fun film(fps: Int): dynamic {
        // Encoders want whole blocks.
        filmed = filmSize(canvas.width, canvas.height)
        return try {
            canvas.asDynamic().captureStream(fps)
        } catch (_: Throwable) {
            filmed = null
            null
        }
    }

    fun endFilm() {
        filmed = null
    }

    /** A phone with little memory gets smaller photos. */
    private val fewBytes = (window.navigator.asDynamic().deviceMemory as? Double ?: 4.0) <= 3.0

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
