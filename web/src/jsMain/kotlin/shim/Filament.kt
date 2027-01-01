@file:Suppress("unused", "UNUSED_PARAMETER", "FunctionName")

package com.google.android.filament

import org.khronos.webgl.Float32Array
import org.khronos.webgl.Uint32Array
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.get
import org.khronos.webgl.set
import java.nio.ByteBuffer
import java.util.concurrent.Executor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/*
 * Filament as Yard knows it from Android, on top of Filament's own build for the browser. The two are the same
 * engine with the same materials, but the one for the browser can be asked for a little less. Where something is
 * missing there, the comments say what takes its place.
 */

/** Everything in Filament's script. */
private val F: dynamic get() = js("window").Filament

private fun of(group: String, name: String): dynamic = F[group][name]

private fun options(fill: (dynamic) -> Unit): dynamic {
    val it: dynamic = js("({})")
    fill(it)
    return it
}

private fun three(x: Number, y: Number, z: Number): dynamic = arrayOf(x, y, z)

/** Android knows an entity by its number, and the browser by an object. */
private object Entities {
    private val all = HashMap<Int, dynamic>()

    fun add(entity: dynamic): Int {
        val id = entity.getId().unsafeCast<Int>()
        all[id] = entity
        return id
    }

    operator fun get(id: Int): dynamic = all[id]

    fun remove(id: Int): dynamic = all.remove(id)
}

/** What a component manager hands out has to be given back each time. */
private inline fun <T> with(manager: dynamic, entity: Int, use: (dynamic) -> T): T {
    val instance = manager.getInstance(Entities[entity])
    try {
        return use(instance)
    } finally {
        instance.delete()
    }
}

class EntityManager private constructor() {
    private val js: dynamic get() = F.EntityManager.get()

    fun create(): Int = Entities.add(js.create())

    fun destroy(entity: Int) {
        val it = Entities.remove(entity) ?: return
        js.destroy(it)
        it.delete()
    }

    companion object {
        private val one = EntityManager()

        fun get() = one
    }
}

class SwapChain internal constructor(internal val js: dynamic)

class Engine private constructor(internal val js: dynamic) {
    val transformManager = TransformManager(js.getTransformManager())
    val renderableManager = RenderableManager(js.getRenderableManager())
    val lightManager = LightManager(js)
    var isAutomaticInstancingEnabled: Boolean
        get() = js.isAutomaticInstancingEnabled()
        set(value) {
            js.setAutomaticInstancingEnabled(value)
        }

    fun createSwapChain() = SwapChain(js.createSwapChain())

    fun createRenderer() = Renderer(this, js.createRenderer())

    fun createView() = View(js.createView())

    fun createScene() = Scene(js.createScene())

    fun createCamera(entity: Int) = Camera(js.createCamera(Entities[entity]))

    fun destroyRenderer(it: Renderer) = js.destroyRenderer(it.js)

    fun destroyView(it: View) = js.destroyView(it.js)

    fun destroyScene(it: Scene) = js.destroyScene(it.js)

    fun destroyCameraComponent(entity: Int) = js.destroyCameraComponent(Entities[entity])

    fun destroyEntity(entity: Int) = js.destroyEntity(Entities[entity])

    fun destroyMaterial(it: Material) = js.destroyMaterial(it.js)

    fun destroyTexture(it: Texture) {
        if (it.made != null) js.destroyTexture(it.made)
    }

    fun destroyRenderTarget(it: RenderTarget) = js.destroyRenderTarget(it.js)

    fun destroySkybox(it: Skybox) = js.destroySkybox(it.js)

    fun destroyIndirectLight(it: IndirectLight) = js.destroyIndirectLight(it.js)

    fun destroyColorGrading(it: ColorGrading) = js.destroyColorGrading(it.js)

    fun destroyVertexBuffer(it: VertexBuffer) = js.destroyVertexBuffer(it.js)

    fun destroyIndexBuffer(it: IndexBuffer) = js.destroyIndexBuffer(it.js)

