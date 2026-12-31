package yard.drone.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import yard.drone.app.audio.Loudness
import yard.drone.app.physics.PhysicsMode
import yard.drone.app.physics.StickFeel
import yard.drone.app.physics.Wind
import yard.drone.app.sim.Activity

internal enum class Units(
    val label: String,
    private val perMeter: Float,
    private val distanceUnit: String,
    private val perMeterPerSecond: Float,
    private val speedUnit: String,
) {
    METRIC("Metres", 1f, "m", 1f, "m/s"),
    IMPERIAL("Feet", 3.28084f, "ft", 2.23694f, "mph");

    fun distance(meters: Float): String = "%.1f %s".format(steady(meters * perMeter), distanceUnit)

    fun speed(metersPerSecond: Float): String = "%.1f %s".format(steady(metersPerSecond * perMeterPerSecond), speedUnit)

    /** Without this, a drone that sinks by a hair reads −0.0. */
    private fun steady(value: Float): Float = if (value > -0.05f && value < 0f) 0f else value
}

internal enum class StickSize(val label: String, val pad: Dp) {
    SMALL("Small", 104.dp),
    MEDIUM("Medium", 128.dp),
    LARGE("Large", 152.dp),
}

/** Everything about flying that the pilot can change, below the map choice. */
@Composable
internal fun FlightSettings(model: YardViewModel) {
    val coasting = model.physicsMode == PhysicsMode.ATTI
    Column(Modifier.fillMaxWidth()) {
        // A lesson brings its own wind, and today's challenge its light too.
        if (!model.setsItsOwnScene) Choice("Wind", Wind.entries, model.wind, { it.label }, model::selectWind)
        if (model.activity != Activity.DAILY) Choice("Light", Daylight.entries, model.light, { it.label }, model::selectLight)
        if (!model.setsItsOwnScene) Choice("Weather", Weather.entries, model.weather, { it.label }, model::selectWeather)
        Choice("Stick feel", StickFeel.entries, model.stickFeel, { it.label }, model::selectStickFeel)
        Choice("On-screen sticks", StickSize.entries, model.stickSize, { it.label }, model::selectStickSize)
        Choice("View", ViewFrom.entries, model.viewFrom, { it.label }, model::selectView)
        if (model.activity == Activity.GATES || model.activity == Activity.DAILY) {
            Choice("Your best race", listOf(true, false), model.ghosts, { if (it) "Flies along" else "Hidden" }, model::selectGhosts)
        }
        Choice("Sound", Loudness.entries, model.loudness, { it.label }, model::selectLoudness)
        Choice("Units", Units.entries, model.units, { it.label }, model::selectUnits)
        Choice("Graphics", Graphics.entries, model.graphics, { it.label }, model::selectGraphics)
        model.pictureNow?.let {
            Text("Now: ${it.words}.", color = Color(0xFFC5D0D8), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        }
        OptionChip("Test this phone's speed (1 minute)", false, Modifier.fillMaxWidth().padding(top = 6.dp), model::startSpeedTest)
        if (model.isTestApp && model.graphics == Graphics.BATTERY) {
            SideHeading("Battery picture, test app only")
            for (pair in BatteryTrial.entries.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                for (one in pair) OptionChip(one.label, one == model.batteryTrial, Modifier.weight(1f)) { model.batteryTrial = one }
            }
            Text(
                "Yard should look right on Fixed. If it does, tap the others one by one and see which bring the static back.",
                color = Color(0xFFC5D0D8),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        SideHeading("Expert")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text("ATTI mode", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(
                    "No position hold. The drone coasts, and drifts with the wind.",
                    color = Color(0xFFC5D0D8),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(checked = coasting, onCheckedChange = model::allowCoasting)
        }
    }
}

@Composable
private fun <T> Choice(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    SideHeading(title)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        for (option in options) {
            OptionChip(label(option), option == selected, Modifier.weight(1f)) { onSelect(option) }
        }
    }
}

/** The arrow points where the wind pushes, with up meaning away from the pilot's view. */
@Composable
internal fun WindReading(speed: Float, towardViewDeg: Float, units: Units) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 10.dp)) {
        Text("Wind", color = Color.White, fontWeight = FontWeight.SemiBold)
        Canvas(Modifier.padding(horizontal = 5.dp).size(16.dp).rotate(towardViewDeg)) {
            val x = size.width / 2f
            val tip = Offset(x, size.height * 0.08f)
            val stroke = 2.dp.toPx()
            drawLine(Color.White, Offset(x, size.height * 0.92f), tip, stroke)
            drawLine(Color.White, Offset(size.width * 0.2f, size.height * 0.42f), tip, stroke)
            drawLine(Color.White, Offset(size.width * 0.8f, size.height * 0.42f), tip, stroke)
        }
        Text(units.speed(speed), color = Color.White, fontWeight = FontWeight.SemiBold)
    }
}
