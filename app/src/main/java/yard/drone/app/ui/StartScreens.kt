package yard.drone.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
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
import kotlin.math.cos
import kotlin.math.sin
import yard.drone.app.input.Pace
import yard.drone.app.physics.Wind
import yard.drone.app.sim.Activity
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.LandingRun
import yard.drone.app.usb.LinkPhase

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
    var naming by rememberSaveable { mutableStateOf(known.isEmpty() && model.controller.pad == null) }
    // A gamepad would land in the box for the name, and the keyboard would cover the screen.
    LaunchedEffect(model.controller.pad != null) { if (model.controller.pad != null && name.isEmpty()) naming = false }
    val focus = LocalFocusManager.current
    fun start(go: () -> Unit) {
        focus.clearFocus()
        model.namePilot(name)
        go()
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
                        if (known.isEmpty()) "Welcome, pilot" else "Welcome back, $known",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        if (known.isEmpty()) "Add your name" else "Change",
                        color = Muted,
                        modifier = Modifier.focusRing(RoundedCornerShape(8.dp)).tappable { naming = true }.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            if (model.knowsPilot) {
                WhiteButton("Start", { start(model::openChoice) }, Modifier.fillMaxWidth().firstForPad(model))
            } else {
                Text("Have you flown a drone before?", color = Color.White, fontWeight = FontWeight.SemiBold)
                WhiteButton("New to this? Learn to fly", { start { model.meetPilot(isNew = true) } }, Modifier.fillMaxWidth().firstForPad(model))
                WhiteButton("I already fly", { start { model.meetPilot(isNew = false) } }, Modifier.fillMaxWidth())
            }
        }
        Text(
            APP_VERSION,
            color = Color.White.copy(alpha = 0.7f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                // A gamepad would end up here on its way to Start.
                .focusProperties { canFocus = false }
                .tappable(onClickLabel = "What changed", onClick = onChangelog)
                .padding(16.dp),
        )
    }
}

