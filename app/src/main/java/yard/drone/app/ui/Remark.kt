package yard.drone.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.tan

/** Where on the picture a remark points to, and whether whoever says it is in the picture at all. */
internal class RemarkPlace(val tip: Offset, val seen: Boolean)

/** Over the head of the speaker. If they are out of the picture, at the edge that is closest to them. */
internal fun remarkPlace(seen: CameraPoint, width: Float, height: Float, fov: Double, margin: Float): RemarkPlace {
    val focal = width / 2f / tan(fov / 2.0).toFloat()
    val depth = max(seen.z, 0.2f)
    val x = width / 2f + seen.x / depth * focal
    val y = height / 2f - seen.y / depth * focal
    val inside = seen.z > 0.2f && x in margin..width - margin && y in margin..height
    // Behind the camera, left and right still count, and the bubble goes to the bottom.
    val low = if (seen.z > 0.2f) y else height
    return RemarkPlace(Offset(x.coerceIn(margin, width - margin), low.coerceIn(margin, height * 0.62f)), inside)
}

/** What somebody says whom the drone has bumped into, in a bubble over their head. */
@Composable
internal fun Remark(model: YardViewModel) {
    val (text, _) = model.spoken ?: return
    val words = rememberTextMeasurer()
    val grown = remember(text) { Animatable(0.4f) }
    LaunchedEffect(text) { grown.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)) }
    val style = TextStyle(color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    Canvas(Modifier.fillMaxSize()) {
        val (_, over) = model.spoken ?: return@Canvas
        val eye = model.eye
        val seen = cameraPoint(over.x, over.y, over.z, eye.x, eye.y, eye.z, eye.yawDeg, eye.gimbalDeg) ?: return@Canvas
        val laid = words.measure(text, style)
        val pad = Offset(14.dp.toPx(), 9.dp.toPx())
        val box = Size(laid.size.width + 2f * pad.x, laid.size.height + 2f * pad.y)
        val tail = 11.dp.toPx()
        val place = remarkPlace(seen, size.width, size.height, fovAt(model.zoom), margin = box.height + tail + 44.dp.toPx())
        val tip = place.tip
        val left = (tip.x - box.width * 0.4f).coerceIn(8.dp.toPx(), size.width - box.width - 8.dp.toPx())
        val corner = Offset(left, tip.y - tail - box.height)
        scale(grown.value, grown.value, tip) {
            drawRoundRect(Color.White, corner, box, CornerRadius(13.dp.toPx()))
            if (place.seen) {
                val foot = tip.x.coerceIn(left + 22.dp.toPx(), left + box.width - 22.dp.toPx())
                val under = corner.y + box.height - 1f
                drawPath(Path().apply { moveTo(foot - tail * 0.8f, under); lineTo(tip.x, tip.y); lineTo(foot + tail * 0.8f, under); close() }, Color.White)
            }
            drawText(laid, topLeft = corner + pad)
        }
    }
}
