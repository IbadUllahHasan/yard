package yard.drone.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** What changed about one part of Yard. */
internal class ChangeGroup(val title: String, val lines: List<String>)

internal class Release(val version: String, val groups: List<ChangeGroup>)

private fun group(title: String, vararg lines: String) = ChangeGroup(title, lines.toList())

/** The newest version is first, and in it what pilots notice most. Each line is one short sentence. */
internal val Releases = listOf(
    Release(
        "3.0",
        listOf(
            group(
                "Maps and weather",
                "The city is a kilometer across, with a river, bridges and towers.",
                "Cars, buses, birds and boats are on their way. Bump into people and they tell you.",
                "Choose rain or fog, and day, sunset or night with street lights.",
                "A big full moon hangs over clear nights.",
                "Water mirrors the hills, the boats and the sky.",
                "Houses have bricks, tiles, shops, and rooms behind the glass.",
                "The drone has a new shape, and its propellers blur when they turn.",
            ),
            group(
                "Learn and compete",
                "Flight school has a first flight, six lessons, and jobs that your stars open.",
                "Emergencies practise a lost signal, a gust, a battery fault and no GPS.",
                "Daily is a new course each day, the same for everyone, with a score to share.",
                "Your best race flies along in blue.",
            ),
            group(
                "Photos and videos",
                "The shutter saves photos and videos in your gallery, without the sticks.",
                "Auto flies a circle, a pull away, a rocket or a spiral, and films it.",
                "The camera zooms to 2 and 4 times.",
            ),
            group(
                "Controllers",
                "Xbox, PlayStation and most other gamepads fly Yard, by Bluetooth or cable.",
                "The controller page sets up the buttons and tests every stick.",
                "Yard finds a DJI remote by itself, or with a tap on Reconnect.",
                "A lesson with a drawing of the remote teaches its buttons one by one.",
                "The remote's shutter takes photos, and starts and stops videos.",
                "Its return button stops the drone, and flies it home when held.",
            ),
            group(
                "Smoother flying",
                "Shadows cost far less, so slower phones have them too.",
                "Auto finds the best picture for your phone, and remembers it.",
                "Slow phones get a lighter picture that stays sharp.",
                "High eases off before it stutters.",
                "The speed test in the settings shows how fast your phone is.",
                "Yard opens on Android 8.1 too, and says so when a phone cannot show the 3D.",
            ),
            group(
                "Menus",
                "The house at the top left pauses the flight and asks what is next.",
                "The small map shows the real streets, roofs and water around the drone.",
                "Tap the small map to see the whole map from above.",
                "One button takes off, lands where you are, or flies home.",
                "The phone vibrates for a crash, a landing and a low battery, if you like.",
                "Tap beside the settings to close them.",
            ),
        ),
    ),
    Release(
        "2.0",
        listOf(
            group(
                "New",
                "Lake, City and Coast, with hills, water and roofs to land on.",
                "Gate races and precision landings keep your best result on each map.",
                "A welcome screen, a choice of maps and a Start button.",
                "The motors and the wind sound, and a low battery beeps.",
                "View puts the camera behind the drone.",
            ),
            group(
                "More like a real flight",
                "Flights begin and end on the ground, and a summary shows each one.",
                "The battery lasts up to 31 minutes, warns when low and brings the drone home.",
                "After a hit the drone drops to the ground.",
            ),
        ),
    ),
    Release(
        "1.3 to 1.6",
        listOf(
            group(
                "New",
                "The maps are in 3D, with sunlight, shadows and clouds.",
                "The drone holds still in calm air, and stays where it stops.",
                "Wind shows its direction and speed at the top.",
                "Settings are one short list that slides in from the right.",
            ),
        ),
    ),
)

@Composable
internal fun ChangesDialog(onClose: () -> Unit) {
    // On its side a phone is wide and low, so the list gets most of the height.
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxHeight(0.92f)
                .widthIn(max = 560.dp)
                .fillMaxWidth(0.9f)
                .background(Color(0xFF16191D), RoundedCornerShape(16.dp))
                .padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                Text("What's new", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                OptionChip("  Close  ", true, Modifier, onClose)
            }
            LazyColumn(Modifier.weight(1f).padding(end = 8.dp)) {
                for (release in Releases) {
                    item {
                        Text(
                            "Yard ${release.version}",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = if (release === Releases.first()) 0.dp else 22.dp),
                        )
                    }
                    items(release.groups) { group ->
                        SideHeading(group.title)
                        for (line in group.lines) Row(Modifier.padding(bottom = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("•", color = Muted, style = MaterialTheme.typography.bodyMedium)
                            Text(line, color = Color(0xFFE4EAEF), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}