    /** In the browser nothing is drawn until the engine is told to, because there is no thread that does it. */
    internal fun execute() = js.execute()

    companion object {
        /** Null when the browser has no WebGL 2. [canvas] is where the picture goes. */
        fun create(canvas: dynamic): Engine? = try {
            val engine = F.Engine.create(
                canvas,
                options {
                    // For the light picture, which has nothing else to smooth its edges.
                    it.antialias = true
                    it.powerPreference = "high-performance"
                },
            )
            if (engine == null) null else Engine(engine)
        } catch (_: Throwable) {
            null
        }
    }
}

class Renderer internal constructor(private val engine: Engine, internal val js: dynamic) {
    class ClearOptions {
        var clear = false
        var clearColor = DoubleArray(4)
    }

    class FrameInfo {
        val gpuFrameDuration = 0L
    }

    var clearOptions: ClearOptions = ClearOptions()
        set(value) {
            field = value
            js.setClearOptions(
                options {
                    it.clear = value.clear
                    it.clearColor = value.clearColor.toTypedArray()
                },
            )
        }

    /** The browser does not say how long the chip took. */
    fun getFrameInfoHistory(into: Array<FrameInfo>) = 0

    fun beginFrame(chain: SwapChain, nanos: Long): Boolean = js.beginFrame(chain.js)

    fun render(view: View) = js.renderView(view.js)

    fun endFrame() {
        js.endFrame()
        engine.execute()
    }

    fun renderStandaloneView(view: View) {
        js.renderStandaloneView(view.js)
        engine.execute()
    }

    fun readPixels(target: RenderTarget, x: Int, y: Int, width: Int, height: Int, into: Texture.PixelBufferDescriptor) {
        js.readPixels(target.js, x, y, width, height, of("PixelDataFormat", "RGBA"), of("PixelDataType", "UBYTE")) { bytes: dynamic ->
            into.pixels.bytes().set(bytes.unsafeCast<Uint8Array>())
            into.executor?.execute { into.done() }
        }
        engine.execute()
    }
}

class Viewport(val left: Int, val bottom: Int, val width: Int, val height: Int)

class View internal constructor(internal val js: dynamic) {
    enum class QualityLevel { LOW, MEDIUM, HIGH }

    enum class ShadowType { PCF, DPCF }

    class FogOptions {
        var enabled = false
        var distance = 0f
        var density = 0.1f
        var heightFalloff = 1f
        var maximumOpacity = 1f
        var cutOffDistance = Float.POSITIVE_INFINITY
        var color = floatArrayOf(1f, 1f, 1f)
        var skyColor: Texture? = null
    }

    class DynamicResolutionOptions {
        var enabled = false
        var homogeneousScaling = false
        var minScale = 0.5f
        var maxScale = 1f
        var quality = QualityLevel.LOW
    }

    class MultiSampleAntiAliasingOptions {
        var enabled = false
    }

    class AmbientOcclusionOptions {
        var enabled = false
        var radius = 0.3f
        var power = 1f
        var intensity = 1f
        var resolution = 0.5f
        var bias = 0.0005f
        var quality = QualityLevel.LOW
        var lowPassFilter = QualityLevel.MEDIUM
        var upsampling = QualityLevel.LOW
    }

    class BloomOptions {
        var enabled = false
        var strength = 0.1f
        var resolution = 384
        var levels = 6
        var threshold = true
    }

    private fun quality(of: QualityLevel): dynamic = of("View\$QualityLevel", of.name)

    var scene: Scene? = null
        set(value) {
            field = value
            js.setScene(value?.js)
        }
    var camera: Camera? = null
        set(value) {
            field = value
            js.setCamera(value?.js)
        }
    var colorGrading: ColorGrading? = null
        set(value) {
            field = value
            js.setColorGrading(value?.js)
        }
    var viewport = Viewport(0, 0, 0, 0)
        set(value) {
            val old = field
            if (old.left == value.left && old.bottom == value.bottom && old.width == value.width && old.height == value.height) return
            field = value
            js.setViewport(arrayOf(value.left, value.bottom, value.width, value.height))
        }
    var renderTarget: RenderTarget? = null
        set(value) {
            field = value
            js.setRenderTarget(value?.js)
        }
    var isPostProcessingEnabled = true
        set(value) {
            field = value
            js.setPostProcessingEnabled(value)
        }
    var isFrontFaceWindingInverted = false
        set(value) {
            field = value
            js.setFrontFaceWindingInverted(value)
        }

