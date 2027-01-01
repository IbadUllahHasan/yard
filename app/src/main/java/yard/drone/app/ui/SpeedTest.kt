package yard.drone.app.ui

import android.app.Activity as AndroidActivity
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt

/** How rich the picture is in a round of the test. */
internal enum class SpeedLevel(val label: String, val sharpness: Sharpness) {
    LIGHTEST("Lightest", AutoSharpness.LIGHTEST.copy(fps = 60)),
    LIGHT("Light", Sharpness(0.7f, liveShadows = false, Effects.SOME, detail = false)),
    MIDDLE("Middle", Sharpness(1f, liveShadows = true, Effects.SOME)),
    FULL("Full", Sharpness(1f, liveShadows = true, Effects.ALL)),
}

/** What one round found. [slowest] is what the slowest twentieth of the pictures came to. */
internal data class SpeedResult(val map: FlightMap, val level: SpeedLevel, val fps: Float, val slowest: Float, val chipMs: Float?)

/** Flies over two maps in four kinds of picture, and counts. A bit more than a minute in all. */
internal class SpeedRun {
    private var round by mutableIntStateOf(0)
    private var roundMs by mutableFloatStateOf(0f)
    private val gaps = ArrayList<Float>()
    private val chip = ArrayList<Float>()
    val results = ArrayList<SpeedResult>()

    val done: Boolean get() = round >= ROUNDS.size
    val map: FlightMap get() = ROUNDS[round.coerceAtMost(ROUNDS.lastIndex)].first
    val level: SpeedLevel get() = ROUNDS[round.coerceAtMost(ROUNDS.lastIndex)].second
    val progress: Float get() = ((round + roundMs / (SETTLE_MS + ROUND_MS)) / ROUNDS.size).coerceIn(0f, 1f)

    /** [gapMs] is the time since the last picture, and [chipMs] what the graphics chip needed for one, if the phone says. */
    fun frame(gapMs: Float, chipMs: Float?) {
        if (done) return
        // A map was loading.
        if (gapMs > 1_000f && roundMs < SETTLE_MS) return
        roundMs += gapMs
        if (roundMs < SETTLE_MS) return
        gaps += gapMs
        if (chipMs != null) chip += chipMs
        if (roundMs < SETTLE_MS + ROUND_MS) return
        val slow = gaps.sortedDescending().take(max(1, gaps.size / 20))
        results += SpeedResult(
            map, level, 1_000f / gaps.average().toFloat(), 1_000f / slow.average().toFloat(),
            chip.sorted().getOrNull(chip.size / 2),
        )
        gaps.clear()
        chip.clear()
        roundMs = 0f
        round++
        // Where this was a slide show already, the richer ones would only heat the phone.
        if (results.last().fps < TOO_SLOW_FPS) while (!done && ROUNDS[round].first == results.last().map) round++
    }

    companion object {
        val ROUNDS = listOf(FlightMap.CITY, FlightMap.COAST).flatMap { map -> SpeedLevel.entries.map { map to it } }
        const val SETTLE_MS = 1_500f
        const val ROUND_MS = 7_500f
        private const val TOO_SLOW_FPS = 12f
    }
}

internal fun speedAdvice(results: List<SpeedResult>): String {
    fun keeps(level: SpeedLevel) = results.filter { it.level == level }.let { rounds -> rounds.isNotEmpty() && rounds.all { it.fps >= 54f } }
    return when {
        keeps(SpeedLevel.FULL) -> "This phone can fly on High."
        keeps(SpeedLevel.MIDDLE) -> "Auto suits this phone best. It will look almost like High."
        keeps(SpeedLevel.LIGHT) -> "Auto suits this phone best. It will use a lighter picture to stay smooth."
        results.filter { it.level <= SpeedLevel.LIGHT }.groupBy { it.map }.values.all { rounds -> rounds.any { it.fps >= 27f } } ->
            "Auto suits this phone best. It will hold an even 30 pictures a second."
        else -> "This phone is slow for Yard. Auto will use the lightest picture there is."
    }
}

