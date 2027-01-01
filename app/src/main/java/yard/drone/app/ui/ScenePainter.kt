package yard.drone.app.ui

import com.google.android.filament.Box
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance.FloatElement
import com.google.android.filament.RenderableManager
import com.google.android.filament.RenderTarget
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.ToneMapper
import com.google.android.filament.VertexBuffer
import com.google.android.filament.View
import com.google.android.filament.Viewport
import yard.drone.app.sim.AircraftState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executor
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** What the picture is made of when it is drawn, apart from the map itself. */
internal class Shot(
    val eye: AircraftState,
    val width: Int,
    val height: Int,
    val windSpeed: Float = 0f,
    val windTowardDeg: Float = 0f,
    /** Where to draw the drone, or null when [eye] is its own camera. */
    val drone: AircraftState? = null,
    /** 1 in a hover. */
    val propSpeed: Float = 0f,
    /** From high above, haze would hide the map. */
    val hazy: Boolean = true,
    /** 2 makes everything twice as large. */
    val zoom: Float = 1f,
    /** Cars, people, boats and birds. */
    val life: List<Pose> = emptyList(),
    /** Where the pilot's best race was at this moment. */
    val ghost: AircraftState? = null,
    /** Where the picture's lower left corner is on the screen. It may lie outside. */
    val left: Int = 0,
    val bottom: Int = 0,
    /** The flight stands still, and the propellers with it. */
    val held: Boolean = false,
)

/**
 * Everything in the 3D picture and how it is lit. [FlightScene] puts it on the screen.
 * All calls come from one thread. [destroy] has to be called at the end.
 */
internal class ScenePainter(private val engine: Engine, load: (String) -> ByteBuffer) {
    val renderer: Renderer = engine.createRenderer()
    private val scene = engine.createScene()
    private val view: View = engine.createView()
    private val cameraEntity = EntityManager.get().create()
    private val camera: Camera = engine.createCamera(cameraEntity)
    private val sun = EntityManager.get().create()
    private val land: Material = material(load("world.filamat"))
    private val water: Material = material(load("water.filamat"))
    private val glow: Material = material(load("glow.filamat"))
    private val rain: Material = material(load("rain.filamat"))
    private val blur: Material = material(load("blur.filamat"))
    private val model = DroneModel.unpack(load("drone.mesh"))
    private val plain = Plain(engine) { material(load(it)) }

    /** What most things are drawn with, in the full picture and in the light one. */
    private val lands = listOf(land.defaultInstance, plain.land)
    private val grading: ColorGrading = ColorGrading.Builder()
        .toneMapper(ToneMapper.PBRNeutralToneMapper())
        .contrast(1.05f)
        .build(engine)

    private var air = airOf(Daylight.DAY, Weather.CLEAR)
    private var skyTexture: Texture? = null
    private var skybox: Skybox? = null

    /** The sky for the light picture, which takes the colors as they are. Only there when it is needed. */
    private var plainSky: Pair<Skybox, Texture>? = null
    private var skyPicture: ByteBuffer? = null

    /** The sky alone, for the haze, the water, and for the picture that the glass mirrors. */
    private var skyMirror: Texture? = null
    private var skyLight: IndirectLight? = null
    private var surroundings: Surroundings? = null
    private var mirrorHeight = 10f
    private val mirror = WaterMirror(engine, scene)

    /** Pictures since the mirror was last painted, and where the camera was then. */
    private var mirrorAge = Int.MAX_VALUE
    private var mirrorFrom: CameraAxes? = null
    private var mirrorZoom = 1f
    private val still = StillShadows(engine)
    private val drift = WaterDrift()
    private val rainFall = RainFall(RAIN_BOX)
    private var stillReady = false

    /** Stands in while there is no other. */
    private val noShadows: Texture = depthTexture(engine, 1, 1, readable = true)
    private val dotSampler = TextureSampler(TextureSampler.MinFilter.NEAREST, TextureSampler.MagFilter.NEAREST, TextureSampler.WrapMode.CLAMP_TO_EDGE)
    private val plainSampler = TextureSampler(TextureSampler.MagFilter.LINEAR)
    private val skySampler = TextureSampler(
        TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.CLAMP_TO_EDGE,
    )

    /** [middle] is where a part lies that is only drawn close by. [box] is there when it throws a painted shadow. */
    private class Placed(
        val entity: Int, val vertices: VertexBuffer, val indices: IndexBuffer, val material: Material, val middle: FloatArray? = null, val reach: Float = 0f,
        val box: Pair<FloatArray, FloatArray>? = null,
    )

    private var placed: List<Placed> = emptyList()
    private var waterLevel: Float? = null

    /** The parts with water in them, as balls: x, y, z and how far around that they reach. */
    private var wetSpots: List<FloatArray> = emptyList()

    /** Each goal twice: as the next one, and as one that comes later. */
    private var goals: List<Pair<Placed?, Placed?>> = emptyList()
    private var goalsUp: List<Placed> = emptyList()