    /** Here the haze cannot take the color of the sky behind it, so it takes what the sky has along the horizon. */
    var fogOptions = FogOptions()
        set(value) {
            field = value
            js.setFogOptions(
                options {
                    val sky = value.skyColor?.horizon ?: floatArrayOf(1f, 1f, 1f)
                    it.enabled = value.enabled
                    it.distance = value.distance
                    it.density = value.density
                    it.heightFalloff = value.heightFalloff
                    it.maximumOpacity = value.maximumOpacity
                    it.cutOffDistance = value.cutOffDistance
                    it.color = three(value.color[0] * sky[0], value.color[1] * sky[1], value.color[2] * sky[2])
                },
            )
        }
    var dynamicResolutionOptions = DynamicResolutionOptions()
        set(value) {
            field = value
            val wanted = options {
                it.enabled = value.enabled
                it.homogeneousScaling = value.homogeneousScaling
                it.minScale = arrayOf(value.minScale, value.minScale)
                it.maxScale = arrayOf(value.maxScale, value.maxScale)
                it.quality = quality(value.quality)
            }
            js.setDynamicResolutionOptions(js.setDynamicResolutionOptionsDefaults(wanted))
        }
    var multiSampleAntiAliasingOptions = MultiSampleAntiAliasingOptions()
        set(value) {
            field = value
            js.setMultiSampleAntiAliasingOptions(options { it.enabled = value.enabled })
        }
    var ambientOcclusionOptions = AmbientOcclusionOptions()
        set(value) {
            field = value
            js.setAmbientOcclusionOptions(
                options {
                    it.enabled = value.enabled
                    it.radius = value.radius
                    it.power = value.power
                    it.intensity = value.intensity
                    it.resolution = value.resolution
                    it.bias = value.bias
                    it.quality = quality(value.quality)
                    it.lowPassFilter = quality(value.lowPassFilter)
                    it.upsampling = quality(value.upsampling)
                },
            )
        }
    var bloomOptions = BloomOptions()
        set(value) {
            field = value
            js.setBloomOptions(
                options {
                    it.enabled = value.enabled
                    it.strength = value.strength
                    it.resolution = value.resolution
                    it.levels = value.levels
                    it.threshold = value.threshold
                },
            )
        }

    fun setVisibleLayers(select: Int, values: Int) = js.setVisibleLayers(select, values)

    fun setShadowingEnabled(on: Boolean) = js.setShadowingEnabled(on)

    fun setShadowType(type: ShadowType) = js.setShadowType(of("View\$ShadowType", type.name))
}

class Scene internal constructor(internal val js: dynamic) {
    /** Asked for often, and much quicker to look up on this side. */
    private val inside = HashSet<Int>()
    var skybox: Skybox? = null
        set(value) {
            field = value
            js.setSkybox(value?.js)
        }
    var indirectLight: IndirectLight? = null
        set(value) {
            field = value
            js.setIndirectLight(value?.js)
        }

    fun addEntity(entity: Int) {
        if (inside.add(entity)) js.addEntity(Entities[entity])
    }

    fun removeEntity(entity: Int) {
        if (inside.remove(entity)) js.remove(Entities[entity])
    }

    fun hasEntity(entity: Int) = entity in inside
}

class Camera internal constructor(internal val js: dynamic) {
    enum class Projection { PERSPECTIVE, ORTHO }

    enum class Fov { VERTICAL, HORIZONTAL }

    fun setProjection(degrees: Double, aspect: Double, near: Double, far: Double, way: Fov) =
        js.setProjectionFov(degrees, aspect, near, far, of("Camera\$Fov", way.name))

