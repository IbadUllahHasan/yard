package yard.drone.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import yard.drone.app.sim.Activity

/** What the house opens: the flight stands still until the pilot picks one of these. */
@Composable
internal fun HomeMenu(model: YardViewModel) {
    val taps = remember { MutableInteractionSource() }
    // Takes every tap, so that nothing under it moves.
    Box(
        Modifier.fillMaxSize().background(Color(0x99000000)).clickable(taps, indication = null) { },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.width(260.dp).background(Color(0xF2101418), RoundedCornerShape(14.dp)).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (model.stage == Stage.PARKED) "Menu" else "Paused",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge,
            )
            MenuRow("Keep flying", main = true, model::closeHomeMenu, Modifier.firstForPad(model))
            MenuRow("Start again", main = false, model::reset)
            // A lesson belongs to its map, and so does today's challenge.
            val other = if (model.activity == Activity.SCHOOL) "Change lesson" else if (model.activity == Activity.DAILY) "Change flight" else "Change map"
            MenuRow(other, main = false, model::openChoice)
            MenuRow("Main menu", main = false, model::leaveToWelcome)
        }
    }
}

@Composable
private fun MenuRow(label: String, main: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        label,
        color = if (main) Ink else Color.White,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .focusRing(RoundedCornerShape(10.dp))
            .background(if (main) Color.White else Color(0xFF2A2A2E), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
    )
}
