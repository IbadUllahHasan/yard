package yard.drone.app.ui

import android.content.Context
import android.view.Surface
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.IndexBuffer
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Material
import com.google.android.filament.RenderableManager
import com.google.android.filament.Renderer
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.Texture
import com.google.android.filament.ToneMapper
import com.google.android.filament.VertexBuffer
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import yard.drone.app.sim.Activity
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.Gate
import yard.drone.app.sim.Lost
import yard.drone.app.sim.Spot
import yard.drone.app.sim.Step
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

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
 * Draws the flight picture with the graphics chip, on a surface that lies under the readouts.
 * All calls come from the main thread. [destroy] has to be called at the end.
 */
internal class FlightScene private constructor(context: Context, private val engine: Engine) {
    val surface = SurfaceView(context)

    private val renderer: Renderer = engine.createRenderer()
    private val scene = engine.createScene()
    private val view: View = engine.createView()
    private val cameraEntity = EntityManager.get().create()
    private val camera: Camera = engine.createCamera(cameraEntity)
    private val sun = EntityManager.get().create()
    private val material: Material
    private val materialInstance get() = material.defaultInstance
    private val grading: ColorGrading
    private val reflection: Texture
    private val light: IndirectLight
    private var skyTexture: Texture? = null
    private var skybox: Skybox? = null
    private var swapChain: SwapChain? = null
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)

    private class Placed(val entity: Int, val vertices: VertexBuffer, val indices: IndexBuffer)

    private var placed: List<Placed> = emptyList()

    /** Each goal twice: as the next one, and as one that comes later. */
    private var goals: List<Pair<Placed?, Placed?>> = emptyList()
    private var goalsUp: List<Placed> = emptyList()
    private var body: Placed? = null
    private var props: List<Placed> = emptyList()
    private var spin = 0f
    private var graphics: Graphics? = null

    /** Whether the sun's shadows are set up for High. Null before there is a sun. */
    private var sunFor: Boolean? = null
    private val auto = AutoSharpness()
    private var lastNanos = 0L
    private var firstNanos = 0L
    private val haze = View.FogOptions()

    init {
        val asset = context.assets.open("world.filamat").use { it.readBytes() }
        val code = ByteBuffer.allocateDirect(asset.size).order(ByteOrder.nativeOrder()).put(asset)
        code.flip()
        material = Material.Builder().payload(code, code.remaining()).build(engine)
        grading = ColorGrading.Builder()
            .toneMapper(ToneMapper.PBRNeutralToneMapper())
            .build(engine)
        reflection = reflectionTexture()
        light = IndirectLight.Builder()
            .reflections(reflection)
            // Sky light from above and a little green from the grass below.
            .irradiance(2, AMBIENT)
            .intensity(AMBIENT_LUX)
            .build(engine)
        scene.indirectLight = light
        scene.addEntity(sun)

        view.scene = scene
        view.camera = camera
        view.colorGrading = grading
        view.fogOptions = haze.apply {
            enabled = true
            distance = 60f
            density = 0.0011f
            heightFalloff = 0.004f
            maximumOpacity = 0.85f
            cutOffDistance = 5_000f
            color = FloatArray(3) { linear(Sky.HORIZON[it]) }
        }
        renderer.clearOptions = Renderer.ClearOptions().apply {
            clear = true
            // What shows for the moment before the first map is ready.
            clearColor = DoubleArray(4) { if (it < 3) linear(Sky.HORIZON[it]).toDouble() else 1.0 }
        }

        uiHelper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                swapChain?.let { engine.destroySwapChain(it) }
                swapChain = engine.createSwapChain(surface, uiHelper.swapChainFlags)
            }

            override fun onDetachedFromSurface() {
                swapChain?.let { engine.destroySwapChain(it) }
                swapChain = null
                // The surface goes away when this returns, so nothing may still be drawing on it.
                engine.flushAndWait()
            }

            override fun onResized(width: Int, height: Int) = Unit
        }
        uiHelper.attachTo(surface)
        select(Graphics.AUTO)
    }

    val hasSky: Boolean get() = skybox != null

    fun showSky(pixels: ByteBuffer) {
        val texture = Texture.Builder()
            .width(SKY_SIZE).height(SKY_SIZE).levels(1)
            .sampler(Texture.Sampler.SAMPLER_CUBEMAP)
            .format(Texture.InternalFormat.SRGB8_A8)
            .build(engine)
        upload(texture, SKY_SIZE, pixels)
        skyTexture = texture
        skybox = Skybox.Builder().environment(texture).build(engine)
        scene.skybox = skybox
    }

    fun show(parts: List<MeshPart>) {
        placed.forEach(::remove)
        placed = parts.map { place(it).also(::add) }
    }

    /** Hands over the gates or targets of a challenge, or null where there is nothing to draw. [markGoal] says which are up. */
    fun showGoals(parts: List<Pair<MeshPart?, MeshPart?>>) {
        for ((next, later) in goals) {
            next?.let(::remove)
            later?.let(::remove)
        }
        goalsUp = emptyList()
        goals = parts.map { (next, later) -> next?.let(::place) to later?.let(::place) }
    }

    /** The goal at [next] is bright, the ones after it are plain, and the ones before it are gone. */
    fun markGoal(next: Int) {
        for (goal in goalsUp) scene.removeEntity(goal.entity)
        goalsUp = goals.drop(next).mapIndexedNotNull { i, (bright, plain) -> if (i == 0) bright else plain }
        goalsUp.forEach(::add)
    }

    private fun showDrone(craft: AircraftState?, propSpeed: Float, seconds: Float) {
        if (craft == null) {
            body?.let { scene.removeEntity(it.entity) }
            for (prop in props) scene.removeEntity(prop.entity)
            return
        }
        val drone = body ?: place(meshOf(droneFaces(), castsShadow = true)).also { body = it }
        if (props.isEmpty()) props = MOTOR_SPOTS.map { place(meshOf(propFaces(), castsShadow = false)) }
        if (!scene.hasEntity(drone.entity)) {
            add(drone)
            props.forEach(::add)
        }
        spin = (spin + propSpeed * SPIN_PER_SECOND * seconds) % (2f * Math.PI.toFloat())
        val transforms = engine.transformManager
        transforms.setTransform(transforms.getInstance(drone.entity), placeOnCraft(craft))
        for ((i, prop) in props.withIndex()) {
            val (x, z) = MOTOR_SPOTS[i]
            // Neighbours turn opposite ways.
            val turn = if (i == 0 || i == 3) spin else -spin
            transforms.setTransform(
                transforms.getInstance(prop.entity),
                placeOnCraft(craft, Vec3(x, PROP_HEIGHT, z), turn + i),
            )
        }
    }

    fun select(next: Graphics) {
        if (next == graphics) return
        graphics = next
        apply()
    }

    private fun apply() {
        val high = graphics == Graphics.HIGH
        val ask = when (graphics) {
            Graphics.HIGH -> Sharpness(1f, shadows = true)
            Graphics.BATTERY -> Sharpness(BATTERY_SCALE, shadows = false)
            else -> auto.now
        }
        view.dynamicResolutionOptions = View.DynamicResolutionOptions().apply {
            enabled = ask.scale < 1f
            homogeneousScaling = true
            minScale = ask.scale
            maxScale = ask.scale
            quality = View.QualityLevel.LOW
        }
        view.setShadowingEnabled(ask.shadows)
        view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply { enabled = high }
        if (sunFor != high) placeSun(high)
    }

    private fun placeSun(high: Boolean) {
        engine.lightManager.destroy(sun)
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1f, 0.95f, 0.86f)
            .intensity(SUN_LUX)
            .direction(Sky.SUN_WAY[0], Sky.SUN_WAY[1], Sky.SUN_WAY[2])
            .castShadows(true)
            .shadowOptions(
                LightManager.ShadowOptions().apply {
                    mapSize = if (high) 2048 else 1024
                    shadowCascades = if (high) 3 else 2
                    shadowFar = if (high) 160f else 90f
                    stable = true
                },
            )
            .build(engine, sun)
        sunFor = high
    }

    /**
     * Draws one picture. [pictureWidth] is how much of the surface, from the left, the open settings
     * leave free. [windTowardDeg] is a compass direction. [drone] is where to draw the drone, or null when
     * [eye] is its own camera, and [propSpeed] is 1 in a hover. From high above, haze would hide the map.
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
    ) {
        val chain = swapChain ?: return
        if (!uiHelper.isReadyToRender) return
        val gapMs = (frameNanos - lastNanos) / 1_000_000f
        if (gapMs < if (graphics == Graphics.BATTERY) BATTERY_GAP_MS else GAP_MS) return
        val width = pictureWidth.coerceIn(1, max(1, surface.width))
        val height = surface.height
        if (height < 1) return
        if (firstNanos == 0L) firstNanos = frameNanos
        view.viewport = Viewport(0, 0, width, height)
        if (haze.enabled != hazy) view.fogOptions = haze.apply { enabled = hazy }
        camera.setProjection(
            CAMERA_FOV_H_DEGREES, width.toDouble() / height, NEAR, FAR, Camera.Fov.HORIZONTAL,
        )
        val at = cameraAxes(eye)
        showDrone(drone.takeIf { placed.isNotEmpty() }, propSpeed, (gapMs / 1000f).coerceIn(0f, 0.1f))
        camera.lookAt(
            at.eye[0], at.eye[1], at.eye[2],
            at.eye[0] + at.ahead[0], at.eye[1] + at.ahead[1], at.eye[2] + at.ahead[2],
            at.up[0], at.up[1], at.up[2],
        )
        val toward = Math.toRadians(windTowardDeg.toDouble())
        materialInstance.setParameter(
            "wind",
            sin(toward).toFloat() * windSpeed / 10f,
            -cos(toward).toFloat() * windSpeed / 10f,
            // Starts over long before a phone's arithmetic gets coarse.
            ((frameNanos - firstNanos) / 1_000_000L % 600_000L) / 1000f,
            0f,
        )
        // False means the graphics chip is still busy with earlier pictures, so this one counts as late.
        if (!renderer.beginFrame(chain, frameNanos)) return
        renderer.render(view)
        renderer.endFrame()
        if (graphics == Graphics.AUTO && lastNanos != 0L && auto.frame(gapMs)) apply()
        lastNanos = frameNanos
    }

    fun destroy() {
        uiHelper.detach()
        clear()
        skybox?.let { engine.destroySkybox(it) }
        skyTexture?.let { engine.destroyTexture(it) }
        engine.destroyIndirectLight(light)
        engine.destroyTexture(reflection)
        engine.destroyColorGrading(grading)
        engine.destroyEntity(sun)
        engine.destroyRenderer(renderer)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyCameraComponent(cameraEntity)
        engine.destroyMaterial(material)
        EntityManager.get().destroy(sun)
        EntityManager.get().destroy(cameraEntity)
        engine.destroy()
    }

    private fun clear() {
        showGoals(emptyList())
        placed.forEach(::remove)
        placed = emptyList()
        body?.let(::remove)
        body = null
        props.forEach(::remove)
        props = emptyList()
    }

    private fun add(part: Placed) = scene.addEntity(part.entity)

    private fun remove(part: Placed) {
        scene.removeEntity(part.entity)
        engine.destroyEntity(part.entity)
        engine.destroyVertexBuffer(part.vertices)
        engine.destroyIndexBuffer(part.indices)
        EntityManager.get().destroy(part.entity)
    }

    private fun place(part: MeshPart): Placed {
        val vertices = VertexBuffer.Builder()
            .bufferCount(1)
            .vertexCount(part.vertexCount)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, VERTEX_BYTES)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.SHORT4, 12, VERTEX_BYTES)
            .normalized(VertexBuffer.VertexAttribute.TANGENTS)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.UBYTE4, 20, VERTEX_BYTES)
            .normalized(VertexBuffer.VertexAttribute.COLOR)
            .attribute(VertexBuffer.VertexAttribute.CUSTOM0, 0, VertexBuffer.AttributeType.UBYTE4, 24, VERTEX_BYTES)
            .normalized(VertexBuffer.VertexAttribute.CUSTOM0)
            .build(engine)
        vertices.setBufferAt(engine, 0, part.vertices)
        val indices = IndexBuffer.Builder()
            .indexCount(part.indexCount)
            .bufferType(IndexBuffer.Builder.IndexType.USHORT)
            .build(engine)
        indices.setBuffer(engine, part.indices)
        val entity = EntityManager.get().create()
        RenderableManager.Builder(1)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices)
            .material(0, materialInstance)
            .boundingBox(com.google.android.filament.Box(part.center, part.half))
            .castShadows(part.castsShadow)
            .receiveShadows(true)
            .build(engine, entity)
        engine.transformManager.create(entity)
        return Placed(entity, vertices, indices)
    }

    private fun reflectionTexture(): Texture {
        val texture = Texture.Builder()
            .width(REFLECTION_SIZE).height(REFLECTION_SIZE).levels(REFLECTION_LEVELS)
            .sampler(Texture.Sampler.SAMPLER_CUBEMAP)
            .format(Texture.InternalFormat.SRGB8_A8)
            .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
            .build(engine)
        upload(texture, REFLECTION_SIZE, Sky.reflection(REFLECTION_SIZE))
        // Rougher surfaces mirror a smaller, more washed out copy.
        texture.generateMipmaps(engine)
        return texture
    }

    private fun upload(texture: Texture, size: Int, pixels: ByteBuffer) = texture.setImage(
        engine, 0, 0, 0, 0, size, size, 6,
        Texture.PixelBufferDescriptor(pixels, Texture.Format.RGBA, Texture.Type.UBYTE),
    )

    companion object {
        const val SKY_SIZE = 512
        private const val REFLECTION_SIZE = 32
        private const val REFLECTION_LEVELS = 6
        private const val SUN_LUX = 95_000f
        private const val AMBIENT_LUX = 34_000f
        private const val NEAR = 0.1
        private const val FAR = 2_500.0
        /** Radians. Far slower than real propellers, which would only flicker on a screen. */
        private const val SPIN_PER_SECOND = 38f
        private const val BATTERY_SCALE = 0.7f

        /**
         * Draws every time on a screen of 60 or 90 Hz, and every other time on one of 120.
         * Battery makes it 30 a second on all of them.
         */
        private const val GAP_MS = 10f
        private const val BATTERY_GAP_MS = 30f

        /** Evenly from all sides, then the share that depends on height, then north-south and east-west. */
        private val AMBIENT = floatArrayOf(
            0.60f, 0.66f, 0.66f,
            0.16f, 0.22f, 0.32f,
            0f, 0f, 0f,
            0f, 0f, 0f,
        )

        /** Null when the phone has no graphics driver this can use. */
        fun create(context: Context): FlightScene? {
            Filament.init()
            val engine = try {
                Engine.Builder().backend(Engine.Backend.OPENGL).build()
            } catch (_: IllegalStateException) {
                return null
            }
            return FlightScene(context, engine)
        }

        private fun linear(value: Float): Float = Math.pow(value.toDouble(), 2.2).toFloat()
    }
}