    /** The bright ones once more, as light, because at night paint alone is dark. */
    private var goalLights: List<Placed?> = emptyList()
    private var goalNow = 0
    private var body: Placed? = null
    private var props: List<Placed> = emptyList()
    private var hubs: List<Placed> = emptyList()

    /** The same propellers when they turn too fast to be seen. */
    private var blurs: List<Placed> = emptyList()
    private var ghost: List<Placed> = emptyList()
    private val crowd = Crowd(engine, scene, land.defaultInstance, { LifeModels.all }, buffers = ::buffersOf)
    private val beams = Crowd(engine, scene, glow.defaultInstance, { listOf(beamFaces()) }, isLight = true, buffers = ::buffersOf)

    /** The pools of light under the street lights. */
    private var lamps: List<Placed> = emptyList()
    private var shower: Placed? = null
    private var moon: Placed? = null
    private var spin = 0f
    private var asked = Sharpness(1f, liveShadows = true, Effects.SOME)

    /** What the sun's shadows are set up for. Null before there is a sun. */
    private var sunFor: Pair<Air, Boolean>? = null
    private val haze = View.FogOptions()

    init {
        view.scene = scene
        view.camera = camera
        view.setVisibleLayers(0xFF, LAND_LAYER or WATER_LAYER or LIGHT_LAYER)
        view.colorGrading = grading
        scene.addEntity(sun)
        engine.isAutomaticInstancingEnabled = true
        renderer.clearOptions = Renderer.ClearOptions().apply {
            clear = true
            // What shows for the moment before the first map is ready.
            clearColor = DoubleArray(4) { if (it < 3) linear(Daylight.DAY.horizon[it]).toDouble() else 1.0 }
        }
        water.defaultInstance.setParameter("mirror", mirror.picture, plainSampler)
        glow.defaultInstance.setParameter("plain", 0f)
        useStill(ready = false)
        use(asked)
    }

    val hasSky: Boolean get() = skybox != null

