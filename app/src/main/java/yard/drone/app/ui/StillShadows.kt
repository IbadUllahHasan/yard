package yard.drone.app.ui

import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.RenderTarget
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Texture
import com.google.android.filament.View
import com.google.android.filament.Viewport
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The shadows of all that stands still on a map. They are painted once, seen from the sun, when the map or
 * the light changes. After that they cost next to nothing, so that a slow phone can have them too.
 */
internal class StillShadows(private val engine: Engine) {
    var picture: Texture = depthTexture(engine, 1, 1, readable = true)
        private set

    /** From a place in the scene to the picture: x and y from 0 to 1, and z is 1 close to the sun and 0 far from it. */
    var matrix = FloatArray(16)
        private set

    /** Meters that one dot of the picture covers. */
    var dot = 1f
        private set

    /** [boxes] holds what throws shadows, each as a middle and half its size. [sun] is the direction to the sun. */
    fun paint(renderer: Renderer, scene: Scene, sun: FloatArray, boxes: List<Pair<FloatArray, FloatArray>>) {
        val old = picture
        val frame = SunFrame.around(sun, boxes)
        picture = depthTexture(engine, SIZE, SIZE, readable = true)
        matrix = frame.toPicture()
        dot = max(frame.width, frame.height).toFloat() / SIZE
        // Nobody looks at the colors, but without them some drivers paint nothing.
        val color = Texture.Builder().width(SIZE).height(SIZE).levels(1)
            .usage(Texture.Usage.COLOR_ATTACHMENT).format(Texture.InternalFormat.R8).build(engine)
        val target = RenderTarget.Builder()
            .texture(RenderTarget.AttachmentPoint.COLOR, color)
            .texture(RenderTarget.AttachmentPoint.DEPTH, picture)
            .build(engine)
        val eye = EntityManager.get().create()
        val lens = engine.createCamera(eye)
        lens.setModelMatrix(frame.camera())
        lens.setProjection(
            Camera.Projection.ORTHO, -frame.width / 2, frame.width / 2, -frame.height / 2, frame.height / 2, 0.0, frame.depth,
        )
        val view = engine.createView().apply {
            this.scene = scene
            camera = lens
            viewport = Viewport(0, 0, SIZE, SIZE)
            isPostProcessingEnabled = false
            setShadowingEnabled(false)
            setVisibleLayers(0xFF, ScenePainter.STILL_LAYER)
            renderTarget = target
        }
        renderer.renderStandaloneView(view)
        engine.destroyView(view)
        engine.destroyRenderTarget(target)
        engine.destroyTexture(color)
        engine.destroyCameraComponent(eye)
        EntityManager.get().destroy(eye)
        engine.destroyTexture(old)
    }

    fun destroy() = engine.destroyTexture(picture)

    private companion object {
        const val SIZE = 2048
    }
}

/** Hills and forests beyond this stay out of the painted shadows, or all others would get coarse. */
private const val STILL_METERS = 620f

/** The boxes that the painted shadows have to cover, each as a middle and half its size. */
internal fun stillBoxes(all: List<Pair<FloatArray, FloatArray>>): List<Pair<FloatArray, FloatArray>> =
    all.filter { (at, half) -> hypot(at[0], at[2]) < STILL_METERS && hypot(half[0], half[2]) < STILL_METERS }

/** A box around a map that lies along the light. [right], [up] and [back] are its axes, and [back] points to the sun. */
internal class SunFrame(
    private val right: DoubleArray, private val up: DoubleArray, private val back: DoubleArray,
    private val low: DoubleArray, private val high: DoubleArray,
) {
    val width get() = high[0] - low[0]
    val height get() = high[1] - low[1]
    val depth get() = high[2] - low[2]

    /** The camera in the middle of the side that is toward the sun, column by column. */
    fun camera(): DoubleArray {
        val x = (low[0] + high[0]) / 2
        val y = (low[1] + high[1]) / 2
        val at = DoubleArray(3) { right[it] * x + up[it] * y + back[it] * high[2] }
        return doubleArrayOf(*right, 0.0, *up, 0.0, *back, 0.0, *at, 1.0)
    }

    fun toPicture(): FloatArray {
        val rows = listOf(right, up, back)
        val sizes = doubleArrayOf(width, height, depth)
        return FloatArray(16) { i ->
            val row = i % 4
            val column = i / 4
            when {
                row == 3 -> if (column == 3) 1f else 0f
                column == 3 -> (-low[row] / sizes[row]).toFloat()
                else -> (rows[row][column] / sizes[row]).toFloat()
            }
        }
    }

    companion object {
        /** Turned around the light so that the map fills the picture as well as it can. */
        fun around(sun: FloatArray, boxes: List<Pair<FloatArray, FloatArray>>): SunFrame {
            val back = unit(DoubleArray(3) { sun[it].toDouble() })
            return listOf(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0), doubleArrayOf(0.0, 1.0, 0.0))
                // Along the light there is no way up.
                .filter { abs(dot(it, back)) < 0.99 }
                .map { along ->
                    val right = unit(cross(along, back))
                    val up = cross(back, right)
                    val axes = listOf(right, up, back)
                    val low = DoubleArray(3) { Double.POSITIVE_INFINITY }
                    val high = DoubleArray(3) { Double.NEGATIVE_INFINITY }
                    for ((middle, half) in boxes) for (i in 0..2) {
                        val at = (0..2).sumOf { axes[i][it] * middle[it] }
                        val reach = (0..2).sumOf { abs(axes[i][it]) * half[it] }
                        low[i] = min(low[i], at - reach - ROOM)
                        high[i] = max(high[i], at + reach + ROOM)
                    }
                    if (boxes.isEmpty()) for (i in 0..2) {
                        low[i] = -ROOM
                        high[i] = ROOM
                    }
                    SunFrame(right, up, back, low, high)
                }
                .minBy { max(it.width, it.height) }
        }

        private const val ROOM = 2.0

        private fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

        private fun cross(a: DoubleArray, b: DoubleArray) =
            doubleArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])

        private fun unit(a: DoubleArray): DoubleArray = sqrt(dot(a, a)).let { size -> DoubleArray(3) { a[it] / size } }
    }
}