/** The flight picture for as long as the screen is up. Maps and the sky are worked out off the main thread. */
@Composable
internal fun rememberFlightScene(map: FlightMap, graphics: Graphics, activity: Activity, mission: Mission, nextGoal: Int): FlightScene? {
    val context = LocalContext.current
    val scene = remember { FlightScene.create(context) }
    val goal by rememberUpdatedState(nextGoal)
    DisposableEffect(scene) { onDispose { scene?.destroy() } }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(scene, map) {
        if (scene == null) return@LaunchedEffect
        // Both at once, so that a map never shows under a black sky.
        val sky = if (scene.hasSky) null else async(Dispatchers.Default) { Sky.picture(FlightScene.SKY_SIZE) }
        val parts = withContext(Dispatchers.Default) { meshParts(builtWorld(map)) }
        sky?.await()?.let(scene::showSky)
        scene.show(parts)
        ready = true
    }
    LaunchedEffect(scene, map, activity, mission, ready) {
        // A ring on its own in an empty sky would look odd.
        if (scene == null || !ready) return@LaunchedEffect
        val parts = withContext(Dispatchers.Default) { goalParts(map, activity, mission) }
        scene.showGoals(parts)
        snapshotFlow { goal }.collect(scene::markGoal)
    }
    LaunchedEffect(scene, graphics) { scene?.select(graphics) }
    return scene
}

/** Each gate or target of a challenge as the next one, and as one that comes later. */
internal fun goalParts(map: FlightMap, activity: Activity, mission: Mission = Mission.TUTORIAL): List<Pair<MeshPart?, MeshPart?>> {
    fun both(faces: (Boolean) -> List<WorldFace>) = meshOf(faces(true), castsShadow = true) to meshOf(faces(false), castsShadow = true)
    return when (activity) {
        Activity.FREE -> emptyList()
        // One at a time, so that a beginner sees only where to go now.
        Activity.SCHOOL -> mission.steps.mapIndexed { i, _ -> stepFaces(mission, i)?.let { meshOf(it, castsShadow = true) } to null }
        Activity.GATES -> courseOf(map).gates.map { gate -> both { gateFaces(gate, it) } }
        Activity.LANDING -> {
            val world = builtWorld(map)
            courseOf(map).targets.map { target -> both { targetFaces(target, it, world::floorAt) } }
        }
    }
}

/** What a step of a lesson puts on the map: a ring, a target, or whoever is lost. Null for nothing. */
internal fun stepFaces(mission: Mission, number: Int): List<WorldFace>? {
    val steps = mission.steps
    return when (val step = steps[number]) {
        is Step.Rise, is Step.Tilt -> null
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