/** The second screen: what to do and where, how windy it is, and whether the remote is there. */
@Composable
internal fun ChooseScreen(model: YardViewModel, onConnect: () -> Unit, onAskDisconnect: () -> Unit) {
    Shade {
        // The title and the tabs stay where they are, whatever is under them.
        Column(Modifier.fillMaxHeight().padding(start = 40.dp, top = 16.dp).width(450.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BackArrow(
                    Modifier.tappable(onClickLabel = "Back", onClick = model::openWelcome).padding(end = 10.dp),
                )
                Text(
                    "Choose a flight",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            SlidingTabs(ActivityTabs, model.activity, Modifier.padding(top = 10.dp), model::selectActivity)
            AnimatedContent(
                model.activity,
                Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = { sideways(ActivityTabs.indexOfFirst { it.value == targetState } > ActivityTabs.indexOfFirst { it.value == initialState }) },
                contentAlignment = Alignment.TopStart,
                // The last three share a page, so that the maps stand still between them.
                contentKey = { if (it == Activity.SCHOOL || it == Activity.DAILY) it else Activity.FREE },
                label = "activity",
            ) { shown ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    when (shown) {
                        Activity.SCHOOL -> School(model)
                        Activity.DAILY -> Today(model)
                        else -> Places(model, shown)
                    }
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
                Text("Controller", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(
                    model.controller.pad?.let { "${it.name} is ready." } ?: remoteLine(model.phase, model.pace),
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                if (model.controller.pad == null) ConnectButton(model.phase, onConnect, onAskDisconnect, Modifier)
                Text(
                    "Set up and test",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.focusRing(RoundedCornerShape(8.dp)).tappable(onClick = model::openController).padding(horizontal = 12.dp, vertical = 6.dp),
                )
                if (model.phase is LinkPhase.Connected) Text(
                    "Learn its buttons",
                    color = StarGold,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.tappable(onClick = model::openGuide).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            WhiteButton("Fly", model::openFlight, Modifier.fillMaxWidth().firstForPad(model))
        }
    }
}

/** The widths fit the words. */
private val ActivityTabs = listOf(Activity.DAILY to 0.62f, Activity.SCHOOL to 1.2f, Activity.FREE to 0.95f, Activity.GATES to 0.9f, Activity.LANDING to 0.75f)
    .map { (activity, wide) -> Tab(activity, if (activity == Activity.LANDING) "Landing" else activity.label, wide) }

/** Where to fly, and in which wind, light and weather. */
@Composable
private fun Places(model: YardViewModel, activity: Activity) {
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (map in FlightMap.entries) {
            MapCard(map, map == model.map, Modifier.weight(1f)) { model.selectMap(map) }
        }
    }
    Text(
        mapLine(model.map, activity, model.best(activity)),
        color = Color.White,
        style = MaterialTheme.typography.bodySmall,
        // Always room for two, so that nothing under it moves.
        minLines = 2,
        modifier = Modifier.padding(top = 4.dp),
    )
    Line("Wind", Wind.entries, model.wind, { it.label }, model::selectWind)
    Line("Light", Daylight.entries, model.light, { it.label }, model::selectLight)
    Line("Weather", Weather.entries, model.weather, { it.label }, model::selectWeather)
}

/** A choice in one line, so that all of them fit under the maps without scrolling. */
@Composable
private fun <T> Line(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color(0xFFC5D0D8), fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.width(76.dp))
        for (option in options) OptionChip(label(option), option == selected, Modifier.weight(1f)) { onSelect(option) }
    }
}

/** Today's challenge, and how it went so far. */
@Composable
private fun Today(model: YardViewModel) {
    val daily = model.daily
    val best = model.dailyBest
    Row(
        Modifier.padding(top = 10.dp).background(Panel, RoundedCornerShape(12.dp)).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val picture = rememberMapPicture(daily.map)
        Canvas(Modifier.size(150.dp).clip(RoundedCornerShape(8.dp))) { drawCourse(daily, picture) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(daily.title, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Text("${daily.about}.", color = Color.White)
            Text(
                "${Daily.GATES} gates, then a landing on the pad. Everyone gets the same flight today, and a new one tomorrow.",
                color = Color(0xFFC5D0D8),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(if (best == null) "Not flown yet today." else "Your best today: $best points", color = StarGold, fontWeight = FontWeight.Bold)
            if (model.dailyStreak > 1) Text("${model.dailyStreak} days in a row", color = Color.White, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** All flights of the flight school. Jobs that need more stars are dim, and say how many. */
@Composable
private fun School(model: YardViewModel) {
    val total = model.starCount()
    Text(
        "${model.mission.title}. ${model.mission.about}",
        color = Color.White,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = 8.dp),
    )
    if (model.mission.graded) Text(starLine(model.mission), color = Color(0xFFC5D0D8), style = MaterialTheme.typography.bodySmall)
    for (grade in Grade.entries) {
        SideHeading(if (grade == Grade.EMERGENCY || grade == Grade.JOB) "${grade.label}   you have $total ★" else grade.label)
        for (pair in Mission.entries.filter { it.grade == grade }.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                for (mission in pair) MissionRow(model, mission, total, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MissionRow(model: YardViewModel, mission: Mission, total: Int, modifier: Modifier) {
    val open = total >= mission.needs
    val selected = mission == model.mission
    val ink = if (selected) Ink else if (open) Color.White else Muted
    Row(
        modifier
            .focusRing(RoundedCornerShape(8.dp))
            .background(if (selected) Color.White else Color(0xFF2A2A2E), RoundedCornerShape(8.dp))
            .tappable(enabled = open) { model.selectMission(mission) }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(mission.title, color = ink, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(
            when {
                !open -> "needs ${mission.needs} ★"
                mission.graded -> stars(model.starsOf(mission))
                model.isDone(mission) -> "Done"
                else -> ""
            },
            color = if (selected) Color(0xFFA86A00) else if (open) StarGold else Muted,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** What to expect on this map, or the best result there. */
internal fun mapLine(map: FlightMap, activity: Activity, best: Float?): String = when (activity) {
    Activity.FREE -> builtWorld(map).note
    Activity.GATES -> "${courseOf(map).gates.size} gates against the clock. " +
        if (best == null) "No time set here yet." else "Your best here: ${raceClock(best)}."
    Activity.SCHOOL, Activity.DAILY -> ""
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
            .focusRing(shape)
            .background(Panel, shape)
            .border(2.dp, if (selected) Color.White else Color.Transparent, shape)
            .tappable(onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val picture = rememberMapPicture(map, isSmall = true)
        Canvas(Modifier.size(72.dp, 50.dp).clip(RoundedCornerShape(6.dp))) { drawMap(map, picture, MapWindow(0f, 0f, size.width, size.height, CARD_HALF_METERS)) }
        Text(map.label, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Wide enough to show the lake, the coast and the whole city. */
private const val CARD_HALF_METERS = 125f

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
