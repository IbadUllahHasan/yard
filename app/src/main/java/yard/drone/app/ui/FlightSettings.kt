package yard.drone.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import yard.drone.app.physics.Wind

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