    fun setProjection(kind: Projection, left: Double, right: Double, bottom: Double, top: Double, near: Double, far: Double) =
        js.setProjection(of("Camera\$Projection", kind.name), left, right, bottom, top, near, far)

    /** One lens both for drawing and for what can be left out. The app has a wider one for the second. */
    fun setCustomProjection(lens: DoubleArray, culling: DoubleArray, near: Double, far: Double) = js.setCustomProjection(lens, near, far)

    fun setModelMatrix(model: DoubleArray) = js.setModelMatrix(model)

    fun getModelMatrix(into: DoubleArray): DoubleArray {
        val now = js.getModelMatrix()
        for (i in 0..15) into[i] = now[i].unsafeCast<Double>()
        return into
    }

    fun lookAt(
        eyeX: Double, eyeY: Double, eyeZ: Double, atX: Double, atY: Double, atZ: Double, upX: Double, upY: Double, upZ: Double,
    ) = js.lookAt(three(eyeX, eyeY, eyeZ), three(atX, atY, atZ), three(upX, upY, upZ))
}

class Material private constructor(internal val js: dynamic) {
    val defaultInstance = MaterialInstance(js.getDefaultInstance())

    class Builder {
        private lateinit var code: ByteBuffer

        fun payload(code: ByteBuffer, size: Int) = apply { this.code = code }

        fun build(engine: Engine) = Material(engine.js.createMaterial(code.bytes()))
    }
}

class MaterialInstance internal constructor(internal val js: dynamic) {
    enum class FloatElement { FLOAT3, MAT4 }

    fun setParameter(name: String, x: Float) = js.setFloatParameter(name, x)

    fun setParameter(name: String, x: Float, y: Float) = js.setFloat2Parameter(name, arrayOf(x, y))

    fun setParameter(name: String, x: Float, y: Float, z: Float) = js.setFloat3Parameter(name, three(x, y, z))

    fun setParameter(name: String, x: Float, y: Float, z: Float, w: Float) = js.setFloat4Parameter(name, arrayOf(x, y, z, w))

    fun setParameter(name: String, texture: Texture, sampler: TextureSampler) = js.setTextureParameter(name, texture.js, sampler.js)

    /**
     * There is no call for a list of numbers here. But four times three of them lie in the chip's memory just
     * as the four columns of a matrix do, each with a gap after it.
     */
    fun setParameter(name: String, kind: FloatElement, values: FloatArray, from: Int, count: Int) = when (kind) {
        FloatElement.MAT4 -> js.setMat4Parameter(name, values)
        FloatElement.FLOAT3 -> {
            check(count == 4)
            js.setMat4Parameter(name, FloatArray(16) { if (it % 4 == 3) 0f else values[from + it / 4 * 3 + it % 4] })
        }
    }
}

class TextureSampler(min: MinFilter, mag: MagFilter, wrap: WrapMode) {
    constructor(mag: MagFilter) : this(if (mag == MagFilter.LINEAR) MinFilter.LINEAR else MinFilter.NEAREST, mag, WrapMode.CLAMP_TO_EDGE)

    enum class MinFilter { NEAREST, LINEAR, LINEAR_MIPMAP_LINEAR }

    enum class MagFilter { NEAREST, LINEAR }

    enum class WrapMode { CLAMP_TO_EDGE, REPEAT }

    internal val js: dynamic = make(F.TextureSampler, of("MinFilter", min.name), of("MagFilter", mag.name), of("WrapMode", wrap.name))
}

@Suppress("UNUSED_PARAMETER")
private fun make(type: dynamic, a: dynamic, b: dynamic, c: dynamic): dynamic = js("new type(a, b, c)")

class Texture private constructor(internal var made: dynamic, private val plan: Builder) {
    internal val js: dynamic get() = made ?: error("This texture has no picture yet")

    enum class Sampler { SAMPLER_2D, SAMPLER_CUBEMAP }

    enum class InternalFormat { R8, RGBA8, SRGB8_A8, DEPTH24 }

    enum class Format { RGBA }

    enum class Type { UBYTE }

