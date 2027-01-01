package yard.drone.app.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.google.android.filament.Engine
import com.google.android.filament.Filament
import com.google.android.filament.Renderer
import com.google.android.filament.SwapChain
import com.google.android.filament.SwapChainFlags
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import yard.drone.app.sim.Activity
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.Gate
import yard.drone.app.sim.Lost
import yard.drone.app.sim.Spot
import yard.drone.app.sim.Step

/** The camera in the scene's axes: x east, y up, z south. */
internal class CameraAxes(val eye: DoubleArray, val ahead: DoubleArray, val up: DoubleArray)

internal fun cameraAxes(craft: AircraftState): CameraAxes {
    val yaw = Math.toRadians(craft.yawDeg.toDouble())
    val tilt = Math.toRadians(craft.gimbalDeg.toDouble())
    val lean = Math.toRadians(craft.leanDeg.toDouble())
    return CameraAxes(
        // On the ground the lens is still a hand's width up.
        eye = doubleArrayOf(craft.x.toDouble(), craft.y.toDouble(), -craft.z.toDouble()),
        ahead = doubleArrayOf(sin(yaw) * cos(tilt), sin(tilt), -cos(yaw) * cos(tilt)),
        up = doubleArrayOf(
            cos(lean) * -sin(yaw) * sin(tilt) + sin(lean) * cos(yaw),
            cos(lean) * cos(tilt),
            cos(lean) * cos(yaw) * sin(tilt) + sin(lean) * sin(yaw),
        ),
    )
}

/**
 * Where the drone, or [part] of it, is in the scene, as the sixteen numbers the graphics chip wants, column
 * by column. [part] is east, up and north of the middle while the drone looks north, and [spin] turns it
 * around its own upright axis, in radians.
 */
internal fun placeOnCraft(craft: AircraftState, part: Vec3 = Vec3(0f, 0f, 0f), spin: Float = 0f): FloatArray {
    val yaw = Math.toRadians(-craft.yawDeg.toDouble())
    val pitch = Math.toRadians(-craft.pitchDeg.toDouble())
    val roll = Math.toRadians(-craft.rollDeg.toDouble())
    fun turned(x: Double, y: Double, z: Double): DoubleArray {
        val x1 = x * cos(roll) - y * sin(roll)
        val y1 = x * sin(roll) + y * cos(roll)
        val y2 = y1 * cos(pitch) - z * sin(pitch)
        val z2 = y1 * sin(pitch) + z * cos(pitch)
        return doubleArrayOf(x1 * cos(yaw) + z2 * sin(yaw), y2, -x1 * sin(yaw) + z2 * cos(yaw))
    }
    val s = sin(spin.toDouble())
    val c = cos(spin.toDouble())
    val at = turned(part.x.toDouble(), part.y.toDouble(), -part.z.toDouble())
    val columns = listOf(turned(c, 0.0, -s), turned(0.0, 1.0, 0.0), turned(s, 0.0, c))
    val out = FloatArray(16)
    for ((i, column) in columns.withIndex()) for (axis in 0..2) out[i * 4 + axis] = column[axis].toFloat()
    out[12] = craft.x + at[0].toFloat()
    out[13] = craft.y + at[1].toFloat()
    out[14] = -craft.z + at[2].toFloat()
    out[15] = 1f
    return out
}

/**
 * Shows the flight picture on a surface that lies under the readouts, and keeps an eye on how fast it goes.
 * All calls come from the main thread. [destroy] has to be called at the end.
 */
