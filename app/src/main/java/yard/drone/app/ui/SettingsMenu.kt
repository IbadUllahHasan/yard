package yard.drone.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import yard.drone.app.audio.Loudness
import yard.drone.app.physics.PhysicsMode
import yard.drone.app.physics.StickFeel
import yard.drone.app.physics.Wind
import yard.drone.app.sim.Activity
import yard.drone.app.usb.LinkPhase

/** The parts of the settings. Whatever belongs to the flight itself is behind the house, and only there. */
internal enum class SideTab(val label: String) { WORLD("World"), FLYING("Flying"), CONTROLS("Controls"), APP("App") }

private val Quiet = Color(0xFFC5D0D8)

/** Slides in over the right side of the flight, which waits. A tap beside it closes it. */
@Composable
internal fun SettingsMenu(model: YardViewModel, onConnect: () -> Unit, onAskDisconnect: () -> Unit, onChangelog: () -> Unit) {
    val open = model.sidebarOpen && model.guide == null
    AnimatedVisibility(open, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
        val taps = remember { MutableInteractionSource() }
        // Light enough to see what a change of light or weather does.
        Box(
            Modifier.fillMaxSize().background(Color(0x40000000))
                .clickable(taps, indication = null, onClickLabel = "Close the settings", onClick = model::closeSidebar),
        )
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
        AnimatedVisibility(
            open,
            enter = slideInHorizontally(tween(240)) { sidebarEnterOffsetPx(it) },
            exit = slideOutHorizontally(tween(200)) { sidebarEnterOffsetPx(it) },
        ) {
            BoxWithConstraints(Modifier.fillMaxHeight()) {
                Panel(model, onConnect, onAskDisconnect, onChangelog, Modifier.width(sidebarWidth(maxWidth)))
            }
        }
    }
}

@Composable
private fun Panel(model: YardViewModel, onConnect: () -> Unit, onAskDisconnect: () -> Unit, onChangelog: () -> Unit, modifier: Modifier) {
    val taps = remember { MutableInteractionSource() }
    Column(
        // Takes every tap, so that none falls through to what is under it.
        modifier.fillMaxHeight().background(Color(0xF71C1D20)).clickable(taps, indication = null) { },
    ) {
        // Darker than the page, so that the tabs read as its head.
        Column(Modifier.background(Color(0xFF0D0E10)).padding(start = 14.dp, end = 14.dp, top = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BackArrow(Modifier.tappable(onClickLabel = "Back", onClick = model::closeSidebar).padding(end = 8.dp, top = 4.dp, bottom = 4.dp))
                Text("Settings", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (model.stage != Stage.PARKED) Text("The flight waits", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            LineTabs(SideTab.entries.map { Tab(it, it.label, if (it == SideTab.CONTROLS) 1.25f else if (it == SideTab.APP) 0.75f else 1f) }, model.sideTab, Modifier.padding(top = 2.dp)) { model.sideTab = it }
        }
        AnimatedContent(
            model.sideTab,
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
            transitionSpec = { sideways(targetState > initialState) },
            contentAlignment = Alignment.TopStart,
            label = "tab",
        ) { tab ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 14.dp)) {
                when (tab) {
                    SideTab.WORLD -> WorldSettings(model)
                    SideTab.FLYING -> FlyingSettings(model)
                    SideTab.CONTROLS -> ControlSettings(model, onConnect, onAskDisconnect)
                    SideTab.APP -> AppSettings(model, onChangelog)
                }
            }
        }
    }
}

/** The next page comes in from the side that its tab is on. */
internal fun sideways(toTheRight: Boolean) = (slideInHorizontally(tween(240)) { if (toTheRight) it / 6 else -it / 6 } + fadeIn(tween(200, delayMillis = 60))) togetherWith
    (slideOutHorizontally(tween(180)) { if (toTheRight) -it / 6 else it / 6 } + fadeOut(tween(120)))

@Composable
private fun WorldSettings(model: YardViewModel) {
    // A lesson brings its own wind, and today's challenge its light too.
    if (model.activity != Activity.DAILY) Choice("Light", Daylight.entries, model.light, { it.label }, model::selectLight)
    if (model.setsItsOwnScene) {
        val whose = if (model.activity == Activity.DAILY) "Today's challenge brings its own light, wind and weather, the same for everyone." else "Each lesson brings its own wind, and is flown in clear air."
        return Text(whose, color = Quiet, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 14.dp))
    }
    Choice("Weather", Weather.entries, model.weather, { it.label }, model::selectWeather)
    Choice("Wind", Wind.entries, model.wind, { it.label }, model::selectWind)
}

@Composable
private fun FlyingSettings(model: YardViewModel) {
    Choice("Stick feel", StickFeel.entries, model.stickFeel, { it.label }, model::selectStickFeel)
    Choice("View", ViewFrom.entries, model.viewFrom, { it.label }, model::selectView)
    if (model.activity == Activity.GATES || model.activity == Activity.DAILY) {
        Choice("Your best race", listOf(true, false), model.ghosts, { if (it) "Flies along" else "Hidden" }, model::selectGhosts)
    }
    SideHeading("Expert")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text("ATTI mode", color = Color.White, fontWeight = FontWeight.SemiBold)
            Text("No position hold. The drone coasts, and drifts with the wind.", color = Quiet, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = model.physicsMode == PhysicsMode.ATTI, onCheckedChange = model::allowCoasting)
    }
}

@Composable
private fun ControlSettings(model: YardViewModel, onConnect: () -> Unit, onAskDisconnect: () -> Unit) {
    SideHeading("Controller")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            model.controller.pad?.let { "${it.name} is ready." } ?: remoteLine(model.phase, model.pace),
            color = Color.White, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
        )
        if (model.controller.pad == null) ConnectButton(model.phase, onConnect, onAskDisconnect, Modifier)
    }
    OptionChip("Set up and test", false, Modifier.fillMaxWidth().padding(top = 6.dp), model::openController)
    if (model.phase is LinkPhase.Connected) OptionChip("Learn its buttons", false, Modifier.fillMaxWidth().padding(top = 6.dp), model::openGuide)
    Choice("On-screen sticks", StickSize.entries, model.stickSize, { it.label }, model::selectStickSize)
    Choice("Vibration", listOf(true, false), model.vibrates, { if (it) "On" else "Off" }, model::selectVibration)
}

@Composable
private fun AppSettings(model: YardViewModel, onChangelog: () -> Unit) {
    Choice("Graphics", Graphics.entries, model.graphics, { it.label }, model::selectGraphics)
    model.pictureNow?.let {
        Text("Now: ${it.words}.", color = Quiet, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
    }
    OptionChip("Test this phone's speed (1 minute)", false, Modifier.fillMaxWidth().padding(top = 6.dp), model::startSpeedTest)
    Choice("Sound", Loudness.entries, model.loudness, { it.label }, model::selectLoudness)
    Choice("Units", Units.entries, model.units, { it.label }, model::selectUnits)
    ProgressSettings(model)
    SideHeading("Yard $APP_VERSION")
    OptionChip("What's new", false, Modifier.fillMaxWidth(), onChangelog)
}

@Composable
private fun <T> Choice(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    SideHeading(title)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        for (option in options) OptionChip(label(option), option == selected, Modifier.weight(1f)) { onSelect(option) }
    }
}