    enum class CubemapFace { POSITIVE_X, NEGATIVE_X, POSITIVE_Y, NEGATIVE_Y, POSITIVE_Z, NEGATIVE_Z }

    object Usage {
        const val COLOR_ATTACHMENT = 0x1
        const val DEPTH_ATTACHMENT = 0x2
        const val SAMPLEABLE = 0x10
        const val BLIT_SRC = 0x40
        const val DEFAULT = 0x18
        const val GEN_MIPMAPPABLE = 0x200
    }

    class PixelBufferDescriptor(internal val pixels: ByteBuffer, format: Format, type: Type) {
        internal var executor: Executor? = null
        internal var done: () -> Unit = {}

        constructor(
            pixels: ByteBuffer, format: Format, type: Type, alignment: Int, left: Int, top: Int, stride: Int, executor: Executor, done: () -> Unit,
        ) : this(pixels, format, type) {
            this.executor = executor
            this.done = done
        }
    }

    class Builder {
        internal var width = 1
        internal var height = 1
        internal var levels = 1
        internal var sampler = Sampler.SAMPLER_2D
        internal var format = InternalFormat.RGBA8
        internal var usage = Usage.DEFAULT

        /** A picture of six sides that is handed over, and not painted here, has to come with all of its sizes. */
        internal val isSky get() = sampler == Sampler.SAMPLER_CUBEMAP && usage and Usage.COLOR_ATTACHMENT == 0

        fun width(it: Int) = apply { width = it }

        fun height(it: Int) = apply { height = it }

        fun levels(it: Int) = apply { levels = it }

        fun sampler(it: Sampler) = apply { sampler = it }

        fun format(it: InternalFormat) = apply { format = it }

        fun usage(it: Int) = apply { usage = it }

        fun build(engine: Engine): Texture {
            if (isSky) return Texture(null, this)
            val name = if (format == InternalFormat.SRGB8_A8) "SRGB8_A8" else format.name
            val made = F.Texture.Builder().width(width).height(height).levels(levels)
                .sampler(of("Texture\$Sampler", sampler.name)).format(of("Texture\$InternalFormat", name)).usage(usage)
                .build(engine.js)
            return Texture(made, this)
        }
    }

    /** The mean color of a sky along the horizon, as light. */
    internal var horizon: FloatArray? = null
        private set

    fun setImage(engine: Engine, level: Int, pixels: PixelBufferDescriptor) =
        js.setImage(engine.js, level, F.PixelBuffer(pixels.pixels.bytes(), of("PixelDataFormat", "RGBA"), of("PixelDataType", "UBYTE")))

    fun setImage(engine: Engine, level: Int, x: Int, y: Int, z: Int, width: Int, height: Int, depth: Int, pixels: PixelBufferDescriptor) {
        check(plan.isSky && depth == 6)
        val sides = pixels.pixels.bytes()
        waiting = sides
        horizon = horizonOf(sides, width)
        // One that is hung up as a sky has only one size, and waits for its brightness.
        if (plan.levels > 1) finish(engine, 1f)
    }

    private var waiting: Uint8Array? = null

    internal fun finish(engine: Engine, gain: Float) {
        val sides = waiting ?: return
        waiting = null
        val srgb = plan.format == InternalFormat.SRGB8_A8
        val share = if (srgb) gain.pow(1f / 2.2f) else gain
        val tones = Uint8Array(256)
        for (i in 0..255) tones.asDynamic()[i] = (i * share).roundToInt().coerceAtMost(255)
        val lit: dynamic = Uint8Array(sides.length)
        val old: dynamic = sides
        for (i in 0 until sides.length) lit[i] = if (i % 4 == 3) 255 else tones.asDynamic()[old[i]]
        made = engine.js.createTextureFromKtx1(ktxOf(lit.unsafeCast<Uint8Array>(), plan.width, plan.levels), options { it.srgb = srgb })
    }

    fun generateMipmaps(engine: Engine) {
        if (!plan.isSky) js.generateMipmaps(engine.js)
    }