internal class FlightScene private constructor(context: Context, private val engine: Engine, private val starts: PictureStarts) {
    val surface = SurfaceView(context)
    val painter = ScenePainter(engine) { name ->
        val bytes = context.assets.open(name).use { it.readBytes() }
        ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).apply { flip() }
    }
    private var swapChain: SwapChain? = null
    private var window: Surface? = null

    /** Whether the graphics chip smooths the edges itself. The light picture has nothing else for that. */
    private var smoothEdges = false
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private var graphics: Graphics? = null

    /** For the speed test, whatever the pilot has chosen. */
    private var forced: Sharpness? = null

    /** Counted before this start, so 2 means that the last one failed. */
    private val gentle = starts.failed > 1
    private var drawn = 0

    /** Where Auto and High were the last time, so that they do not start with a struggle. */
    private val memory = context.getSharedPreferences("picture", Context.MODE_PRIVATE)
    private val auto = AutoSharpness(AutoSharpness.STEPS, if (gentle) AutoSharpness.STEPS.lastIndex else memory.getInt(AUTO_STEP, 0))
    private val high = AutoSharpness(AutoSharpness.HIGH_STEPS, if (gentle) AutoSharpness.HIGH_STEPS.lastIndex else memory.getInt(HIGH_STEP, 0))

    /** How the picture is drawn now. */
    var now by mutableStateOf(auto.now)
        private set

    /** The map that is on the screen, or null before the first one, and the air that it lies in. */
    var shownMap by mutableStateOf<FlightMap?>(null)
    var shownAir by mutableStateOf<Pair<Daylight, Weather>?>(null)
    val veil = Veil()

    /** Counts what has been put on the screen. */
    var changes by mutableIntStateOf(0)

    /** Hears how many milliseconds went by between two pictures. */
    var onPicture: ((Float) -> Unit)? = null
    private var bufferWidth = 0
    private var bufferHeight = 0
    private var wantedSize = PictureSize(0, 0)
    private var lastNanos = 0L
    private var firstNanos = 0L
    private var filmChain: SwapChain? = null
    private var filmSize = PictureSize(0, 0)
    private var filmedNanos = 0L
    private var wanted: ((ByteBuffer, PictureSize) -> Unit)? = null
    private var pictureWidth = 0
    private val mainThread = Handler(Looper.getMainLooper())

    init {
        uiHelper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                window = surface
                openChain()
            }

            override fun onDetachedFromSurface() {
                swapChain?.let { engine.destroySwapChain(it) }
                swapChain = null
                window = null
                // Leaving early is not a failure.
                starts.worked()
                // The surface goes away when this returns, so nothing may still be drawing on it.
                engine.flushAndWait()
            }

            override fun onResized(width: Int, height: Int) {
                bufferWidth = width
                bufferHeight = height
            }
        }
        uiHelper.attachTo(surface)
        // The light picture stays until it has proved to be smooth, also at the next start.
        if (gentle) memory.edit().putInt(AUTO_STEP, auto.step).putInt(HIGH_STEP, high.step).apply()
        select(Graphics.AUTO)
    }

    private fun openChain() {
        swapChain?.let {
            engine.destroySwapChain(it)
            // The old one has to let go of the window first.
            engine.flushAndWait()
        }
        // A picture with smooth edges cannot be copied into a video.
        smoothEdges = now.plain && filmChain == null && SwapChain.isMSAASwapChainSupported(engine, 4)
        swapChain = window?.let { engine.createSwapChain(it, uiHelper.swapChainFlags or if (smoothEdges) SwapChainFlags.CONFIG_MSAA_4_SAMPLES else 0L) }
    }

    private fun fitEdges() {
        if (window != null && smoothEdges != (now.plain && filmChain == null && SwapChain.isMSAASwapChainSupported(engine, 4))) openChain()
    }

    fun select(next: Graphics) {
        if (next == graphics) return
        graphics = next
        apply()
    }

    /** Null goes back to what the pilot has chosen. */
    fun force(next: Sharpness?) {
        if (next == forced) return
        forced = next
        apply()
    }

    private fun apply() {
        now = forced ?: when (graphics) {
            Graphics.HIGH -> high.now
            Graphics.BATTERY -> BATTERY_PICTURE
            else -> auto.now
        }
        painter.use(now)
        fitEdges()
        lastNanos = 0L
    }

    /** Lets Auto and High find the picture that this phone can keep up with. */
    private fun watch(gapMs: Float) {
        if (forced != null || graphics == Graphics.BATTERY) return
        val (keeper, name) = if (graphics == Graphics.HIGH) high to HIGH_STEP else auto to AUTO_STEP
        if (!keeper.frame(gapMs)) return
        memory.edit().putInt(name, keeper.step).apply()
        apply()
    }

    /**
     * Draws one picture. [pictureWidth] is how much of the surface, from the left, it takes. [windTowardDeg] is a compass direction. [drone] is where to draw the drone, or null when
     * [eye] is its own camera, and [propSpeed] is 1 in a hover. From high above, haze would hide the map.
     * [held] stops the propellers where they are.
     * [into] is the part of the surface to draw on, in its pixels, or null for all that is free.
     */
    fun draw(
        frameNanos: Long,
        eye: AircraftState,
        pictureWidth: Int,
        windSpeed: Float,
        windTowardDeg: Float,
        drone: AircraftState? = null,
        propSpeed: Float = 0f,
        hazy: Boolean = true,
        zoom: Float = 1f,
        filming: Boolean = false,
        life: List<Pose> = emptyList(),
        ghost: AircraftState? = null,
        into: Rect? = null,
        held: Boolean = false,
    ) {
        val chain = swapChain ?: return
        if (!uiHelper.isReadyToRender) return
        val gapMs = (frameNanos - lastNanos) / 1_000_000f
        if (gapMs < if (now.fps <= 30) SLOW_GAP_MS else GAP_MS) return
        if (surface.width < 1 || surface.height < 1 || bufferHeight < 1) return
        val size = drawnSize(surface.width, surface.height, if (now.plain) now.scale else 1f)
        if (size != wantedSize) {
            wantedSize = size
            uiHelper.setDesiredSize(size.width, size.height)
        }
        // The screen may still have its old size, so what counts is what is there now.
        val across = bufferWidth.toFloat() / surface.width
        val down = bufferHeight.toFloat() / surface.height
        val width = if (into != null) (into.width * across).toInt().coerceAtLeast(1) else (pictureWidth * across).toInt().coerceIn(1, bufferWidth)
        val height = if (into != null) (into.height * down).toInt().coerceAtLeast(1) else bufferHeight
        val left = into?.let { (it.left * across).toInt() } ?: 0
        val bottom = into?.let { bufferHeight - (it.top * down).toInt() - height } ?: 0
        if (firstNanos == 0L) firstNanos = frameNanos
        val shot = Shot(eye, width, height, windSpeed, windTowardDeg, drone, propSpeed, hazy, zoom, life, ghost, left, bottom, held)
        this.pictureWidth = pictureWidth.coerceIn(1, surface.width)
        // Starts over long before a phone's arithmetic gets coarse.
        val clock = ((frameNanos - firstNanos) / 1_000_000L % 600_000L) / 1000f
        // A picture that the graphics chip had no time for counts as late.
        if (!painter.draw(chain, frameNanos, shot, (gapMs / 1000f).coerceIn(0f, 0.1f), clock)) return
        if (filming) filmFrame(frameNanos, width, height)
        painter.renderer.endFrame()
        if (++drawn == ENOUGH_PICTURES) starts.worked()
        wanted?.let { done ->
            wanted = null
            val size = photoSize(width, height)
            painter.still(size, { mainThread.post(it) }) { pixels -> done(pixels, size) }
            // The photo takes a moment, which says nothing about how fast the phone is.
            lastNanos = 0L
            return
        }
        val first = lastNanos == 0L
        lastNanos = frameNanos
        if (first) return
        onPicture?.invoke(gapMs)
        // A small picture is quick to draw, which says nothing about a large one.
        if (into == null) watch(gapMs)
    }

    /** The next picture, once more and larger. It has nothing on it that lies over the flight picture. */
    fun photograph(done: (ByteBuffer, PictureSize) -> Unit) {
        wanted = done
    }

    /** What the pilot sees of the flight picture now, in pixels, or null before there is one. */
    fun pictureSize(): PictureSize? = if (swapChain == null || pictureWidth == 0) null else PictureSize(pictureWidth, surface.height)

    /** From now on, [draw] copies its pictures onto this surface too. Null stops that, and lets go of the last one. */
    fun film(into: Surface?, size: PictureSize?) {
        filmChain?.let {
            engine.destroySwapChain(it)
            engine.flushAndWait()
        }
        filmChain = into?.let { engine.createSwapChain(it) }
        filmSize = size ?: filmSize
        filmedNanos = 0L
        fitEdges()
    }

    private fun filmFrame(nanos: Long, width: Int, height: Int) {
        val chain = filmChain ?: return
        // A hair early still counts, or a screen of 60 Hz would give 20 pictures a second.
        if (nanos - filmedNanos < 1_000_000_000L / Film.FRAMES - 4_000_000L) return
        filmedNanos = nanos
        val (left, top, w, h) = middleOf(width, height, filmSize)
        painter.renderer.copyFrame(
            chain, Viewport(0, 0, filmSize.width, filmSize.height), Viewport(left, top, w, h), Renderer.MIRROR_FRAME_FLAG_COMMIT,
        )
    }

    fun destroy() {
        film(null, null)
        uiHelper.detach()
        painter.destroy()
        engine.destroy()
    }

    companion object {
        // The number goes up when the steps change, because then the old ones mean something else.
        private const val AUTO_STEP = "auto_step_2"
        private const val HIGH_STEP = "high_step_1"

        /**
         * Draws every time on a screen of 60 or 90 Hz, and every other time on one of 120.
         * The slower ones make it 30 a second on all of them.
         */
        private const val GAP_MS = 10f
        private const val SLOW_GAP_MS = 30f

        /** By then the driver has met every kind of surface there is on the map. */
        private const val ENOUGH_PICTURES = 90

        /** Null when the phone has no graphics driver this can use, or one that has closed Yard twice. */
        fun create(context: Context): FlightScene? {
            val starts = PictureStarts.of(context)
            if (starts.off) return null
            starts.begin()
            Filament.init()
            val engine = try {
                Engine.Builder().backend(Engine.Backend.OPENGL).build()
            } catch (_: IllegalStateException) {
                starts.worked()
                return null
            }
            return FlightScene(context, engine, starts)
        }
    }
}