    /** Light, sky and haze for a time of day. Both are from [Sky.picture], of [SKY_SIZE] and of [REFLECTION_SIZE]. */
    fun showSky(light: Air, picture: ByteBuffer, reflection: ByteBuffer) {
        val oldSkybox = skybox
        val oldTexture = skyTexture
        val oldMirror = skyMirror
        val oldLight = skyLight
        air = light
        val texture = Texture.Builder()
            .width(SKY_SIZE).height(SKY_SIZE).levels(1)
            .sampler(Texture.Sampler.SAMPLER_CUBEMAP)
            .format(Texture.InternalFormat.SRGB8_A8)
            .build(engine)
        upload(texture, SKY_SIZE, picture)
        val small = Texture.Builder()
            .width(REFLECTION_SIZE).height(REFLECTION_SIZE).levels(REFLECTION_LEVELS)
            .sampler(Texture.Sampler.SAMPLER_CUBEMAP)
            .format(Texture.InternalFormat.SRGB8_A8)
            .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
            .build(engine)
        upload(small, REFLECTION_SIZE, reflection)
        // Rougher surfaces mirror a smaller, more washed out copy.
        small.generateMipmaps(engine)
        skyTexture = texture
        skyMirror = small
        val box = Skybox.Builder().environment(texture).showSun(light.moon == null).intensity(light.skyLux).build(engine)
        skybox = box
        skyPicture = picture
        val oldPlain = plainSky
        plainSky = null
        hangSky()
        plain.showSky(light, EXPOSURE)
        plain.haze(light, haze.enabled)
        lightBlur()
        val lit = lightFrom(small)
        skyLight = lit
        scene.indirectLight = lit
        haze.apply {
            distance = light.hazeFrom
            density = light.haze
            heightFalloff = 0.004f
            maximumOpacity = light.hazeMost
            cutOffDistance = 5_000f
            // The haze takes the color that the sky has behind it.
            color = FloatArray(3) { light.skyLux * EXPOSURE }
            skyColor = small
        }
        showHaze()
        water.defaultInstance.apply {
            setParameter("sky", small, skySampler)
            setParameter("skyGain", light.skyLux * EXPOSURE)
            setParameter("sun", light.bright[0], light.bright[1], light.bright[2], GLITTER)
            setParameter("sunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2])
        }
        land.defaultInstance.setParameter("lamps", light.lamps)
        land.defaultInstance.setParameter("wet", if (light.rain) 1f else 0f)
        colorRain()
        if (light.rain) scene.addEntity(drops().entity) else shower?.let { scene.removeEntity(it.entity) }
        moon?.let(::remove)
        moon = light.moon?.let { place(meshOf(moonFaces(it), castsShadow = false), glow, LAND_LAYER, isFar = true) }?.also(::add)
        if (!light.isDark) for (pool in lamps) scene.removeEntity(pool.entity)
        markGoal(goalNow)
        surroundings?.destroy()
        surroundings = null
        placeSun()
        view.bloomOptions = bloom()
        oldSkybox?.let(engine::destroySkybox)
        oldPlain?.let { (box, colors) ->
            engine.destroySkybox(box)
            engine.destroyTexture(colors)
        }
        oldLight?.let(engine::destroyIndirectLight)
        oldTexture?.let(engine::destroyTexture)
        oldMirror?.let(engine::destroyTexture)
        if (placed.isNotEmpty()) {
            paintStill()
            lookAround()
        }
    }

    /** Swaps the map. [waterLevel] is where its water lies, if it has any. */
    fun show(parts: List<MeshPart>, wet: List<MeshPart>, pools: List<MeshPart>, waterLevel: Float, mirrorHeight: Float) {
        placed.forEach(::remove)
        lamps.forEach(::remove)
        lamps = pools.map { place(it, glow, LIGHT_LAYER) }
        placed = parts.map { part -> place(part, land, if (part.castsShadow) LAND_LAYER or STILL_LAYER else LAND_LAYER).also { if (!part.isSmall) add(it) } } + wet.map { place(it, water, WATER_LAYER).also(::add) }
        wetSpots = wet.map { floatArrayOf(it.center[0], it.center[1], it.center[2], hypot(it.half[0], it.half[2])) }
        this.waterLevel = waterLevel.takeIf { wet.isNotEmpty() }
        this.mirrorHeight = mirrorHeight
        if (hasSky) {
            paintStill()
            lookAround()
        }
    }

    /** Paints the shadows of the map as it stands. */
    private fun paintStill() {
        // The small things are only up close to the camera, but all of them throw shadows.
        val away = placed.filter { it.box != null && !scene.hasEntity(it.entity) }
        away.forEach(::add)
        for (one in lands) one.setParameter("wind", 0f, 0f, 0f, 0f)
        // A picture cannot be read while it is painted.
        useStill(ready = false)
        still.paint(renderer, scene, air.sun, stillBoxes(placed.mapNotNull { it.box }))
        useStill(ready = true)
        away.forEach { scene.removeEntity(it.entity) }
    }

    private val timings = Array(4) { Renderer.FrameInfo() }

    /** How long the graphics chip took for a picture just now, or null when the phone does not say. */
    fun chipMs(): Float? {
        val count = renderer.getFrameInfoHistory(timings)
        return timings.take(count).firstOrNull { it.gpuFrameDuration > 0 }?.let { it.gpuFrameDuration / 1_000_000f }
    }

    private fun useStill(ready: Boolean) {
        val far = shadowFar(asked.effects)
        for (one in lands) {
            one.setParameter("still", if (ready) still.picture else noShadows, dotSampler)
            one.setParameter("toStill", FloatElement.MAT4, still.matrix, 0, 1)
            one.setParameter("stillUse", if (ready) 1f else 0f, still.dot, far * 0.7f, far * 0.95f)
        }
        stillReady = ready
    }

    /** Takes the picture that glass and paint mirror, from over the pad. */
    private fun lookAround() {
        val old = surroundings
        // Nothing mirrors them in the light picture.
        if (asked.plain) {
            scene.indirectLight = skyLight
            surroundings = null
            old?.destroy()
            return
        }
        scene.indirectLight = skyLight
        val next = Surroundings(engine, renderer, scene, mirrorHeight, haze)
        scene.indirectLight = next.light(air)
        old?.destroy()
        surroundings = next
    }

    /** Puts up the small things around the camera, and takes down the ones it has left behind. */
    private fun showSmall(eye: DoubleArray, zoom: Float) {
        for (part in if (air.isDark) placed + lamps else placed) {
            val middle = part.middle ?: continue
            val away = hypot(middle[0] - eye[0].toFloat(), middle[2] - eye[2].toFloat()) - part.reach
            val far = SMALL_METERS * zoom * if (asked.plain) 0.5f else 1f
            // A little further out than in, so that nothing comes and goes at the edge.
            if (scene.hasEntity(part.entity)) {
                if (away > far * 1.1f) scene.removeEntity(part.entity)
            } else if (away < far) add(part)
        }
    }

    private fun drops(): Placed = shower ?: place(rainPart(DROPS), rain, LIGHT_LAYER).also { shower = it }

    private fun letItRain(eye: DoubleArray, shot: Shot, seconds: Float) {
        val toward = Math.toRadians(shot.windTowardDeg.toDouble())
        // The wind drives the drops along, and the picture shows them as streaks on their way.
        val speed = doubleArrayOf(sin(toward) * shot.windSpeed, -RAIN_FALLS, -cos(toward) * shot.windSpeed)
        val length = sqrt(speed[0] * speed[0] + speed[1] * speed[1] + speed[2] * speed[2])
        rainFall.step(seconds, speed)
        val moved = rainFall.seenFrom(eye)
        rain.defaultInstance.setParameter("moved", moved[0], moved[1], moved[2])
        rain.defaultInstance.setParameter("way", (speed[0] / length).toFloat(), (speed[1] / length).toFloat(), (speed[2] / length).toFloat())
    }

    /** Whether any water may be in the picture. [half] is the angle from its middle to its corners. */
    private fun seesWater(at: CameraAxes, half: Double): Boolean = wetSpots.any { (x, y, z, r) ->
        val dx = x - at.eye[0]
        val dy = y - at.eye[1]
        val dz = z - at.eye[2]
        val away = sqrt(dx * dx + dy * dy + dz * dz)
        if (away <= r) return@any true
        val off = acos(((dx * at.ahead[0] + dy * at.ahead[1] + dz * at.ahead[2]) / away).coerceIn(-1.0, 1.0))
        off < half + asin(r / away)
    }

    private fun lightFrom(reflections: Texture): IndirectLight = IndirectLight.Builder()
        .reflections(reflections)
        .irradiance(2, air.ambient)
        .intensity(1f / EXPOSURE)
        .build(engine)

    /** Hands over the gates or targets of a challenge, or null where there is nothing to draw. [markGoal] says which are up. */
    fun showGoals(parts: List<Pair<MeshPart?, MeshPart?>>) {
        for ((next, later) in goals) {
            next?.let(::remove)
            later?.let(::remove)
        }
        goalLights.forEach { it?.let(::remove) }
        goalLights = parts.map { (next, _) -> next?.let { place(it, glow, LIGHT_LAYER) } }
        goalsUp = emptyList()
        goals = parts.map { (next, later) -> next?.let(::place) to later?.let(::place) }
    }

    /** The goal at [next] is bright, the ones after it are plain, and the ones before it are gone. */
    fun markGoal(next: Int) {
        goalNow = next
        for (goal in goalsUp) scene.removeEntity(goal.entity)
        goalsUp = goals.drop(next).mapIndexedNotNull { i, (bright, plain) -> if (i == 0) bright else plain } +
            listOfNotNull(goalLights.getOrNull(next).takeIf { air.isDark })
        goalsUp.forEach(::add)
    }

    private fun showDrone(craft: AircraftState?, propSpeed: Float, seconds: Float) {
        if (craft == null) {
            for (part in listOfNotNull(body) + props + hubs + blurs) scene.removeEntity(part.entity)
            return
        }
        val drone = body ?: place(meshOf(model.body, castsShadow = true)).also { body = it }
        if (props.isEmpty()) {
            props = Motors.indices.map { place(meshOf(model.blades(it), castsShadow = false)) }
            hubs = Motors.indices.map { place(meshOf(model.hub, castsShadow = false)) }
            blurs = Motors.indices.map { place(meshOf(blurFaces(turnsLeft(it)), castsShadow = false), blur, LAND_LAYER) }
            lightBlur()
        }
        if (!scene.hasEntity(drone.entity)) (hubs + drone).forEach(::add)
        val fast = propSpeed > BLUR_FROM
        val turning = if (fast) blurs else props
        if (!scene.hasEntity(turning[0].entity)) {
            for (part in if (fast) props else blurs) scene.removeEntity(part.entity)
            turning.forEach(::add)
        }
        spin = (spin + propSpeed * SPIN_PER_SECOND * seconds) % (2f * Math.PI.toFloat())
        val transforms = engine.transformManager
        transforms.setTransform(transforms.getInstance(drone.entity), placeOnCraft(craft))
        for ((i, motor) in Motors.withIndex()) {
            val at = placeOnCraft(craft, motor, (if (turnsLeft(i)) -spin else spin) + i * 1.3f)
            for (part in listOf(turning[i], hubs[i])) transforms.setTransform(transforms.getInstance(part.entity), at)
        }
    }

    /** The blur takes no light of its own accord. */
    private fun lightBlur() = blur.defaultInstance.run {
        setParameter("light", if (air.isDark) 0.10f else if (air.sunLux < 70_000f) 0.7f else 1f)
        setParameter("tip", linear(PropTip.red) * 0.7f, linear(PropTip.green) * 0.7f, linear(PropTip.blue) * 0.7f)
        setParameter("plain", if (asked.plain) 1f else 0f)
    }

    /** Solid, so that it shows against a bright sky, and glowing, so that it shows at night. */
    private fun showGhost(craft: AircraftState?) {
        if (craft == null) {
            for (part in ghost) scene.removeEntity(part.entity)
            return
        }
        if (ghost.isEmpty()) {
            val part = meshOf(ghostFaces(model), castsShadow = false)
            ghost = listOf(place(part), place(part, glow, LIGHT_LAYER))
        }
        val at = placeOnCraft(craft)
        for (part in ghost) {
            if (!scene.hasEntity(part.entity)) add(part)
            engine.transformManager.setTransform(engine.transformManager.getInstance(part.entity), at)
        }
    }

    /** Hangs up the sky that goes with the picture. */
    private fun hangSky() {
        if (!asked.plain) {
            scene.skybox = skybox
            return
        }
        val picture = skyPicture ?: return
        val (box, _) = plainSky ?: run {
            val colors = Texture.Builder()
                .width(SKY_SIZE).height(SKY_SIZE).levels(1)
                .sampler(Texture.Sampler.SAMPLER_CUBEMAP)
                .format(Texture.InternalFormat.RGBA8)
                .build(engine)
            upload(colors, SKY_SIZE, picture)
            // The finishing pass would make the sky a little darker, so that the haze and the sky meet.
            val gain = onScreen(air.horizon, air.skyLux * EXPOSURE).sum() / air.horizon.sum()
            (Skybox.Builder().environment(colors).showSun(air.moon == null).intensity(gain / EXPOSURE).build(engine) to colors).also { plainSky = it }
        }
        scene.skybox = box
    }

    /** Rain is as bright as the sky it falls from. */
    private fun colorRain() = rain.defaultInstance.setParameter(
        "color", air.horizon[0], air.horizon[1], air.horizon[2], if (air.isDark) 0.30f else 0.36f,
    )

    private fun look(material: Material) = when {
        !asked.plain -> material.defaultInstance
        material === land -> plain.land
        material === water -> plain.water
        else -> material.defaultInstance
    }

    /** Changes between the full picture and the light one. */
    private fun dress() {
        val looks = engine.renderableManager
        val single = placed + goals.flatMap { listOfNotNull(it.first, it.second) } + listOfNotNull(body) + props + hubs + ghost
        for (one in single) looks.setMaterialInstanceAt(looks.getInstance(one.entity), 0, look(one.material))
        crowd.wear(look(land))
        glow.defaultInstance.setParameter("plain", if (asked.plain) 1f else 0f)
        lightBlur()
        view.isPostProcessingEnabled = !asked.plain
        showHaze()
        if (!hasSky) return
        colorRain()
        hangSky()
        if (!asked.plain && surroundings == null && placed.isNotEmpty()) lookAround()
    }

    /** The light picture works out its own haze. */
    private fun showHaze() {
        view.fogOptions = if (asked.plain) View.FogOptions() else haze
        plain.haze(air, haze.enabled)
    }

    fun use(next: Sharpness) {
        val changes = next.plain != asked.plain
        asked = next
        if (changes) dress()
        val best = next.effects == Effects.ALL
        view.dynamicResolutionOptions = View.DynamicResolutionOptions().apply {
            enabled = next.scale < 1f && !next.plain
            homogeneousScaling = true
            minScale = next.scale
            maxScale = next.scale
            quality = View.QualityLevel.LOW
        }
        view.setShadowingEnabled(next.liveShadows)
        land.defaultInstance.setParameter("detail", if (next.detail) 1f else 0f)
        view.setShadowType(if (best) View.ShadowType.DPCF else View.ShadowType.PCF)
        view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply { enabled = best }
        view.ambientOcclusionOptions = View.AmbientOcclusionOptions().apply {
            enabled = next.effects >= Effects.MANY
            radius = 0.8f
            power = 1.2f
            intensity = 1.1f
            resolution = 0.5f
            // Without this, flat ground shades itself in a fine pattern.
            bias = 0.02f
            quality = if (best) View.QualityLevel.MEDIUM else View.QualityLevel.LOW
            lowPassFilter = View.QualityLevel.HIGH
            upsampling = if (best) View.QualityLevel.HIGH else View.QualityLevel.LOW
        }
        view.bloomOptions = bloom()
        useStill(stillReady)
        mirrorAge = Int.MAX_VALUE
        if (hasSky) placeSun()
    }

    private fun bloom() = View.BloomOptions().apply {
        val seen = asked.effects >= Effects.SOME
        enabled = (seen || asked.faintGlow) && !asked.plain
        strength = if (seen) air.bloom else FAINT_GLOW
        resolution = if (seen) 256 else 32
        levels = if (seen) 5 else 3
        threshold = true
    }

    /** How far off the live shadows end and the painted ones are alone. */
    private fun shadowFar(effects: Effects) = if (effects == Effects.ALL) 130f else 70f

    private fun placeSun() {
        val high = asked.effects == Effects.ALL
        if (sunFor == air to high) return
        engine.lightManager.destroy(sun)
        LightManager.Builder(LightManager.Type.SUN)
            .color(air.sunColor[0], air.sunColor[1], air.sunColor[2])
            .intensity(air.sunLux)
            .direction(-air.sun[0], -air.sun[1], -air.sun[2])
            .sunAngularRadius(air.sunRadius)
            .sunHaloSize(6f)
            .sunHaloFalloff(60f)
            .castShadows(true)
            .shadowOptions(
                LightManager.ShadowOptions().apply {
                    mapSize = if (high) 2048 else 1024
                    shadowCascades = if (high) 3 else 2
                    shadowFar = shadowFar(asked.effects)
                    stable = true
                },
            )
            .build(engine, sun)
        sunFor = air to high
    }

    /** Draws one picture onto [chain]. False means the graphics chip is still busy with earlier ones. */
    fun draw(chain: SwapChain, frameNanos: Long, shot: Shot, seconds: Float, clock: Float): Boolean {
        val width = shot.width
        val height = shot.height
        view.viewport = Viewport(shot.left, shot.bottom, width, height)
        if (haze.enabled != shot.hazy) {
            haze.enabled = shot.hazy
            showHaze()
        }
        camera.setProjection(Math.toDegrees(fovAt(shot.zoom)), width.toDouble() / height, NEAR, FAR, Camera.Fov.HORIZONTAL)
        val at = cameraAxes(shot.eye)
        showDrone(shot.drone.takeIf { placed.isNotEmpty() }, shot.propSpeed, if (shot.held) 0f else seconds)
        showGhost(shot.ghost.takeIf { placed.isNotEmpty() })
        showSmall(at.eye, shot.zoom)
        crowd.show(if (placed.isEmpty()) emptyList() else shot.life)
        beams.show(if (air.isDark && placed.isNotEmpty()) shot.life.filter { it.shines } else emptyList())
        if (air.rain) letItRain(at.eye, shot, seconds)
        moon?.let { move(it, at.eye) }
        camera.lookAt(
            at.eye[0], at.eye[1], at.eye[2],
            at.eye[0] + at.ahead[0], at.eye[1] + at.ahead[1], at.eye[2] + at.ahead[2],
            at.up[0], at.up[1], at.up[2],
        )
        val toward = Math.toRadians(shot.windTowardDeg.toDouble())
        val east = sin(toward).toFloat() * shot.windSpeed / 10f
        val south = -cos(toward).toFloat() * shot.windSpeed / 10f
        for (one in lands) one.setParameter("wind", east, south, clock, 0f)
        drift.step(seconds, east, south)
        for (one in listOf(water.defaultInstance, plain.water)) {
            one.setParameter("blow", drift.blow)
            one.setParameter("drift", drift.offset(0), drift.offset(1), drift.offset(2), drift.offset(3))
        }
        water.defaultInstance.setParameter("driftSmall", drift.offset(4), drift.offset(5))
        // The drone is too small for the other shadows, and its own shows how high it flies.
        val craft = shot.drone.takeIf { placed.isNotEmpty() }
        for (one in lands) one.setParameter("craft", craft?.x ?: 0f, craft?.y ?: 0f, -(craft?.z ?: 0f), if (craft == null) 0f else 1f)

        val level = waterLevel
        val mirrors = level != null && hasSky && shot.hazy && asked.effects >= Effects.SOME && shot.eye.y > level &&
            seesWater(at, fovAt(shot.zoom) * 0.6)
        water.defaultInstance.setParameter("mirrored", if (mirrors) 1f else 0f)
        var paints = false
        if (mirrors) {
            val best = asked.effects == Effects.ALL
            val share = asked.scale * if (best) 0.6f else 0.4f
            if (mirror.fit((width * share).toInt(), (height * share).toInt())) {
                water.defaultInstance.setParameter("mirror", mirror.picture, plainSampler)
                mirrorAge = Int.MAX_VALUE
            }
            // Every other picture is enough, unless the view has jumped.
            paints = best || mirrorAge > 0 || shot.zoom != mirrorZoom || mirrorFrom?.isNear(at) != true
        }
        if (paints) {
            mirror.aim(camera, width.toDouble() / height, shot.zoom.toDouble(), level!!.toDouble(), haze)
            water.defaultInstance.setParameter("toMirror", FloatElement.MAT4, mirror.toMirror, 0, 1)
            mirrorFrom = at
            mirrorZoom = shot.zoom
        }
        if (!renderer.beginFrame(chain, frameNanos)) {
            // The mirror was aimed but not painted.
            if (paints) mirrorAge = Int.MAX_VALUE
            return false
        }
        if (paints) renderer.render(mirror.view)
        mirrorAge = if (paints) 0 else mirrorAge.coerceAtMost(1_000) + 1
        renderer.render(view)
        return true
    }

    /** Whether the view from [other] is almost the same. */
    private fun CameraAxes.isNear(other: CameraAxes): Boolean {
        val moved = sqrt((0..2).sumOf { (eye[it] - other.eye[it]).let { d -> d * d } })
        return moved < 1.5 && (0..2).sumOf { ahead[it] * other.ahead[it] } > 0.99
    }

    /**
     * Draws the last picture once more, in another size, and hands over its pixels from the top left.
     * It must have the same shape. Not between the start and the end of a frame.
     */
    fun still(size: PictureSize, executor: Executor, done: (ByteBuffer) -> Unit) {
        val picture = Texture.Builder()
            .width(size.width).height(size.height).levels(1)
            .usage(Texture.Usage.COLOR_ATTACHMENT or Texture.Usage.SAMPLEABLE or Texture.Usage.BLIT_SRC)
            .format(Texture.InternalFormat.RGBA8)
            .build(engine)
        // The light picture is painted right onto it, and has to know what is in front.
        val depth = depthTexture(engine, size.width, size.height)
        val target = RenderTarget.Builder()
            .texture(RenderTarget.AttachmentPoint.COLOR, picture)
            .texture(RenderTarget.AttachmentPoint.DEPTH, depth)
            .build(engine)
        view.viewport = Viewport(0, 0, size.width, size.height)
        view.renderTarget = target
        view.dynamicResolutionOptions = View.DynamicResolutionOptions().apply { enabled = false }
        renderer.renderStandaloneView(view)
        view.renderTarget = null
        use(asked)
        val pixels = ByteBuffer.allocateDirect(size.width * size.height * 4).order(ByteOrder.nativeOrder())
        renderer.readPixels(
            target, 0, 0, size.width, size.height,
            Texture.PixelBufferDescriptor(pixels, Texture.Format.RGBA, Texture.Type.UBYTE, 1, 0, 0, 0, executor) { done(pixels) },
        )
        engine.destroyRenderTarget(target)
        engine.destroyTexture(picture)
        engine.destroyTexture(depth)
    }

    fun destroy() {
        clear()
        crowd.destroy()
        beams.destroy()
        surroundings?.destroy()
        mirror.destroy()
        still.destroy()
        engine.destroyTexture(noShadows)
        plain.destroy()
        plainSky?.let { (box, colors) ->
            engine.destroySkybox(box)
            engine.destroyTexture(colors)
        }
        skybox?.let(engine::destroySkybox)
        skyLight?.let(engine::destroyIndirectLight)
        skyTexture?.let(engine::destroyTexture)
        skyMirror?.let(engine::destroyTexture)
        engine.destroyColorGrading(grading)
        engine.destroyEntity(sun)
        engine.destroyRenderer(renderer)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyCameraComponent(cameraEntity)
        engine.destroyMaterial(land)
        engine.destroyMaterial(water)
        engine.destroyMaterial(glow)
        engine.destroyMaterial(rain)
        engine.destroyMaterial(blur)
        EntityManager.get().destroy(sun)
        EntityManager.get().destroy(cameraEntity)
    }

    private fun clear() {
        showGoals(emptyList())
        placed.forEach(::remove)
        placed = emptyList()
        lamps.forEach(::remove)
        lamps = emptyList()
        shower?.let(::remove)
        shower = null
        moon?.let(::remove)
        moon = null
        body?.let(::remove)
        body = null
        props.forEach(::remove)
        props = emptyList()
        hubs.forEach(::remove)
        hubs = emptyList()
        blurs.forEach(::remove)
        blurs = emptyList()
        ghost.forEach(::remove)
        ghost = emptyList()
    }

    private fun add(part: Placed) = scene.addEntity(part.entity)

    private fun remove(part: Placed) {
        scene.removeEntity(part.entity)
        engine.destroyEntity(part.entity)
        engine.destroyVertexBuffer(part.vertices)
        engine.destroyIndexBuffer(part.indices)
        EntityManager.get().destroy(part.entity)
    }

    private fun place(part: MeshPart): Placed = place(part, land, LAND_LAYER)

    private fun buffersOf(part: MeshPart): Pair<VertexBuffer, IndexBuffer> {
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
        return vertices to indices
    }

    private fun move(part: Placed, to: DoubleArray) {
        val matrix = FloatArray(16) { if (it % 5 == 0) 1f else 0f }
        for (axis in 0..2) matrix[12 + axis] = to[axis].toFloat()
        engine.transformManager.setTransform(engine.transformManager.getInstance(part.entity), matrix)
    }

    /** What [isFar] is not dimmed by the haze. */
    private fun place(part: MeshPart, material: Material, layer: Int, isFar: Boolean = false): Placed {
        val (vertices, indices) = buffersOf(part)
        val entity = EntityManager.get().create()
        RenderableManager.Builder(1)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices)
            .material(0, look(material))
            .boundingBox(Box(part.center, part.half))
            .layerMask(0xFF, layer)
            .castShadows(part.castsShadow)
            .receiveShadows(layer != LIGHT_LAYER && !isFar)
            .fog(!isFar)
            .build(engine, entity)
        engine.transformManager.create(entity)
        return Placed(
            entity, vertices, indices, material, part.center.takeIf { part.isSmall }, hypot(part.half[0], part.half[2]),
            if (layer and STILL_LAYER != 0) part.center to part.half else null,
        )
    }

