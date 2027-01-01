package yard.drone.app.ui

import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance.FloatElement
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The materials of the light picture, which Auto takes on a phone that cannot keep up. They draw the same maps
 * as world.mat and water.mat with a small part of the work, and their colors go straight to the screen.
 */
internal class Plain(private val engine: Engine, load: (String) -> Material) {
    private val landMaterial = load("plain.filamat")
    private val waterMaterial = load("pond.filamat")
    val land = landMaterial.defaultInstance
    val water = waterMaterial.defaultInstance
    private val grain: Texture = Grain.texture(engine)

    init {
        val sampler = TextureSampler(TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.REPEAT)
        land.setParameter("grain", grain, sampler)
        water.setParameter("grain", grain, sampler)
    }

    /** [exposure] is what the camera makes of one lux. */
    fun showSky(air: Air, exposure: Float) {
        val near = onScreen(air.horizon, air.skyLux * exposure)
        val far = onScreen(air.farHorizon, air.skyLux * exposure)
        val zenith = onScreen(air.zenith, air.skyLux * exposure)
        // A dull surface throws light to all sides, so each gets only a part of it.
        val sunlight = FloatArray(3) { air.sunColor[it] * air.sunLux * exposure / Math.PI.toFloat() }
        for (one in listOf(land, water)) {
            val sun = if (one === water) air.bright else air.sun
            one.setParameter("sun", sun[0], sun[1], sun[2])
            one.setParameter("hazeNear", near[0], near[1], near[2])
            one.setParameter("hazeFar", far[0], far[1], far[2])
        }
        land.setParameter("lamps", air.lamps)
        land.setParameter("wet", if (air.rain) 1f else 0f)
        land.setParameter("sunLight", sunlight[0], sunlight[1], sunlight[2])
        land.setParameter("ambient", FloatElement.FLOAT3, air.ambient, 0, 4)
        water.setParameter("zenith", zenith[0], zenith[1], zenith[2])
        // Looking down into it, water is as bright as the light that falls in.
        val lit = FloatArray(3) { ((air.ambient[it] + air.ambient[3 + it] + sunlight[it] * air.sun[1])).pow(1f / 2.2f) }
        water.setParameter("lit", lit[0], lit[1], lit[2])
        val glitter = FloatArray(3) { min(sunlight[it] * if (air.moon == null) 2.4f else 12f, 1f) * air.sunColor[it].pow(0.4f) }
        water.setParameter("glitter", glitter[0], glitter[1], glitter[2])
    }

    /** From high above, haze would hide the map. */
    fun haze(air: Air, on: Boolean) {
        for (one in listOf(land, water)) one.setParameter("haze", if (on) air.haze else 0f, air.hazeFrom, air.hazeMost)
    }

    fun destroy() {
        engine.destroyTexture(grain)
        engine.destroyMaterial(landMaterial)
        engine.destroyMaterial(waterMaterial)
    }
}

/** What the finishing pass makes of a color [on the screen] that is lit with [gain]. The same sums as in plain.mat. */
internal fun onScreen(color: FloatArray, gain: Float): FloatArray {
    val c = FloatArray(3) { color[it].coerceAtLeast(0f).pow(2.2f) * gain }
    val low = min(c[0], min(c[1], c[2]))
    val less = if (low < 0.08f) low - 6.25f * low * low else 0.04f
    for (i in 0..2) c[i] -= less
    val peak = max(c[0], max(c[1], c[2]))
    if (peak > 0.76f) {
        val top = 1f - 0.0576f / (peak - 0.52f)
        val keep = 1f / (0.15f * (peak - top) + 1f)
        for (i in 0..2) c[i] = top + (c[i] * top / peak - top) * keep
    }
    return FloatArray(3) { i ->
        val v = c[i].coerceAtLeast(0f).pow(1f / 2.2f)
        (v + (v - 0.46f) * 0.04f).coerceIn(0f, 1f)
    }
}

/**
 * Bumps to look up: red is how high they are, and green and blue how steeply they fall to the east and to the
 * south, with a half for level. The picture goes on without a seam, and is [CELLS] bumps wide.
 */
internal object Grain {
    const val SIZE = 128
    const val CELLS = 16

    fun texture(engine: Engine): Texture = Texture.Builder().width(SIZE).height(SIZE).levels(8)
        .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.RGBA8)
        .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE)
        .build(engine).apply {
            setImage(engine, 0, Texture.PixelBufferDescriptor(pixels(), Texture.Format.RGBA, Texture.Type.UBYTE))
            generateMipmaps(engine)
        }

    fun pixels(): ByteBuffer {
        val out = ByteBuffer.allocateDirect(SIZE * SIZE * 4).order(ByteOrder.nativeOrder())
        val step = CELLS.toFloat() / SIZE
        for (row in 0 until SIZE) for (column in 0 until SIZE) {
            val x = (column + 0.5f) * step
            val y = (row + 0.5f) * step
            val high = bump(x, y, CELLS) * 0.65f + bump(x * 2f, y * 2f, CELLS * 2) * 0.35f
            val east = (bump(x + 0.05f, y, CELLS) - bump(x - 0.05f, y, CELLS)) / 0.1f
            val south = (bump(x, y + 0.05f, CELLS) - bump(x, y - 0.05f, CELLS)) / 0.1f
            for (v in floatArrayOf(high, east / 3f + 0.5f, south / 3f + 0.5f, 1f)) out.put((v * 255f).roundToInt().coerceIn(0, 255).toByte())
        }
        out.flip()
        return out
    }

    private fun bump(x: Float, y: Float, around: Int): Float {
        val cx = floor(x)
        val cy = floor(y)
        val fx = (x - cx).let { it * it * (3f - 2f * it) }
        val fy = (y - cy).let { it * it * (3f - 2f * it) }
        fun at(i: Int, j: Int): Float {
            var h = (cx.toInt() + i).mod(around) * 374761393 + (cy.toInt() + j).mod(around) * 668265263
            h = (h xor (h ushr 13)) * 1274126177
            return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
        }
        val north = at(0, 0) + (at(1, 0) - at(0, 0)) * fx
        val south = at(0, 1) + (at(1, 1) - at(0, 1)) * fx
        return north + (south - north) * fy
    }
}