/** The flight picture for as long as the screen is up. Maps and the sky are worked out off the main thread. */
@Composable
internal fun rememberFlightScene(map: FlightMap, light: Daylight, weather: Weather, graphics: Graphics, course: Course, activity: Activity, mission: Mission, nextGoal: Int): FlightScene? {
    val context = LocalContext.current
    val scene = remember { FlightScene.create(context) }
    val goal by rememberUpdatedState(nextGoal)
    DisposableEffect(scene) { onDispose { scene?.destroy() } }
    var sky by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(scene, light, weather) {
        if (scene == null) return@LaunchedEffect
        val air = airOf(light, weather)
        val (picture, reflection) = withContext(Dispatchers.Default) {
            val large = async { Sky.picture(ScenePainter.SKY_SIZE, air) }
            Sky.picture(ScenePainter.REFLECTION_SIZE, air) to large.await()
        }.let { (small, large) -> large to small }
        scene.veil.close()
        scene.painter.showSky(air, picture, reflection)
        scene.shownAir = light to weather
        scene.changes++
        sky = true
    }
    LaunchedEffect(scene, map, sky) {
        // Another place goes dark at once. Another light only when it is ready.
        if (scene != null && scene.shownMap != map) scene.veil.close()
        // The map waits for the first sky, so that it never shows under a black one.
        if (scene == null || !sky) return@LaunchedEffect
        val world = withContext(Dispatchers.Default) { builtWorld(map) }
        val (parts, water, pools) = withContext(Dispatchers.Default) { Triple(meshParts(world), waterParts(world), lampParts(world)) }
        scene.painter.show(parts, water, pools, world.waterLevel, world.mirrorHeight)
        scene.shownMap = map
        scene.changes++
        ready = true
    }
    val settled = scene != null && scene.shownMap == map && scene.shownAir == light to weather
    LaunchedEffect(scene, settled, map, light, weather, scene?.changes) {
        if (!settled) return@LaunchedEffect
        // The first picture of a new map takes the longest, so it is drawn while nobody can see it.
        repeat(2) { withFrameNanos { } }
        scene?.veil?.open()
    }
    LaunchedEffect(scene, map, course, activity, mission, ready) {
        // A ring on its own in an empty sky would look odd.
        if (scene == null || !ready) return@LaunchedEffect
        val parts = withContext(Dispatchers.Default) { goalParts(map, course, activity, mission) }
        scene.painter.showGoals(parts)
        snapshotFlow { goal }.collect(scene.painter::markGoal)
    }
    LaunchedEffect(scene, graphics) { scene?.select(graphics) }
    return scene
}