    private fun material(code: ByteBuffer): Material = Material.Builder().payload(code, code.remaining()).build(engine)

    private fun upload(texture: Texture, size: Int, pixels: ByteBuffer) = texture.setImage(
        engine, 0, 0, 0, 0, size, size, 6,
        Texture.PixelBufferDescriptor(pixels, Texture.Format.RGBA, Texture.Type.UBYTE),
    )

    /** A small picture of everything around the pad, taken once for each map and time of day. */
    private inner class Surroundings(
        private val engine: Engine, renderer: Renderer, scene: Scene, height: Float, fog: View.FogOptions,
    ) {
        private val picture = Texture.Builder()
            .width(REFLECTION_SIZE).height(REFLECTION_SIZE).levels(REFLECTION_LEVELS)
            .sampler(Texture.Sampler.SAMPLER_CUBEMAP)
            .format(Texture.InternalFormat.SRGB8_A8)
            .usage(Texture.Usage.COLOR_ATTACHMENT or Texture.Usage.SAMPLEABLE or Texture.Usage.GEN_MIPMAPPABLE)
            .build(engine)
        private var light: IndirectLight? = null

        init {
            val depth = depthTexture(engine, REFLECTION_SIZE, REFLECTION_SIZE)
            val eye = EntityManager.get().create()
            val lens = engine.createCamera(eye)
            lens.setProjection(90.0, 1.0, 0.5, FAR, Camera.Fov.VERTICAL)
            val h = height.toDouble()
            val sides = ArrayList<Pair<View, RenderTarget>>()
            for ((face, way) in WAYS) {
                val (ahead, up) = way
                lens.lookAt(0.0, h, 0.0, ahead[0], h + ahead[1], ahead[2], up[0], up[1], up[2])
                val target = RenderTarget.Builder()
                    .texture(RenderTarget.AttachmentPoint.COLOR, picture)
                    .face(RenderTarget.AttachmentPoint.COLOR, face)
                    .texture(RenderTarget.AttachmentPoint.DEPTH, depth)
                    .build(engine)
                val side = plainView(engine, scene, lens, REFLECTION_SIZE, REFLECTION_SIZE, fog)
                side.renderTarget = target
                renderer.renderStandaloneView(side)
                sides += side to target
            }
            picture.generateMipmaps(engine)
            for ((side, target) in sides) {
                engine.destroyView(side)
                engine.destroyRenderTarget(target)
            }
            engine.destroyTexture(depth)
            engine.destroyCameraComponent(eye)
            EntityManager.get().destroy(eye)
        }

        fun light(day: Air): IndirectLight = IndirectLight.Builder()
            .reflections(picture)
            .irradiance(2, day.ambient)
            .intensity(1f / EXPOSURE)
            .build(engine).also { light = it }

        fun destroy() {
            light?.let(engine::destroyIndirectLight)
            engine.destroyTexture(picture)
        }
    }