    private fun ktxOf(sides: Uint8Array, size: Int, levels: Int): Uint8Array {
        val pictures = ArrayList<Pair<Uint8Array, Int>>()
        var picture = sides
        var across = size
        repeat(levels) {
            pictures += picture to across
            if (across > 1) {
                picture = halved(picture, across)
                across /= 2
            }
        }
        val file = Uint8Array(64 + pictures.sumOf { 4 + it.first.length })
        val head = Uint32Array(file.buffer, 0, 16)
        intArrayOf(0xAB, 0x4B, 0x54, 0x58, 0x20, 0x31, 0x31, 0xBB, 0x0D, 0x0A, 0x1A, 0x0A).forEachIndexed { i, it -> file.asDynamic()[i] = it }
        val srgb = plan.format == InternalFormat.SRGB8_A8
        val says = intArrayOf(
            0x04030201, UNSIGNED_BYTE, 1, RGBA, if (srgb) SRGB8_ALPHA8 else RGBA8, RGBA, size, size, 0, 0, 6, pictures.size, 0,
        )
        says.forEachIndexed { i, it -> head[3 + i] = it }
        var at = 64
        for ((one, _) in pictures) {
            Uint32Array(file.buffer, at, 1)[0] = one.length / 6
            file.set(one, at + 4)
            at += 4 + one.length
        }
        return file
    }

    /** Half as large, by the mean of every four dots. */
    private fun halved(from: Uint8Array, size: Int): Uint8Array {
        val half = size / 2
        val out = Uint8Array(half * half * 4 * 6)
        val old: dynamic = from
        val new: dynamic = out
        for (side in 0 until 6) for (row in 0 until half) for (column in 0 until half) for (part in 0 until 4) {
            val at = (side * size * size + row * 2 * size + column * 2) * 4 + part
            val sum = (old[at] + old[at + 4] + old[at + size * 4] + old[at + size * 4 + 4]).unsafeCast<Int>()
            new[(side * half * half + row * half + column) * 4 + part] = (sum + 2) / 4
        }
        return out
    }

    private fun horizonOf(sides: Uint8Array, size: Int): FloatArray {
        val sum = DoubleArray(3)
        val all: dynamic = sides
        for (side in listOf(0, 1, 4, 5)) for (column in 0 until size) for (part in 0 until 3) {
            sum[part] += (all[((side * size + size / 2) * size + column) * 4 + part].unsafeCast<Int>() / 255.0).pow(2.2)
        }
        return FloatArray(3) { (sum[it] / (4 * size)).toFloat() }
    }

    private companion object {
        const val UNSIGNED_BYTE = 0x1401
        const val RGBA = 0x1908
        const val RGBA8 = 0x8058
        const val SRGB8_ALPHA8 = 0x8C43
    }
}

class RenderTarget private constructor(internal val js: dynamic) {
    enum class AttachmentPoint { COLOR, DEPTH }

    class Builder {
        private val js: dynamic = F.RenderTarget.Builder()

        private fun point(at: AttachmentPoint): dynamic = of("RenderTarget\$AttachmentPoint", at.name)

        fun texture(at: AttachmentPoint, texture: Texture) = apply { js.texture(point(at), texture.js) }

        fun face(at: AttachmentPoint, face: Texture.CubemapFace) = apply { js.face(point(at), of("Texture\$CubemapFace", face.name)) }

        fun build(engine: Engine) = RenderTarget(js.build(engine.js))
    }
}

class Skybox private constructor(internal val js: dynamic) {
    class Builder {
        private val js: dynamic = F.Skybox.Builder()
        private lateinit var picture: Texture
        private var lux = USUAL_LUX

        fun environment(it: Texture) = apply { picture = it }

        fun showSun(on: Boolean) = apply { js.showSun(on) }

        /**
         * The builder in the browser has no word for this, and every sky is as bright as the light around it.
         * In Yard that is always [USUAL_LUX]. So the picture itself is made darker or brighter by the rest.
         */
        fun intensity(lux: Float) = apply { this.lux = lux }

        fun build(engine: Engine): Skybox {
            picture.finish(engine, lux / USUAL_LUX)
            return Skybox(js.environment(picture.js).build(engine.js))
        }

