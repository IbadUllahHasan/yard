package yard.drone.app.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A map seen straight down with north up and the pad in the middle, [reach] meters each way. */
internal class MapPicture(bitmap: Bitmap, val reach: Float) {
    /** Meters that one pixel covers. */
    val pixel = 2f * reach / bitmap.width

    /** Past its edge the picture goes on in the color it ends with, so the sea stays sea. */
    val brush = ShaderBrush(ImageShader(bitmap.asImageBitmap(), TileMode.Clamp, TileMode.Clamp))
}

/** The pictures that are ready. The small ones all stay, of the large ones only the last. */
private object MapPictures {
    private val small = arrayOfNulls<MapPicture>(FlightMap.entries.size)
    private var large: Pair<FlightMap, MapPicture>? = null

    fun ready(map: FlightMap, isSmall: Boolean): MapPicture? =
        if (isSmall) small[map.ordinal] else large?.takeIf { it.first == map }?.second

    @Synchronized
    fun of(map: FlightMap, isSmall: Boolean): MapPicture = ready(map, isSmall) ?: draw(map, isSmall).also {
        if (isSmall) small[map.ordinal] = it else large = map to it
    }

    private fun draw(map: FlightMap, isSmall: Boolean): MapPicture {
        val reach = if (isSmall) 200f else reachOf(map) * 1.1f
        val side = if (isSmall) 320 else min(1536, (2f * reach / 0.4f).toInt())
        val bitmap = Bitmap.createBitmap(seenFromAbove(builtWorld(map), reach, side), side, side, Bitmap.Config.RGB_565)
        // The picture is often drawn far smaller than it is.
        bitmap.setHasMipMap(true)
        return MapPicture(bitmap, reach)
    }
}

/** Takes a moment for a new map, so never call it on the thread that draws the screen. */
internal fun mapPicture(map: FlightMap): MapPicture = MapPictures.of(map, isSmall = false)

/** Null until the picture is ready. */
@Composable
internal fun rememberMapPicture(map: FlightMap, isSmall: Boolean = false): MapPicture? {
    val picture by produceState(MapPictures.ready(map, isSmall), map) {
        value = MapPictures.ready(map, isSmall)
        value = withContext(Dispatchers.Default) { MapPictures.of(map, isSmall) }
    }
    return picture
}

/**
 * [side] times [side] pixels of the same surfaces that the flight draws, from the top left. The light comes from the
 * north-west at 45 degrees, as on most printed maps, whatever the time of day.
 */
internal fun seenFromAbove(world: BuiltWorld, reach: Float, side: Int): IntArray {
    val canvas = Overhead(reach, side)
    world.ground.forEach(canvas::add)
    world.water.forEach(canvas::add)
    world.solid.forEach(canvas::add)
    world.small.forEach(canvas::add)
    canvas.castShadows()
    return canvas.pixels
}

private class Overhead(private val reach: Float, private val side: Int) {
    val pixels = IntArray(side * side) { 0xFF shl 24 }
    private val heights = FloatArray(side * side) { -1e9f }
    private val perMeter = side / (2f * reach)

    fun add(face: WorldFace) {
        // Walls have no size from above, and what faces down is never seen.
        if (face.normal.y < 0.02f) return
        if (face.pts.all { it.x < -reach } || face.pts.all { it.x > reach } || face.pts.all { it.z < -reach } || face.pts.all { it.z > reach }) return
        val (nx, ny, nz) = face.normal
        val light = (0.5f + 0.5f * (ny + (nz - nx) / sqrt(2f))).coerceIn(0.55f, 1.2f)
        for (i in 1 until face.pts.size - 1) triangle(face, 0, i, i + 1, light)
    }

    private fun triangle(face: WorldFace, a: Int, b: Int, c: Int, light: Float) {
        fun column(p: Vec3) = (p.x + reach) * perMeter - 0.5f
        fun row(p: Vec3) = (reach - p.z) * perMeter - 0.5f
        val pa = face.pts[a]
        val pb = face.pts[b]
        val pc = face.pts[c]
        val ax = column(pa)
        val ay = row(pa)
        val bx = column(pb)
        val by = row(pb)
        val cx = column(pc)
        val cy = row(pc)
        val area = (bx - ax) * (cy - ay) - (cx - ax) * (by - ay)
        if (abs(area) < 1e-6f) return
        val left = max(0, ceil(min(ax, min(bx, cx))).toInt())
        val right = min(side - 1, floor(max(ax, max(bx, cx))).toInt())
        val top = max(0, ceil(min(ay, min(by, cy))).toInt())
        val bottom = min(side - 1, floor(max(ay, max(by, cy))).toInt())
        val ca = face.colors?.get(a) ?: face.color
        val cb = face.colors?.get(b) ?: face.color
        val cc = face.colors?.get(c) ?: face.color
        val la = light * (face.shade?.get(a) ?: 1f)
        val lb = light * (face.shade?.get(b) ?: 1f)
        val lc = light * (face.shade?.get(c) ?: 1f)
        for (y in top..bottom) for (x in left..right) {
            val wb = ((x - ax) * (cy - ay) - (cx - ax) * (y - ay)) / area
            val wc = ((bx - ax) * (y - ay) - (x - ax) * (by - ay)) / area
            val wa = 1f - wb - wc
            if (wa < -1e-4f || wb < -1e-4f || wc < -1e-4f) continue
            val at = y * side + x
            val height = wa * pa.y + wb * pb.y + wc * pc.y
            if (height < heights[at]) continue
            heights[at] = height
            val ka = wa * la
            val kb = wb * lb
            val kc = wc * lc
            pixels[at] = pack(ka * ca.red + kb * cb.red + kc * cc.red, ka * ca.green + kb * cb.green + kc * cc.green, ka * ca.blue + kb * cb.blue + kc * cc.blue)
        }
    }

    /** Each pixel knows how high the shadow above it reaches from its neighbor on the side of the light. */
    fun castShadows() {
        val drop = sqrt(2f) / perMeter
        var above = FloatArray(side + 1) { -1e9f }
        var here = FloatArray(side + 1) { -1e9f }
        for (y in 0 until side) {
            for (x in 0 until side) {
                val at = y * side + x
                val shadow = above[x] - drop
                if (shadow > heights[at] + 0.4f) {
                    val old = pixels[at]
                    pixels[at] = pack((old shr 16 and 255) / 255f * 0.66f, (old shr 8 and 255) / 255f * 0.68f, (old and 255) / 255f * 0.75f)
                }
                here[x + 1] = max(shadow, heights[at])
            }
            val spare = above
            above = here
            here = spare
        }
    }
}

private fun pack(red: Float, green: Float, blue: Float): Int {
    fun part(value: Float) = (value * 255f + 0.5f).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (part(red) shl 16) or (part(green) shl 8) or part(blue)
}