internal val VeilColor = Color(0xFF101418)

/** Darkens the picture while one map or light makes way for the next, so that nobody sees them jump. */
internal class Veil {
    private var shut = true
    private var lastNanos = 0L

    /** How dark it is now, up to 1. Dark at first, so that the first picture fades in. */
    var shade by mutableFloatStateOf(1f)
        private set

    /** Comes back once nothing can be seen any more. */
    suspend fun close() {
        shut = true
        snapshotFlow { shade }.first { it >= 1f }
    }

    fun open() {
        shut = false
    }

    /** [instant] is for the speed test, which has no time for this. */
    fun frame(nanos: Long, instant: Boolean) {
        val dt = ((nanos - lastNanos) / 1e9f).coerceIn(0f, 0.05f)
        lastNanos = nanos
        val goal = if (shut) 1f else 0f
        if (shade == goal) return
        shade = if (instant) goal else if (shut) (shade + dt / CLOSE_S).coerceAtMost(1f) else (shade - dt / OPEN_S).coerceAtLeast(0f)
    }

    private companion object {
        const val CLOSE_S = 0.16f
        const val OPEN_S = 0.4f
    }
}

/** Each gate or target of a challenge as the next one, and as one that comes later. */
internal fun goalParts(map: FlightMap, course: Course, activity: Activity, mission: Mission = Mission.TUTORIAL): List<Pair<MeshPart?, MeshPart?>> {
    fun both(faces: (Boolean) -> List<WorldFace>) = meshOf(faces(true), castsShadow = true) to meshOf(faces(false), castsShadow = true)
    return when (activity) {
        Activity.FREE -> emptyList()
        // One at a time, so that a beginner sees only where to go now.
        Activity.SCHOOL -> mission.steps.mapIndexed { i, _ -> stepFaces(mission, i)?.let { meshOf(it, castsShadow = true) } to null }
        Activity.GATES -> course.gates.map { gate -> both { gateFaces(gate, it) } }
        // The pad at the end is plain to see.
        Activity.DAILY -> course.gates.map { gate -> both { gateFaces(gate, it) } } + (null to null)
        Activity.LANDING -> {
            val world = builtWorld(map)
            course.targets.map { target -> both { targetFaces(target, it, world::floorAt) } }
        }
    }
}