        private companion object {
            const val USUAL_LUX = 38_400f
        }
    }
}

class IndirectLight private constructor(internal val js: dynamic) {
    class Builder {
        private val js: dynamic = F.IndirectLight.Builder()

        fun reflections(it: Texture) = apply { js.reflections(it.js) }

        fun irradiance(bands: Int, light: FloatArray) = apply { js.irradianceSh(bands, light) }

        fun intensity(lux: Float) = apply { js.intensity(lux) }

        fun build(engine: Engine) = IndirectLight(js.build(engine.js))
    }
}

class ToneMapper {
    class PBRNeutralToneMapper
}

class ColorGrading private constructor(internal val js: dynamic) {
    class Builder {
        private var contrast = 1f

        fun toneMapper(it: ToneMapper.PBRNeutralToneMapper) = this

        fun contrast(it: Float) = apply { contrast = it }

        /**
         * The browser's Filament has no PBR Neutral to choose. It does take a table of colors though, which comes
         * last and holds only what is between black and white. So everything is made [ROOM] times darker first,
         * and the table makes it bright again and does PBR Neutral's sums.
         */
        fun build(engine: Engine): ColorGrading {
            val step = Array(SIZE) { linear(it / (SIZE - 1f)) * ROOM * ROOM.pow(contrast - 1f) }
            val table = Float32Array(SIZE * SIZE * SIZE * 3)
            var at = 0
            for (b in step) for (g in step) for (r in step) for (part in neutral(r, g, b)) table[at++] = screen(part)
            val js = F.ColorGrading.Builder()
                .toneMapping(of("ColorGrading\$ToneMapping", "LINEAR"))
                .exposure(-ROOM_STOPS).contrast(contrast).customLut(table, SIZE)
                .build(engine.js)
            return ColorGrading(js)
        }

        private fun linear(v: Float) = if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)

        private fun screen(v: Float) = (if (v <= 0.0031308f) v * 12.92f else 1.055f * v.pow(1f / 2.4f) - 0.055f).coerceIn(0f, 1f)

        private fun neutral(r: Float, g: Float, b: Float): FloatArray {
            val c = floatArrayOf(r, g, b)
            val low = min(r, min(g, b))
            val less = if (low < 0.08f) low - 6.25f * low * low else 0.04f
            for (i in 0..2) c[i] -= less
            val peak = max(c[0], max(c[1], c[2]))
            if (peak < 0.76f) return c
            val top = 1f - 0.0576f / (peak - 0.52f)
            val keep = 1f / (0.15f * (peak - top) + 1f)
            for (i in 0..2) c[i] = top + (c[i] * top / peak - top) * keep
            return c
        }

        private companion object {
            const val SIZE = 48
            const val ROOM = 4f
            const val ROOM_STOPS = 2f
        }
    }
}

class VertexBuffer private constructor(internal val js: dynamic) {
    enum class VertexAttribute { POSITION, TANGENTS, COLOR, CUSTOM0 }

    enum class AttributeType { FLOAT3, SHORT4, UBYTE4 }

    fun setBufferAt(engine: Engine, index: Int, bytes: ByteBuffer) = js.setBufferAt(engine.js, index, bytes.bytes())

    class Builder {
        private val js: dynamic = F.VertexBuffer.Builder()

        fun bufferCount(it: Int) = apply { js.bufferCount(it) }

        fun vertexCount(it: Int) = apply { js.vertexCount(it) }

        fun attribute(what: VertexAttribute, buffer: Int, type: AttributeType, offset: Int, stride: Int) =
            apply { js.attribute(of("VertexAttribute", what.name), buffer, of("VertexBuffer\$AttributeType", type.name), offset, stride) }

        fun normalized(what: VertexAttribute) = apply { js.normalized(of("VertexAttribute", what.name)) }

        fun build(engine: Engine) = VertexBuffer(js.build(engine.js))
    }
}

class IndexBuffer private constructor(internal val js: dynamic) {
    fun setBuffer(engine: Engine, bytes: ByteBuffer) = js.setBuffer(engine.js, bytes.bytes())