    companion object {
        const val SKY_SIZE = 512
        const val REFLECTION_SIZE = 128
        private const val REFLECTION_LEVELS = 8
        const val LAND_LAYER = 1
        const val WATER_LAYER = 2

        /** Lamplight and rain, which nothing mirrors. */
        const val LIGHT_LAYER = 4

        /** What stands still and throws a painted shadow. */
        const val STILL_LAYER = 8

        /** Too faint to see. */
        private const val FAINT_GLOW = 0.01f
        private const val DROPS = 1_400

        /** How fast rain falls, in m/s, and the size of the box it is drawn in. The material knows the box too. */
        private const val RAIN_FALLS = 9.0
        private val RAIN_BOX = doubleArrayOf(26.0, 16.0, 26.0)
        const val NEAR = 0.1

        /** How far off the small things of a map are still drawn. */
        const val SMALL_METERS = 210f
        const val FAR = 2_500.0

        /** What Filament's usual camera makes of one lux: f/16, 1/125 s, ISO 100. */
        private const val EXPOSURE = 1f / (1.2f * 32_000f)
        private const val GLITTER = 9f

        /** Radians. Far slower than real propellers, which would only flicker on a screen. */
        private const val SPIN_PER_SECOND = 38f

        /** From this share of the speed in a hover on, a propeller is a blur. */
        private const val BLUR_FROM = 0.5f

        /** For each side of the box: where the camera looks, and which way is up in the texture. */
        private val WAYS = listOf(
            Texture.CubemapFace.POSITIVE_X to (doubleArrayOf(1.0, 0.0, 0.0) to doubleArrayOf(0.0, -1.0, 0.0)),
            Texture.CubemapFace.NEGATIVE_X to (doubleArrayOf(-1.0, 0.0, 0.0) to doubleArrayOf(0.0, -1.0, 0.0)),
            Texture.CubemapFace.POSITIVE_Y to (doubleArrayOf(0.0, 1.0, 0.0) to doubleArrayOf(0.0, 0.0, 1.0)),
            Texture.CubemapFace.NEGATIVE_Y to (doubleArrayOf(0.0, -1.0, 0.0) to doubleArrayOf(0.0, 0.0, -1.0)),
            Texture.CubemapFace.POSITIVE_Z to (doubleArrayOf(0.0, 0.0, 1.0) to doubleArrayOf(0.0, -1.0, 0.0)),
            Texture.CubemapFace.NEGATIVE_Z to (doubleArrayOf(0.0, 0.0, -1.0) to doubleArrayOf(0.0, -1.0, 0.0)),
        )

        private fun linear(value: Float): Float = Math.pow(value.toDouble(), 2.2).toFloat()
    }
}

/** A view for a picture that only shows up inside another one: no shadows, no finishing touches, no water. */
internal fun plainView(engine: Engine, scene: Scene, camera: Camera, width: Int, height: Int, fog: View.FogOptions): View =
    engine.createView().apply {
        this.scene = scene
        this.camera = camera
        viewport = Viewport(0, 0, width, height)
        isPostProcessingEnabled = false
        setShadowingEnabled(false)
        setVisibleLayers(0xFF, ScenePainter.LAND_LAYER)
        fogOptions = fog
    }

internal fun depthTexture(engine: Engine, width: Int, height: Int, readable: Boolean = false): Texture = Texture.Builder()
    .width(width).height(height).levels(1)
    .usage(if (readable) Texture.Usage.DEPTH_ATTACHMENT or Texture.Usage.SAMPLEABLE else Texture.Usage.DEPTH_ATTACHMENT)
    .format(Texture.InternalFormat.DEPTH24)
    .build(engine)
