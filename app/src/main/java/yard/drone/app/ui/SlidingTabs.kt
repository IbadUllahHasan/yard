package yard.drone.app.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** A tab and how wide it is, next to the others. */
internal class Tab<T>(val value: T, val label: String, val wide: Float = 1f)

/** Tabs in one bar. The white one is a slide that moves to whatever is picked. */
@Composable
internal fun <T> SlidingTabs(tabs: List<Tab<T>>, chosen: T, modifier: Modifier = Modifier, onChoose: (T) -> Unit) {
    val number = tabs.indexOfFirst { it.value == chosen }.coerceAtLeast(0)
    val all = tabs.sumOf { it.wide.toDouble() }.toFloat()
    val move = spring<Float>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
    val start by animateFloatAsState(tabs.take(number).sumOf { it.wide.toDouble() }.toFloat() / all, move, label = "start")
    val share by animateFloatAsState(tabs[number].wide / all, move, label = "share")
    BoxWithConstraints(modifier.fillMaxWidth().height(38.dp).background(Color(0xE62A2A2E), RoundedCornerShape(10.dp)).padding(3.dp)) {
        Box(Modifier.offset(x = maxWidth * start).width(maxWidth * share).fillMaxHeight().background(Color.White, RoundedCornerShape(8.dp)))
        Row(Modifier.fillMaxSize()) {
            var before = 0f
            for (tab in tabs) {
                val from = before / all
                val to = (before + tab.wide) / all
                before += tab.wide
                // The words turn dark as far as the slide is under them.
                val covered = ((minOf(to, start + share) - maxOf(from, start)) / (to - from)).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .weight(tab.wide)
                        .fillMaxHeight()
                        .focusRing(RoundedCornerShape(8.dp))
                        .semantics { selected = tab.value == chosen }
                        .tappable(role = Role.Tab) { onChoose(tab.value) },
                    contentAlignment = Alignment.Center,
                ) { Text(tab.label, color = lerp(Color.White, Ink, covered), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}