    class Builder {
        enum class IndexType { USHORT }

        private val js: dynamic = F.IndexBuffer.Builder()

        fun indexCount(it: Int) = apply { js.indexCount(it) }

        fun bufferType(it: IndexType) = apply { js.bufferType(of("IndexBuffer\$IndexType", it.name)) }

        fun build(engine: Engine) = IndexBuffer(js.build(engine.js))
    }
}

class Box(val center: FloatArray, val half: FloatArray)

/** Here and in the two below, an "instance" is the entity itself. See [with]. */
class RenderableManager internal constructor(private val js: dynamic) {
    enum class PrimitiveType { TRIANGLES }

    fun getInstance(entity: Int) = entity

    fun setMaterialInstanceAt(entity: Int, part: Int, material: MaterialInstance) =
        with(js, entity) { js.setMaterialInstanceAt(it, part, material.js) }

    class Builder(parts: Int) {
        private val js: dynamic = F.RenderableManager.Builder(parts)

        fun geometry(part: Int, type: PrimitiveType, vertices: VertexBuffer, indices: IndexBuffer) =
            apply { js.geometry(part, of("RenderableManager\$PrimitiveType", type.name), vertices.js, indices.js) }

        fun material(part: Int, it: MaterialInstance) = apply { js.material(part, it.js) }

        fun boundingBox(box: Box) = apply {
            js.boundingBox(
                options {
                    it.center = three(box.center[0], box.center[1], box.center[2])
                    it.halfExtent = three(box.half[0], box.half[1], box.half[2])
                },
            )
        }

        fun layerMask(select: Int, values: Int) = apply { js.layerMask(select, values) }

        fun castShadows(on: Boolean) = apply { js.castShadows(on) }

        fun receiveShadows(on: Boolean) = apply { js.receiveShadows(on) }

        fun fog(on: Boolean) = apply { js.fog(on) }

        fun build(engine: Engine, entity: Int) {
            js.build(engine.js, Entities[entity])
        }
    }
}

class TransformManager internal constructor(private val js: dynamic) {
    fun getInstance(entity: Int) = entity

    fun create(entity: Int) {
        val it = Entities[entity]
        if (!js.hasComponent(it).unsafeCast<Boolean>()) js.create(it)
    }

    fun setTransform(entity: Int, matrix: FloatArray) = with(js, entity) { js.setTransform(it, matrix) }
}

class LightManager internal constructor(private val engine: dynamic) {
    enum class Type { SUN }

    class ShadowOptions {
        var mapSize = 1024
        var shadowCascades = 1
        var shadowFar = 0f
        var stable = false
    }

    /** The light alone cannot be taken away here. But in Yard whatever shines is nothing else besides. */
    fun destroy(entity: Int) = engine.destroyEntity(Entities[entity])

    class Builder(type: Type) {
        private val js: dynamic = F.LightManager.Builder(of("LightManager\$Type", type.name))

        fun color(r: Float, g: Float, b: Float) = apply { js.color(three(r, g, b)) }

        fun intensity(lux: Float) = apply { js.intensity(lux) }

        fun direction(x: Float, y: Float, z: Float) = apply { js.direction(three(x, y, z)) }

        fun sunAngularRadius(degrees: Float) = apply { js.sunAngularRadius(degrees) }

        fun sunHaloSize(size: Float) = apply { js.sunHaloSize(size) }

        fun sunHaloFalloff(falloff: Float) = apply { js.sunHaloFalloff(falloff) }

        fun castShadows(on: Boolean) = apply { js.castShadows(on) }

        fun shadowOptions(it: ShadowOptions) = apply {
            js.shadowOptions(
                options { to ->
                    to.mapSize = it.mapSize
                    to.shadowCascades = it.shadowCascades
                    to.shadowFar = it.shadowFar
                    to.stable = it.stable
                },
            )
        }

        fun build(engine: Engine, entity: Int) {
            js.build(engine.js, Entities[entity])
        }
    }
}
