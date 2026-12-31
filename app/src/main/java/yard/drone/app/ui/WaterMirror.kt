package yard.drone.app.ui

import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.RenderTarget
import com.google.android.filament.Scene
import com.google.android.filament.Texture
import com.google.android.filament.View
import com.google.android.filament.Viewport
import kotlin.math.max
import kotlin.math.sign
import kotlin.math.tan

/**
 * What still water mirrors: the scene seen by a camera that is as far below the surface as the real one is
 * above it. Each point of the water then lies at the same place in both pictures. The water finds itself in
 * the mirror with [toMirror], so the mirror may be a picture or two old while the drone turns.
 */
internal class WaterMirror(private val engine: Engine, private val scene: Scene) {
    private val eye = EntityManager.get().create()
    private val camera: Camera = engine.createCamera(eye)
    private var width = 0
    private var height = 0
    private var depth: Texture? = null
    private var target: RenderTarget? = null
    private val fog = View.FogOptions()

    /** From a place in the scene to where it was in the mirror when that was last aimed, column by column. */
    var toMirror = FloatArray(16)
        private set

    lateinit var picture: Texture
        private set
    lateinit var view: View
        private set

    init {
        fit(SMALLEST, SMALLEST)
    }

    /** Makes room for a picture of this size. Returns whether [picture] is a new one now. */
    fun fit(wantedWidth: Int, wantedHeight: Int): Boolean {
        val w = max(wantedWidth, SMALLEST)
        val h = max(wantedHeight, SMALLEST)
        if (w == width && h == height) return false
        clear()
        width = w
        height = h
        picture = Texture.Builder()
            .width(w).height(h).levels(1)
            .usage(Texture.Usage.COLOR_ATTACHMENT or Texture.Usage.SAMPLEABLE)
            .format(Texture.InternalFormat.SRGB8_A8)
            .build(engine)
        val deep = depthTexture(engine, w, h)
        depth = deep
        val into = RenderTarget.Builder()
            .texture(RenderTarget.AttachmentPoint.COLOR, picture)
            .texture(RenderTarget.AttachmentPoint.DEPTH, deep)
            .build(engine)
        target = into
        view = plainView(engine, scene, camera, w, h, fog).apply {
            renderTarget = into
            // In a mirror every triangle runs the other way around.
            isFrontFaceWindingInverted = true
        }
        return true
    }

    /** Puts the camera under the water at [level], below where [above] is. */
    fun aim(above: Camera, aspect: Double, zoom: Double, level: Double, haze: View.FogOptions) {
        view.fogOptions = haze
        val model = mirrored(above.getModelMatrix(DoubleArray(16)), level)
        camera.setModelMatrix(model)
        // A little wider than the picture, for ripples at its edge and for what a turn brings in.
        val whole = lens(aspect, zoom / WIDER)
        toMirror = seenBy(whole, model)
        // A little under the surface, or ripples at the shore would pull in what lies behind the edge.
        camera.setCustomProjection(cutAt(whole, model, level - 0.12), whole, ScenePainter.NEAR, ScenePainter.FAR)
    }

    fun destroy() {
        clear()
        engine.destroyCameraComponent(eye)
        EntityManager.get().destroy(eye)
    }

    private fun clear() {
        if (width == 0) return
        engine.destroyView(view)
        target?.let(engine::destroyRenderTarget)
        engine.destroyTexture(picture)
        depth?.let(engine::destroyTexture)
    }

    companion object {
        private const val SMALLEST = 16
        private const val WIDER = 1.1

        /** The camera's place, column by column, turned upside down at the height [level]. */
        fun mirrored(model: DoubleArray, level: Double): DoubleArray = model.copyOf().also {
            for (column in 0..2) it[column * 4 + 1] = -it[column * 4 + 1]
            it[13] = 2 * level - it[13]
        }

        /** From a place in the scene to the picture of [lens] at [model]. A camera's axes are at right angles, mirrored or not. */
        fun seenBy(lens: DoubleArray, model: DoubleArray): FloatArray {
            val into = DoubleArray(16) { i ->
                val row = i % 4
                val column = i / 4
                when {
                    row == 3 -> if (column == 3) 1.0 else 0.0
                    column == 3 -> -(0..2).sumOf { model[row * 4 + it] * model[12 + it] }
                    else -> model[row * 4 + column]
                }
            }
            return FloatArray(16) { i -> (0..3).sumOf { lens[it * 4 + i % 4] * into[i / 4 * 4 + it] }.toFloat() }
        }

        /** The same lens as the picture's. */
        fun lens(aspect: Double, zoom: Double = 1.0): DoubleArray {
            val near = ScenePainter.NEAR
            val far = ScenePainter.FAR
            val wide = zoom / tan(CAMERA_FOV_H_RADIANS / 2.0)
            return DoubleArray(16).also {
                it[0] = wide
                it[5] = wide * aspect
                it[10] = -(far + near) / (far - near)
                it[11] = -1.0
                it[14] = -2.0 * far * near / (far - near)
            }
        }

        /**
         * Tilts the near end of what [lens] sees into the plane at [level], so that nothing under the water gets
         * into the mirror. This is Eric Lengyel's oblique near plane.
         */
        fun cutAt(lens: DoubleArray, model: DoubleArray, level: Double): DoubleArray {
            // The plane "higher than level" in the camera's own axes.
            val plane = DoubleArray(4) { column -> model[column * 4 + 1] - if (column == 3) level else 0.0 }
            val corner = doubleArrayOf(
                sign(plane[0]) / lens[0],
                sign(plane[1]) / lens[5],
                -1.0,
                (1.0 + lens[10]) / lens[14],
            )
            val scale = 2.0 / (0..3).sumOf { plane[it] * corner[it] }
            return lens.copyOf().also {
                for (column in 0..3) it[column * 4 + 2] = plane[column] * scale
                it[10] += 1.0
            }
        }
    }
}
