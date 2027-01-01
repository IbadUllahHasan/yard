package yard.drone.app.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val CARD = 1080
private const val MAP = 560f
private const val EDGE = 72f
private const val HOME_PAGE = "github.com/IbadUllahHasan/yard"

/** Today's map from above, with the way through the gates on it. */
internal fun DrawScope.drawCourse(daily: Daily, picture: MapPicture?) {
    val stops = listOf(Offset.Zero) + daily.course.stops.map { Offset(it.x, it.z) }
    // The pad stays in the middle, and all gates fit.
    val half = stops.maxOf { max(abs(it.x), abs(it.y)) } + 14f
    drawMap(daily.map, picture, MapWindow(0f, 0f, size.width, size.height, half))
    val scale = size.minDimension / (2f * half)
    fun at(spot: Offset) = Offset(size.width / 2f + spot.x * scale, size.height / 2f - spot.y * scale)
    val line = Path().apply {
        stops.map(::at).forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
    }
    val thick = size.minDimension / 80f
    drawPath(line, Color(0xCC101418), style = Stroke(2.2f * thick, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(line, GoalOrange, style = Stroke(thick, cap = StrokeCap.Round, join = StrokeJoin.Round))
    for (gate in daily.course.gates) {
        val p = at(Offset(gate.at.x, gate.at.z))
        drawCircle(Color(0xCC101418), 2.6f * thick, p)
        drawCircle(Color.White, 1.9f * thick, p)
    }
    drawCircle(Color(0xFF101418), 3f * thick, center)
    drawCircle(GoalOrange, 2.2f * thick, center)
}

/** The picture that a pilot shares: a square, since every app shows those whole. */
internal fun DrawScope.drawScoreCard(result: DailyResult, picture: MapPicture, words: TextMeasurer) {
    drawRect(Color(0xFF10161B))
    drawRect(GoalOrange, size = Size(size.width, 14f))
    fun write(text: String, x: Float, y: Float, points: Int, color: Color = Color.White, weight: FontWeight = FontWeight.Bold, fromRight: Boolean = false) {
        val line = words.measure(text, TextStyle(color = color, fontSize = points.sp, fontWeight = weight), softWrap = false, maxLines = 1)
        drawText(line, topLeft = Offset(if (fromRight) x - line.size.width else x, y))
    }
    val quiet = Color(0xFFAEBBC5)
    write("Yard", EDGE, 56f, 60, weight = FontWeight.ExtraBold)
    write("Daily challenge", size.width - EDGE, 56f, 34, fromRight = true)
    write(result.day.title, size.width - EDGE, 100f, 30, quiet, FontWeight.Medium, fromRight = true)

    translate(EDGE, 180f) {
        CanvasDrawScope().draw(this@drawScoreCard, layoutDirection, drawContext.canvas, Size(MAP, MAP)) { drawCourse(result.day, picture) }
    }

    val left = EDGE + MAP + 48f
    write("${result.score}", left, 170f, 120, GoalOrange, FontWeight.ExtraBold)
    write("points", left, 310f, 36, quiet, FontWeight.Medium)
    write("Gates", left, 404f, 28, quiet, FontWeight.Medium)
    write(raceClock(result.seconds), left, 438f, 54)
    write("Landing", left, 532f, 28, quiet, FontWeight.Medium)
    write("${result.landing} of 100", left, 566f, 54)
    if (result.streak > 1) write("${result.streak} days in a row", left, 668f, 34, Color(0xFFFFC845))

    write("${result.day.about}.", EDGE, 790f, 34)
    write("Can you beat it? Same flight for everyone today.", EDGE, 842f, 32, quiet, FontWeight.Medium)
    drawLine(Color(0xFF2C363E), Offset(EDGE, 930f), Offset(size.width - EDGE, 930f), 2f)
    write("Free drone simulator for Android", EDGE, 956f, 30, quiet, FontWeight.Medium)
    write(HOME_PAGE, size.width - EDGE, 956f, 30, fromRight = true)
}

private fun scoreCard(context: Context, result: DailyResult): Bitmap {
    val picture = ImageBitmap(CARD, CARD)
    // One point is one pixel, whatever the phone's own text size.
    val density = Density(1f, 1f)
    val words = TextMeasurer(createFontFamilyResolver(context), density, LayoutDirection.Ltr)
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(picture), Size(CARD.toFloat(), CARD.toFloat())) { drawScoreCard(result, mapPicture(result.day.map), words) }
    return picture.asAndroidBitmap()
}

@Composable
internal fun ShareButton(result: DailyResult) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    WhiteButton("Share", { scope.launch { share(context, result) } })
}

/** Opens Android's own share sheet. The picture waits in the app's cache, where other apps can only read what they are given. */
private suspend fun share(context: Context, result: DailyResult) {
    val file = try {
        withContext(Dispatchers.Default) {
            val folder = File(context.cacheDir, "shared").apply { mkdirs() }
            File(folder, "yard-daily.png").also { file ->
                val card = scoreCard(context, result)
                file.outputStream().use { card.compress(Bitmap.CompressFormat.PNG, 100, it) }
                card.recycle()
            }
        }
    } catch (e: IOException) {
        Log.w("Yard", "The score card was not written", e)
        return
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.shared", file)
    val send = Intent(Intent.ACTION_SEND).setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_TEXT, "${result.score} points in today's Yard challenge. Can you beat it? https://$HOME_PAGE")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // The share sheet shows a small copy, and needs to be let in as well.
    send.clipData = ClipData.newRawUri(null, uri)
    try {
        context.startActivity(Intent.createChooser(send, "Share your score"))
    } catch (_: ActivityNotFoundException) {
        // A phone without any app to share with.
    }
}