/** Says what the phone is and how fast it was, and nothing about who holds it. */
internal fun speedReport(results: List<SpeedResult>, app: String, phone: String, android: String, screen: String, heat: String?): String = buildString {
    appendLine("Yard $app speed test")
    appendLine("Phone: $phone, Android $android")
    appendLine("Screen: $screen")
    if (heat != null) appendLine("Heat at the end: $heat")
    appendLine("Pictures a second, on average and in the slowest moments. 60 is the most.")
    for (one in results) appendLine(speedLine(one))
    append(speedAdvice(results))
}

internal fun speedLine(one: SpeedResult): String =
    "${one.map.label}, ${one.level.label}: ${one.fps.roundToInt()} (${one.slowest.roundToInt()})" + (one.chipMs?.let { ", graphics %.1f ms".format(it) } ?: "")

/** Over everything while the test runs, and with the result afterwards. */
@Composable
internal fun SpeedTestScreen(model: YardViewModel) {
    val run = model.speedRun
    val results = model.speedResults
    if (run == null && results == null) return
    val taps = remember { MutableInteractionSource() }
    val context = LocalContext.current
    val view = LocalView.current
    DisposableEffect(run != null) {
        view.keepScreenOn = run != null
        onDispose { view.keepScreenOn = false }
    }
    Box(Modifier.fillMaxSize().clickable(taps, indication = null) { }, contentAlignment = if (results == null) Alignment.BottomCenter else Alignment.Center) {
        Column(
            Modifier.padding(16.dp).widthIn(max = 440.dp).background(Color(0xF2101418), RoundedCornerShape(14.dp)).padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (results == null) {
                Text("Testing the speed of this phone", color = Color.White, fontWeight = FontWeight.Bold)
                Text("${run!!.map.label}, ${run.level.label.lowercase()} picture. Leave the phone alone for a minute.", color = Muted, style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(progress = { run.progress }, modifier = Modifier.fillMaxWidth(), color = Color.White, trackColor = Color(0xFF3A3F45))
                OptionChip("Stop", false, Modifier.fillMaxWidth(), model::closeSpeedTest)
                return@Column
            }
            Text(speedAdvice(results), color = Color.White, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth()) {
                Text("Pictures a second", color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                for (level in SpeedLevel.entries) Cell(level.label, Muted)
            }
            for ((map, rounds) in results.groupBy { it.map }) Row(Modifier.fillMaxWidth()) {
                Text(map.label, color = Color.White, modifier = Modifier.weight(1f))
                for (one in rounds) Cell("${one.fps.roundToInt()}", Color.White)
            }
            Text("60 is the most. The report says which phone this is and how fast it was, and nothing about you.", color = Muted, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OptionChip("Share the report", true, Modifier.weight(1f)) { context.shareSpeed(results) }
                OptionChip("Done", false, Modifier.weight(1f), model::closeSpeedTest)
            }
        }
    }
}

@Composable
private fun Cell(text: String, color: Color) = Text(text, color = color, textAlign = TextAlign.End, modifier = Modifier.width(64.dp))

private fun Context.shareSpeed(results: List<SpeedResult>) {
    @Suppress("DEPRECATION")
    val display = (this as? AndroidActivity)?.windowManager?.defaultDisplay
    val mode = display?.mode
    val screen = if (mode == null) "unknown" else "${mode.physicalWidth} x ${mode.physicalHeight}, ${display.refreshRate.roundToInt()} Hz"
    val heat = if (Build.VERSION.SDK_INT >= 29) {
        when ((getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "none"
            PowerManager.THERMAL_STATUS_LIGHT -> "light"
            PowerManager.THERMAL_STATUS_MODERATE -> "moderate"
            else -> "severe"
        }
    } else null
    val text = speedReport(results, APP_VERSION, "${Build.MANUFACTURER} ${Build.MODEL}", Build.VERSION.RELEASE, screen, heat)
    shareText("Yard speed test", "Share the report", text)
}
