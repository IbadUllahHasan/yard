package yard.drone.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yard.drone.app.input.Pace
import yard.drone.app.physics.Wind
import yard.drone.app.sim.Activity
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.LandingRun
import yard.drone.app.usb.LinkPhase
import kotlin.math.cos
import kotlin.math.sin

/** Behind the start screens the camera circles the pad once in two minutes, above every roof. */
internal fun tourView(map: FlightMap, nanos: Long): AircraftState {
    val seconds = nanos / 1_000_000L % TOUR_MS / 1000.0
    val around = 2.0 * Math.PI * seconds * 1000.0 / TOUR_MS
    val world = builtWorld(map)
    return AircraftState.start().copy(
        x = world.tourRadius * sin(around).toFloat(),
        y = world.tourHeight,
        z = world.tourRadius * cos(around).toFloat(),
        yawDeg = Math.toDegrees(around).toFloat() + 180f,
        gimbalDeg = -20f,
    )
}

private const val TOUR_MS = 120_000L

/** The first screen: who is flying, and one button on. */
@Composable
internal fun WelcomeScreen(model: YardViewModel, onChangelog: () -> Unit) {
    val known = model.pilot
    var name by rememberSaveable { mutableStateOf(known) }
    var naming by rememberSaveable { mutableStateOf(known.isEmpty()) }
    val focus = LocalFocusManager.current
    fun start() {
        focus.clearFocus()
        model.namePilot(name)
        model.openChoice()
    }
    Shade {
        Column(
            Modifier
                .fillMaxHeight()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 40.dp, top = 24.dp, bottom = 24.dp)
                .width(300.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
            Column {
                Text("Yard", color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.ExtraBold)
                Text("Practise flying. The real drone stays in its bag.", color = Color.White)
            }
            if (naming) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(YardViewModel.MAX_NAME) },
                    label = { Text("Pilot name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Welcome back, $known",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        "Change",
                        color = Muted,
                        modifier = Modifier.clickable { naming = true }.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            WhiteButton("Start", ::start, Modifier.fillMaxWidth())
        }
        Text(
            APP_VERSION,
            color = Color.White.copy(alpha = 0.7f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .clickable(onClickLabel = "What changed", onClick = onChangelog)
                .padding(16.dp),
        )
    }
}

/** The second screen: what to do and where, how windy it is, and whether the remote is there. */
@Composable
internal fun ChooseScreen(model: YardViewModel, onConnect: () -> Unit, onAskDisconnect: () -> Unit) {
    Shade {
        Column(
            Modifier
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(start = 40.dp, top = 16.dp, bottom = 16.dp)
                .width(430.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BackArrow(
                    Modifier.clickable(onClickLabel = "Back", onClick = model::openWelcome).padding(end = 10.dp),
                )
                Text(
                    "Choose a flight",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                for (activity in Activity.entries) {
                    OptionChip(activity.label, activity == model.activity, Modifier.weight(if (activity == Activity.LANDING) 1.3f else 1f)) { model.selectActivity(activity) }
                }
            }
            SideHeading("Map")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (map in FlightMap.entries) {
                    MapCard(map, map == model.map, Modifier.weight(1f)) { model.selectMap(map) }
                }
            }
            Text(
                mapLine(model.map, model.activity, model.best(model.activity)),
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp),
            )
            SideHeading("Wind")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (wind in Wind.entries) {
                    OptionChip(wind.label, wind == model.wind, Modifier.weight(1f)) { model.selectWind(wind) }
                }
            }
        }
        Column(
            Modifier.align(Alignment.BottomEnd).padding(24.dp).width(190.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                Modifier.background(Panel, RoundedCornerShape(12.dp)).padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Remote", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(
                    remoteLine(model.phase, model.pace),
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                ConnectButton(model.phase, onConnect, onAskDisconnect, Modifier)
            }
            WhiteButton("Fly", model::openFlight, Modifier.fillMaxWidth())
        }
    }
}

/** What to expect on this map, or the best result there. */
internal fun mapLine(map: FlightMap, activity: Activity, best: Float?): String = when (activity) {
    Activity.FREE -> builtWorld(map).note
    Activity.GATES -> "${courseOf(map).gates.size} gates against the clock. " +
        if (best == null) "No time set here yet." else "Your best here: ${raceClock(best)}."
    Activity.LANDING -> "${courseOf(map).targets.size} landings, up to ${LandingRun.MOST} points each. " +
        if (best == null) "No points set here yet." else "Your best here: ${best.toInt()} points."
}

internal fun remoteLine(phase: LinkPhase, pace: Pace): String =
    if (phase is LinkPhase.NoDevice) "Optional. The sticks on the screen work too." else statusWord(phase, pace)

@Composable
private fun MapCard(map: FlightMap, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier
            .background(Panel, shape)
            .border(2.dp, if (selected) Color.White else Color.Transparent, shape)
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val world = builtWorld(map)
        Canvas(Modifier.size(50.dp).clipToBounds()) { drawMiniMap(OnThePad, world, halfMeters = CARD_HALF_METERS) }
        Text(map.label, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Wide enough to show the lake, the coast and the whole city. */
private const val CARD_HALF_METERS = 170f

private val OnThePad = AircraftState.start().copy(y = 0f)

/** Darkens the left side, where the words are, and leaves the view on the right. */
@Composable
private fun Shade(content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.horizontalGradient(0f to Color(0xD9101418), 0.45f to Color(0xA6101418), 0.75f to Color.Transparent)),
        content = content,
    )
}