/** What a step of a lesson puts on the map: a ring, a target, or whoever is lost. Null for nothing. */
internal fun stepFaces(mission: Mission, number: Int): List<WorldFace>? {
    val steps = mission.steps
    return when (val step = steps[number]) {
        is Step.Rise, is Step.Tilt, is Step.Wait -> null
        // The ring to turn to is the one to fly through next.
        is Step.Turn -> if (steps.getOrNull(number + 1) is Step.Reach) stepFaces(mission, number + 1).takeIf { steps[number + 1].mark == step.toward } else null
        is Step.Reach, is Step.Hold -> ringFaces(mission, number)
        is Step.Look -> if (step.lost != null) lostFaces(step.lost, lostAt(step)) else if (step.from != null) ringFaces(mission, number) else null
        // The pad is plain to see.
        is Step.Land -> if (step.onPad) null else targetFaces(step.at, true, builtWorld(mission.map)::floorAt)
    }
}

/** The camera looks for the middle of the person, who stands a meter lower. */
private fun lostAt(step: Step.Look): Spot = if (step.lost == Lost.HIKER) step.at.copy(y = step.at.y - 1f) else step.at

/** Turned so that the way in from the last mark goes straight through. */
private fun ringFaces(mission: Mission, number: Int): List<WorldFace> {
    val at = mission.steps[number].mark!!
    val from = mission.steps.take(number).lastOrNull { it.mark != null && it.mark != at }?.mark ?: Spot(0f, 0f, 0f)
    val yaw = Math.toDegrees(kotlin.math.atan2((at.x - from.x).toDouble(), (at.z - from.z).toDouble())).toFloat()
    return gateFaces(Gate(at, yaw), next = true)
}
