package yard.drone.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import yard.drone.app.audio.playFlight
import yard.drone.app.input.Pace
import yard.drone.app.physics.ObstacleKind
import yard.drone.app.physics.Wind
import yard.drone.app.sim.Activity
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.SpeedMode
import yard.drone.app.sim.Spot
import yard.drone.app.sim.Trouble
import yard.drone.app.usb.LinkPhase
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

internal val Ink = Color(0xFF172026)
internal val Panel = Color(0xCC101418)
internal val Muted = Color(0xFF9AABBA)

/** Same green the Live box uses. Connected is drawn in it. */
internal val LiveGreen = Color(0xFF128A45)
internal val NotConnectedRed = Color(0xFFE10600)

/**
 * Pixels the settings panel starts to the right of where it rests.
 * A positive value is off the right edge. The flight picture is not dimmed.
 */
internal fun sidebarEnterOffsetPx(panelWidthPx: Int): Int = panelWidthPx.coerceAtLeast(0)

/** The panel stays at most this wide so the flight picture has room beside it. */
internal val SidebarMaxWidth = 320.dp

internal const val SIDEBAR_WIDTH_FRACTION = 0.86f

/** Width of the settings panel: 86% of the screen, and never more than [SidebarMaxWidth]. */
internal fun sidebarWidth(screenWidth: Dp): Dp {
    val fraction = screenWidth * SIDEBAR_WIDTH_FRACTION
    return if (fraction < SidebarMaxWidth) fraction else SidebarMaxWidth
}

/** Grey at the bottom of the sidebar. Goes up by 0.1 on every apk. */
internal const val APP_VERSION = "3.0"

/** Landscape width, in dp, of a wide phone such as an S23 Ultra. */
internal const val WIDE_PHONE_WIDTH_DP = 800

private const val NEAR_PAD_METERS = 3f

/** The top readout sits in the space the status bar used to take. */
internal val TopHudPadding = 4.dp

/** Half the minimap's world window. Farther than this, a mark sits on the edge. */
internal const val MINIMAP_HALF_METERS = 36f

internal val ScreenChangelog = listOf(
    "The city ended after a few blocks. It is now a kilometer across, with a river, bridges and towers.",
    "Nothing moved. Cars, buses, people, birds and boats are now on their way, and cars can be hit.",
    "It was always dry and clear. Weather now brings rain or fog, and Light has a night with street lights.",
    "Every flight was the same. Daily is a new course each day, the same for everyone, with a score to share.",
    "You raced alone. Your best race now flies along in blue, and each gate shows how far ahead you are.",
    "Nothing ever went wrong. Emergencies now practise a lost signal, a gust, a battery fault and no GPS.",
    "Only a DJI remote could fly. Xbox, PlayStation and most other gamepads now do too, by Bluetooth or cable.",
    "Buttons were fixed. The controller page now lets you choose what each button and each stick does.",
    "Nobody knew which controllers work. The same page tests yours, and makes a report that you can share.",
    "The house at the top left did nothing. It now pauses the flight and asks what is next.",
    "Your best views were lost. The shutter now saves photos and videos in your gallery, without the sticks.",
    "Smooth filming was hard. Auto now flies a circle, a pull away, a rocket or a spiral, and films it.",
    "The camera had one lens. The button beside the shutter now zooms to 2 and 4 times.",
    "It was always noon. Light in the settings now brings the sunset, with lit windows and street lights.",
    "Water was a flat blue. It now mirrors the hills, the boats and the sky, and glitters toward the sun.",
    "Houses were plain boxes. They now have bricks, tiles, rooms behind the glass, shops and balconies.",
    "Nobody showed you how to fly. Flight school has a first flight, six lessons, and jobs that your stars open.",
    "The small map showed only what was near. Tap it to see the whole map from above, and where you are.",
    "Park and Block were small. Lake, City and Coast take their place, with hills, water and roofs to land on.",
    "There was nothing to aim for. Gate races and precision landings now keep your best result on each map.",
    "Flying was silent. The motors and the wind now sound, and a low battery beeps. Sound has a setting.",
    "A hit froze the picture. The drone now drops to the ground before the summary comes up.",
    "The view was always from the drone. View in the settings can now put it behind the drone.",
    "The app opened in mid-air. It now has a welcome screen, a map choice and a Start button.",
    "Flights began above the pad. They now begin on it: tap Take off, or push the left stick up.",
    "Landing did nothing. The motors now stop, and a summary shows the flight's time, distance and more.",
    "The battery never ran down. It now lasts up to 31 minutes, warns when low and brings the drone home.",
    "Only the remote could tilt the camera. The slider on the right edge now does it too.",
    "The drone flew on behind the settings. Opening them now pauses the flight.",
    "The maps were flat drawings. They are now in 3D, with sunlight, shadows, haze and clouds.",
    "The yard was small. A neighbourhood with streets, houses, gardens and a power line takes its place.",
    "Trees stood still in the wind. They now sway with it.",
    "Graphics is a new setting. Auto keeps the flight smooth, and Battery makes the phone last longer.",
    "The drone drifted as if there were wind. In calm air it now holds still.",
    "The drone backed up after a stop. It now comes to rest where it stops.",
    "Wind had no sign on the screen. Breeze and Gusty now show an arrow and a speed at the top.",
    "Settings had 48 sliders. They are now a short list, and old slider values are cleared.",
    "Settings were on the picture. They now slide in from the right with the flight picture still visible and no grey cover.",
    "Connect was in a bar. It is Not connected in red, or Connected in the Live green.",
    "A live link used to drop at once. It now asks before it drops.",
    "The version was 1.2. It is now 1.3, grey at the bottom, and a tap opens this list.",
    "The status and navigation bars were on screen. They are hidden, and the top readout sits higher.",
    "The phone could leave landscape. It stays landscape.",
    "The left readout had a wide gap on a wide phone. It sits further left.",
    "Joystick logic was open. It starts collapsed.",
    "The map arrow could leave the map. Aircraft and pad stay inside, with a short arrow out.",
    "The function button did not open settings. It now opens and closes them.",
    "Aircraft power did not reset. One camera-mode press now resets.",
    "Joystick logic had no arrow; it now has a dropdown arrow.",
    "The screen had these checklist lines apart. They are now together.",
)

internal const val CableHint =
    "Bottom USB-C, data cable, phone as host. Leave the clamp cable unplugged."

internal const val CAMERA_FOV_H_DEGREES = 83.0
internal val CAMERA_FOV_H_RADIANS = CAMERA_FOV_H_DEGREES * PI / 180.0

/** How wide the camera sees with this zoom, in radians. */
internal fun fovAt(zoom: Float): Double = 2.0 * atan(tan(CAMERA_FOV_H_RADIANS / 2.0) / zoom)

@Composable
fun YardApp(model: YardViewModel, onConnect: () -> Unit, onDisconnect: () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFE7EEF4), surface = Panel)) {
        var lastFrame by remember { mutableStateOf(0L) }
        var confirmDisconnect by remember { mutableStateOf(false) }
        var showChangelog by remember { mutableStateOf(false) }
        var pictureWidth by remember { mutableIntStateOf(0) }
        var pictureHeight by remember { mutableIntStateOf(0) }
        fun above() = viewFromAbove(model.map, model.aircraft, max(pictureWidth, 1).toFloat(), max(pictureHeight, 1).toFloat(),
            model.goals().ifEmpty { listOfNotNull(model.goal()) })
        val picture = rememberFlightScene(model.map, model.lightNow, model.weatherNow, model.graphics, model.course, model.activity, model.mission, model.nextGoal)
        LaunchedEffect(picture) {
            while (isActive) {
                withFrameNanos { frame ->
                    if (lastFrame != 0L) {
                        model.frame((frame - lastFrame) / 1_000_000_000f)
                    }
                    lastFrame = frame
                    val flying = model.screen == Screen.FLIGHT
                    val eye = if (model.mapOpen) above() else if (flying) model.eye else tourView(model.map, frame)
                    // From its own camera the drone is not in the picture.
                    val drone = model.aircraft.takeIf { !flying || model.viewFrom == ViewFrom.BEHIND }
                    val propSpeed = if (model.paused) 0f else model.propSpeed
                    picture?.draw(frame, eye, pictureWidth, model.windSpeed, model.windTowardDeg, drone, propSpeed, hazy = !model.mapOpen,
                        zoom = if (flying && !model.mapOpen) model.zoom else 1f, filming = model.filming && !model.paused, life = model.lifeAround(eye), ghost = model.ghostFor(eye))
                }
            }
        }
        LaunchedEffect(Unit) {
            // The map cards need all of them. This way the first screen does not wait for that.
            withContext(Dispatchers.Default) { FlightMap.entries.forEach { Life.of(it, Activity.FREE) } }
        }
        CameraWork(model, picture)
        val world = builtWorld(model.map)
        val haptics = LocalHapticFeedback.current
        LaunchedEffect(model.stage) {
            if (model.stage == Stage.CRASHED) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        LaunchedEffect(model.audible) { if (model.audible) playFlight(model.sound) }
        BackHandler(enabled = model.screen != Screen.WELCOME) {
            when {
                model.controllerOpen -> model.closeController()
                model.screen == Screen.CHOOSE -> model.openWelcome()
                model.mapOpen -> model.toggleMap()
                model.homeMenu -> model.closeHomeMenu()
                model.summary != null -> model.openChoice()
                else -> model.toggleSidebar()
            }
        }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
        // The surface keeps its size when the settings open. Only the picture on it gets narrower.
        if (picture != null) AndroidView({ picture.surface }, Modifier.fillMaxSize()) else NoPicture()
        when (model.screen) {
            Screen.WELCOME -> WelcomeScreen(model, onChangelog = { showChangelog = true })
            Screen.CHOOSE -> ChooseScreen(model, onConnect, onAskDisconnect = { confirmDisconnect = true })
            Screen.FLIGHT -> Unit
        }
        // On the other screens this stays empty, and only measures how wide the picture is.
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight().onSizeChanged { pictureWidth = it.width; pictureHeight = it.height }) {
                if (model.screen != Screen.FLIGHT) return@Box
                if (model.mapOpen) {
                    BigMap(model, above())
                    return@Box
                }
                Canvas(Modifier.fillMaxSize()) {
                    val craft = model.aircraft
                    val eye = model.eye
                    if (model.flash > 0.01f) drawRect(NotConnectedRed, alpha = 0.5f * model.flash)
                    if (model.trouble == Trouble.SIGNAL) drawNoSignal(model.raceSeconds)
                    if (model.blink > 0.01f) drawRect(Color.White, alpha = 0.7f * model.blink)
                    if (model.stage == Stage.PARKED || model.stage == Stage.CRASHED) return@Canvas
                    val fov = fovAt(model.zoom)
                    if (model.viewFrom == ViewFrom.CAMERA) drawCrosshair()
                    val goal = model.goal()
                    if (goal != null) {
                        drawGoal(goal, eye, fov)
                        return@Canvas
                    }
                    // Right above the pad there is nothing to find.
                    if (distanceFromPad(craft) < NEAR_PAD_METERS) return@Canvas
                    val homeCam = cameraPoint(
                        craft.homeX,
                        0.02f,
                        craft.homeZ,
                        eye.x,
                        eye.y,
                        eye.z,
                        eye.yawDeg,
                        eye.gimbalDeg,
                    )
                    if (homeCam != null) {
                        val arrow = homeArrow(homeCam, size.width, size.height, fov)
                        if (arrow != null) drawHomeArrow(arrow)
                    }
                }
                FlightHud(model = model, world = world)
                if (model.homeMenu) HomeMenu(model)
            }
            AnimatedVisibility(
                visible = model.sidebarOpen,
                enter = slideInHorizontally { sidebarEnterOffsetPx(it) } +
                    expandHorizontally(expandFrom = Alignment.End),
                exit = slideOutHorizontally { sidebarEnterOffsetPx(it) } +
                    shrinkHorizontally(shrinkTowards = Alignment.End),
            ) {
                SettingsSidebar(
                    model,
                    world,
                    onConnect,
                    onAskDisconnect = { confirmDisconnect = true },
                    onChangelog = { showChangelog = true },
                    onClose = model::closeSidebar,
                    modifier = Modifier.fillMaxHeight(),
                )
            }
        }
        }
        if (model.controllerOpen) ControllerScreen(model)
        if (confirmDisconnect) {
            DisconnectDialog(
                onDisconnect = {
                    confirmDisconnect = false
                    onDisconnect()
                },
                onCancel = { confirmDisconnect = false },
            )
        }
        if (showChangelog) {
            ChangelogDialog(onClose = { showChangelog = false })
        }
    }
}

@Composable
private fun NoPicture() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("This phone's graphics driver cannot show the 3D picture.", color = Color.White)
    }
}

private fun DrawScope.drawCrosshair() {
    val color = Color.White.copy(alpha = 0.9f)
    val middle = center
    drawLine(color, middle - Offset(14f, 0f), middle + Offset(14f, 0f), 2f)
    drawLine(color, middle - Offset(0f, 14f), middle + Offset(0f, 14f), 2f)
}

@Composable
private fun FlightHud(
    model: YardViewModel,
    world: BuiltWorld,
) {
    val craft = model.aircraft
    val sticks = model.sticksOnScreen()
    // A gamepad flies without the cable that the remote needs.
    val padName = model.controller.pad?.name?.takeIf { model.phase !is LinkPhase.Connected }
    val screenWidth = LocalConfiguration.current.screenWidthDp
    val left = leftHudPadding(screenWidth)
    Box(
        Modifier
            .fillMaxSize()
            .padding(top = TopHudPadding, bottom = 8.dp, end = 10.dp)
            .padding(start = left),
    ) {
        Row(
            Modifier.fillMaxWidth().align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HomeButton(model::openHomeMenu)
            // The open menu says this itself, and takes the width.
            if (!model.sidebarOpen) Text(
                padName ?: statusWord(model.phase, model.pace),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 2.dp)
                    .widthIn(max = if (screenWidth >= WIDE_PHONE_WIDTH_DP) 240.dp else 180.dp)
                    .background(if (padName != null) LiveGreen else statusPillColor(model.phase, model.pace), RoundedCornerShape(4.dp))
                    .clickable { model.toggleSidebar() }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
            Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BatteryReading(model.charge)
                if (model.windNow != Wind.CALM && !model.sidebarOpen) {
                    WindReading(model.windSpeed, model.windTowardDeg - craft.yawDeg, model.units)
                }
                SpeedMode.entries.forEach { speed ->
                    val selected = model.mode == speed
                    Text(
                        modeName(speed),
                        color = if (selected) Color.White else Color.White.copy(alpha = 0.62f),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .clickable(enabled = !model.remoteDriving) { model.selectMode(speed) },
                    )
                }
                Text(
                    "RC",
                    color = if (model.remoteDriving) Color(0xFFFF5B5B) else Color.White.copy(alpha = 0.35f),
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
                MoreButton(onClick = { model.toggleSidebar() })
            }
        }
        val corner = Modifier.align(Alignment.TopStart).padding(top = 40.dp)
        if (model.stage == Stage.PARKED || model.stage == Stage.CRASHED) {
            // The remote has no button for this, so the screen offers it either way.
            RoundAction("Take off", filled = false, enabled = model.stage == Stage.PARKED && model.summary == null, model::takeOff, corner)
        } else {
            RoundAction(
                if (model.returnHome) "Stop return" else "Return home",
                filled = model.returnHome,
                enabled = !model.remoteDriving || model.returnHome,
                onClick = model::toggleReturnHome,
                modifier = corner,
            )
        }
        val inward = stickPadInwardShift(model.remoteDriving, model.stickSize)
        StickPad(
            remoteDriving = model.remoteDriving,
            padSize = model.stickSize,
            horizontal = sticks.leftX,
            vertical = sticks.leftY,
            onChange = { x, y -> model.onTouch(model.touch.copy(leftX = x, leftY = y)) },
            onRelease = { model.onTouch(model.touch.copy(leftX = 0f, leftY = 0f)) },
            modifier = Modifier.align(Alignment.BottomStart).padding(start = inward, bottom = 78.dp),
        )
        StickPad(
            remoteDriving = model.remoteDriving,
            padSize = model.stickSize,
            horizontal = sticks.rightX,
            vertical = sticks.rightY,
            onChange = { x, y -> model.onTouch(model.touch.copy(rightX = x, rightY = y)) },
            onRelease = { model.onTouch(model.touch.copy(rightX = 0f, rightY = 0f)) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = inward, bottom = 78.dp),
        )
        TiltSlider(
            degrees = craft.gimbalDeg,
            onTilt = model::tiltCamera,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
        Telemetry(craft, world, model.units, model.goal(), model::toggleMap, Modifier.align(Alignment.BottomStart))
        ChallengeReading(model, Modifier.align(Alignment.TopCenter).padding(top = 40.dp))
        // The open settings leave no room for these.
        if (model.summary == null && !model.sidebarOpen) {
            ShotBar(model, Modifier.align(Alignment.TopCenter).padding(top = 40.dp, start = 136.dp, end = 206.dp))
            CameraButtons(model, Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 48.dp))
        }
        Text(
            "Reset",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .clickable { model.reset() }
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
        FlightMessage(model, Modifier.align(Alignment.Center))
    }
}

internal fun crashMessage(kind: ObstacleKind): String = "You hit ${kind.label}"

internal fun returnBlockedMessage(overhead: ObstacleKind?): String {
    val what = overhead?.label ?: "something"
    return "Return home stopped because $what is overhead. Fly clear of it, then try again."
}

/** Pauses the flight and asks what is next. */
@Composable
private fun HomeButton(onClick: () -> Unit) {
    // Larger than the house in it, so that a thumb finds it.
    Box(
        Modifier.size(width = 34.dp, height = 32.dp).clickable(onClickLabel = "Pause and menu", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { HomeIcon() }
}

@Composable
private fun HomeIcon() {
    Canvas(Modifier.size(20.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.5f, size.height * 0.16f)
            lineTo(size.width * 0.12f, size.height * 0.46f)
            lineTo(size.width * 0.24f, size.height * 0.46f)
            lineTo(size.width * 0.24f, size.height * 0.86f)
            lineTo(size.width * 0.42f, size.height * 0.86f)
            lineTo(size.width * 0.42f, size.height * 0.62f)
            lineTo(size.width * 0.58f, size.height * 0.62f)
            lineTo(size.width * 0.58f, size.height * 0.86f)
            lineTo(size.width * 0.76f, size.height * 0.86f)
            lineTo(size.width * 0.76f, size.height * 0.46f)
            lineTo(size.width * 0.88f, size.height * 0.46f)
            close()
        }
        drawPath(path, Color.White)
    }
}

@Composable
private fun MoreButton(onClick: () -> Unit) {
    Row(
        Modifier
            .background(Color.Black.copy(alpha = 0.28f), RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) {
            Box(Modifier.size(3.dp).background(Color.White, CircleShape))
        }
    }
}

/** The round button at the top left: Take off on the ground, Return home in the air. */
@Composable
private fun RoundAction(
    label: String,
    filled: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    Row(
        modifier.clickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .background(if (filled) Color.White else Color.Black.copy(alpha = 0.2f), CircleShape)
                .border(1.5.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(14.dp)) {
                val ink = if (filled) Ink else Color.White
                drawLine(ink, Offset(size.width / 2f, size.height * 0.82f), Offset(size.width / 2f, size.height * 0.22f), 2f)
                drawLine(ink, Offset(size.width * 0.22f, size.height * 0.48f), Offset(size.width / 2f, size.height * 0.18f), 2f)
                drawLine(ink, Offset(size.width * 0.78f, size.height * 0.48f), Offset(size.width / 2f, size.height * 0.18f), 2f)
            }
        }
        Text(
            label,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun Telemetry(craft: AircraftState, world: BuiltWorld, units: Units, goal: Spot?, onMap: () -> Unit, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Canvas(
            Modifier
                .size(62.dp)
                .clickable(onClickLabel = "Open the whole map", onClick = onMap)
                .background(world.chartFill, RoundedCornerShape(4.dp)),
        ) {
            drawMiniMap(craft, world, goal)
        }
        Column(Modifier.padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HeightIcon()
                Text(
                    units.distance(craft.y),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 6.dp),
                )
                Text(
                    units.speed(craft.vy),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                DistanceIcon()
                Text(
                    units.distance(distanceFromPad(craft)),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 6.dp),
                )
                Text(
                    units.speed(hypot(craft.vx, craft.vz)),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun HeightIcon() {
    Canvas(Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        drawLine(Color.White, Offset(w * 0.12f, h * 0.22f), Offset(w * 0.88f, h * 0.22f), 1.7f)
        drawLine(Color.White, Offset(w * 0.12f, h * 0.78f), Offset(w * 0.88f, h * 0.78f), 1.7f)
        drawLine(Color.White, Offset(w * 0.5f, h * 0.68f), Offset(w * 0.5f, h * 0.30f), 1.7f)
        drawLine(Color.White, Offset(w * 0.30f, h * 0.46f), Offset(w * 0.5f, h * 0.26f), 1.7f)
        drawLine(Color.White, Offset(w * 0.70f, h * 0.46f), Offset(w * 0.5f, h * 0.26f), 1.7f)
    }
}

@Composable
private fun DistanceIcon() {
    Canvas(Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        drawLine(Color.White, Offset(w * 0.18f, h * 0.16f), Offset(w * 0.18f, h * 0.84f), 1.7f)
        drawLine(Color.White, Offset(w * 0.82f, h * 0.16f), Offset(w * 0.82f, h * 0.84f), 1.7f)
        drawLine(Color.White, Offset(w * 0.28f, h * 0.5f), Offset(w * 0.70f, h * 0.5f), 1.7f)
        drawLine(Color.White, Offset(w * 0.54f, h * 0.32f), Offset(w * 0.74f, h * 0.5f), 1.7f)
        drawLine(Color.White, Offset(w * 0.54f, h * 0.68f), Offset(w * 0.74f, h * 0.5f), 1.7f)
    }
}

/** The long cable paragraph stays up until the link is actually connected. */
internal fun cableHintVisible(phase: LinkPhase): Boolean = phase !is LinkPhase.Connected

/**
 * Live and Slow stay one word. Silence says the on-screen sticks are flying.
 * Anything else is the reason the link is not up yet.
 */
internal fun statusWord(phase: LinkPhase, pace: Pace): String = when (phase) {
    LinkPhase.Connected -> when (pace) {
        Pace.LIVE -> "Live"
        Pace.SLOW -> "Slow"
        Pace.SILENT -> "Silent. On-screen sticks are flying."
    }
    LinkPhase.NoDevice -> "No controller. Plug your phone into the remote's bottom port."
    LinkPhase.NeedsPermission -> "Allow USB access, then the sticks can be read."
    LinkPhase.Probing -> "Looking for the sticks."
    LinkPhase.Waiting -> "Waiting for the first stick message."
    is LinkPhase.Failed -> phase.message
}

internal fun distanceFromPad(state: AircraftState): Float =
    hypot(state.x - state.homeX, state.z - state.homeZ)

internal fun modeName(mode: SpeedMode): String = when (mode) {
    SpeedMode.CINE -> "Cine"
    SpeedMode.NORMAL -> "Normal"
    SpeedMode.SPORT -> "Sport"
}

/** The remote's sticks are only shown, not touched, so they stay small. */
internal fun stickPadSize(remoteDriving: Boolean, size: StickSize = StickSize.MEDIUM): Dp =
    if (remoteDriving) 76.dp else size.pad

/** New center sits on the inner edge of the old circle, the same distance each side of the screen. */
internal fun stickPadInwardShift(remoteDriving: Boolean, size: StickSize = StickSize.MEDIUM): Dp =
    stickPadSize(remoteDriving, size) / 2

internal fun stickPadAlpha(remoteDriving: Boolean): Float = if (remoteDriving) 0.32f else 1f

internal fun connectLabel(phase: LinkPhase): String =
    if (phase is LinkPhase.Connected) "Connected" else "Not connected"

internal fun connectColor(phase: LinkPhase): Color =
    if (phase is LinkPhase.Connected) LiveGreen else NotConnectedRed

/** A live link asks before it drops. Anything else connects immediately. */
internal fun connectPressAsksBeforeDisconnect(phase: LinkPhase): Boolean = phase is LinkPhase.Connected

/** Less left inset on a wide landscape phone, so the picture keeps the margin. */
internal fun leftHudPadding(screenWidthDp: Int): Dp =
    if (screenWidthDp >= WIDE_PHONE_WIDTH_DP) 2.dp else 12.dp

internal data class MapGlyph(
    val x: Float,
    val y: Float,
    val offMap: Boolean,
    val outX: Float,
    val outY: Float,
)

/**
 * The minimap's one projection, north up. Every mark and the aircraft go through it,
 * so a gap on the map is the same number of meters whatever is drawn there.
 */
internal data class MinimapWindow(
    val centerX: Float,
    val centerZ: Float,
    val sizePx: Float,
    val marginPx: Float,
    val halfMeters: Float = MINIMAP_HALF_METERS,
) {
    /** Pixels per meter. */
    val scale: Float = (sizePx / 2f - marginPx).coerceAtLeast(1f) / halfMeters.coerceAtLeast(1f)

    fun x(worldX: Float): Float = sizePx / 2f + (worldX - centerX) * scale

    fun y(worldZ: Float): Float = sizePx / 2f - (worldZ - centerZ) * scale
}

internal data class MinimapLayout(
    val window: MinimapWindow,
    val aircraft: MapGlyph,
    val pad: MapGlyph,
    val yawDeg: Float,
)

/**
 * A mark past the window sits on the inner edge, and [MapGlyph.outX]/[MapGlyph.outY]
 * point toward where it really is.
 */
internal fun minimapPoint(worldX: Float, worldZ: Float, window: MinimapWindow): MapGlyph {
    val rawX = window.x(worldX)
    val rawY = window.y(worldZ)
    val minC = window.marginPx
    val maxC = window.sizePx - window.marginPx
    val vx = rawX - window.sizePx / 2f
    val vy = rawY - window.sizePx / 2f
    val len = hypot(vx, vy)
    return MapGlyph(
        x = rawX.coerceIn(minC, maxC),
        y = rawY.coerceIn(minC, maxC),
        offMap = rawX < minC || rawX > maxC || rawY < minC || rawY > maxC,
        outX = if (len < 1f) 0f else vx / len,
        outY = if (len < 1f) 0f else vy / len,
    )
}

/** The aircraft's arrow around its own mark. The tip leads, clockwise from north as yaw grows. */
internal data class HeadingArrow(val tip: Offset, val left: Offset, val right: Offset)

internal fun headingArrow(x: Float, y: Float, yawDeg: Float): HeadingArrow {
    val yaw = yawDeg * (PI.toFloat() / 180f)
    val s = sin(yaw)
    val c = cos(yaw)
    fun at(forward: Float, side: Float) = Offset(x + s * forward + c * side, y - c * forward + s * side)
    return HeadingArrow(tip = at(5f, 0f), left = at(-4f, -3.5f), right = at(-4f, 3.5f))
}

internal data class MapOrigin(val x: Float, val y: Float)

/** The square window sits in the middle when the minimap canvas is not square. */
internal fun minimapOrigin(width: Float, height: Float): MapOrigin {
    val side = min(width, height)
    return MapOrigin((width - side) / 2f, (height - side) / 2f)
}

/**
 * A short arrow on the minimap edge. The tip points along [outX]/[outY],
 * toward where a clamped mark really is, and every vertex stays inside the canvas.
 */
internal data class MapEdgeArrow(
    val tipX: Float,
    val tipY: Float,
    val leftX: Float,
    val leftY: Float,
    val rightX: Float,
    val rightY: Float,
) {
    fun inside(width: Float, height: Float): Boolean =
        listOf(tipX to tipY, leftX to leftY, rightX to rightY).all { (px, py) ->
            px >= -0.01f && py >= -0.01f && px <= width + 0.01f && py <= height + 0.01f
        }
}

internal fun mapEdgeArrow(
    x: Float,
    y: Float,
    outX: Float,
    outY: Float,
    width: Float,
    height: Float,
    length: Float = 6.5f,
    wing: Float = 2.5f,
    inset: Float = 1.5f,
): MapEdgeArrow {
    val span = hypot(outX, outY).coerceAtLeast(1e-4f)
    val ux = outX / span
    val uy = outY / span
    val room = outwardRoom(x, y, ux, uy, width, height, inset).coerceAtLeast(0f)
    val reach = min(length, room)
    val tipX = x + ux * reach
    val tipY = y + uy * reach
    val px = -uy
    val py = ux
    var usedWing = wing
    repeat(8) {
        val tailX = tipX - ux * reach
        val tailY = tipY - uy * reach
        val leftX = tailX + px * usedWing
        val leftY = tailY + py * usedWing
        val rightX = tailX - px * usedWing
        val rightY = tailY - py * usedWing
        val arrow = MapEdgeArrow(tipX, tipY, leftX, leftY, rightX, rightY)
        if (arrow.inside(width, height)) return arrow
        usedWing *= 0.6f
    }
    return MapEdgeArrow(tipX, tipY, tipX, tipY, tipX, tipY)
}

private fun outwardRoom(
    x: Float,
    y: Float,
    ux: Float,
    uy: Float,
    width: Float,
    height: Float,
    inset: Float,
): Float {
    val roomX = when {
        ux > 1e-4f -> (width - inset - x) / ux
        ux < -1e-4f -> (x - inset) / -ux
        else -> Float.POSITIVE_INFINITY
    }
    val roomY = when {
        uy > 1e-4f -> (height - inset - y) / uy
        uy < -1e-4f -> (y - inset) / -uy
        else -> Float.POSITIVE_INFINITY
    }
    return min(roomX, roomY)
}

/** The window stays on the midpoint, so a long flight pins both marks to opposite edges. */
internal fun minimapLayout(
    aircraftX: Float,
    aircraftZ: Float,
    yawDeg: Float,
    homeX: Float,
    homeZ: Float,
    sizePx: Float,
    marginPx: Float,
    halfMeters: Float = MINIMAP_HALF_METERS,
): MinimapLayout {
    val window = MinimapWindow(
        centerX = (aircraftX + homeX) / 2f,
        centerZ = (aircraftZ + homeZ) / 2f,
        sizePx = sizePx,
        marginPx = marginPx,
        halfMeters = halfMeters,
    )
    return MinimapLayout(
        window = window,
        aircraft = minimapPoint(aircraftX, aircraftZ, window),
        pad = minimapPoint(homeX, homeZ, window),
        yawDeg = yawDeg,
    )
}

@Composable
private fun DisconnectDialog(onDisconnect: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Disconnect") },
        text = { Text("Stop reading the remote?") },
        confirmButton = { Button(onClick = onDisconnect) { Text("Disconnect") } },
        dismissButton = { Button(onClick = onCancel) { Text("Cancel") } },
    )
}

@Composable
private fun ChangelogDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(APP_VERSION) },
        text = {
            Column {
                ScreenChangelog.forEach { line ->
                    Text(line, modifier = Modifier.padding(bottom = 8.dp))
                }
            }
        },
        confirmButton = { Button(onClick = onClose) { Text("Close") } },
    )
}

internal fun statusCue(phase: LinkPhase, pace: Pace): String? = when (phase) {
    LinkPhase.Connected -> when (pace) {
        Pace.LIVE -> "Live"
        Pace.SLOW -> "Slow"
        Pace.SILENT -> "Silent"
    }
    else -> null
}

private fun statusPillColor(phase: LinkPhase, pace: Pace): Color = when {
    phase is LinkPhase.Connected && pace == Pace.LIVE -> Color(0xFF128A45)
    phase is LinkPhase.Connected && pace == Pace.SLOW -> Color(0xFFC47D00)
    else -> Color(0xFFE10600)
}

@Composable
private fun StickPad(
    remoteDriving: Boolean,
    padSize: StickSize,
    horizontal: Float,
    vertical: Float,
    onChange: (Float, Float) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier,
) {
    val enabled = !remoteDriving
    Box(
        modifier
            .alpha(stickPadAlpha(remoteDriving))
            .size(stickPadSize(remoteDriving, padSize))
            .background(Color(0x66101418), CircleShape)
            .border(2.dp, Color.White, CircleShape)
            .then(
                if (!enabled) {
                    Modifier
                } else {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            fun report(x: Float, y: Float) {
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val radius = min(size.width, size.height) / 2f
                                var dx = (x - cx) / radius
                                var dy = (cy - y) / radius
                                val mag = hypot(dx, dy)
                                if (mag > 1f) {
                                    dx /= mag
                                    dy /= mag
                                }
                                onChange(dx, dy)
                            }
                            report(down.position.x, down.position.y)
                            drag(down.id) { change ->
                                val next = change.position
                                report(next.x, next.y)
                                if (change.positionChange() != Offset.Zero) change.consume()
                            }
                            onRelease()
                        }
                    }
                },
            ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val inset = if (remoteDriving) 12.dp.toPx() else 20.dp.toPx()
            val travel = min(size.width, size.height) / 2f - inset
            val knob = Offset(cx + horizontal * travel, cy - vertical * travel)
            drawLine(Color.White.copy(alpha = 0.7f), Offset(cx, cy), knob, strokeWidth = 4f)
            drawCircle(Color.White, radius = if (remoteDriving) 11.dp.toPx() else 18.dp.toPx(), center = knob)
        }
    }
}

@Composable
private fun SettingsSidebar(
    model: YardViewModel,
    world: BuiltWorld,
    onConnect: () -> Unit,
    onAskDisconnect: () -> Unit,
    onChangelog: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxHeight()) {
    Box(
        Modifier
            .width(sidebarWidth(maxWidth))
            .fillMaxHeight()
            .background(Color(0xF7161618)),
    ) {
    Box(Modifier.matchParentSize().clickable { })
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackArrow(
                Modifier
                    .clickable(onClickLabel = "Back", onClick = onClose)
                    .padding(end = 8.dp, top = 4.dp, bottom = 4.dp),
            )
            Text(
                if (model.stage == Stage.PARKED) "Settings" else "Paused",
                color = Color.White,
                fontWeight = FontWeight.Bold,
            )
        }
        if (model.stage != Stage.PARKED) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                OptionChip("Resume", true, Modifier.weight(1f), onClose)
                OptionChip("Restart", false, Modifier.weight(1f), model::reset)
                OptionChip("End flight", false, Modifier.weight(1f), model::openChoice)
            }
        } else {
            OptionChip("Leave flight", false, Modifier.fillMaxWidth().padding(top = 8.dp), model::openChoice)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            if (model.controller.pad == null) ConnectButton(model.phase, onConnect, onAskDisconnect, Modifier)
            OptionChip("Controller setup and test", false, Modifier.weight(1f), model::openController)
        }
        // A lesson belongs to its map, and so does today's challenge.
        if (!model.setsItsOwnScene) {
            SideHeading("Map")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                for (map in FlightMap.entries) {
                    OptionChip(map.label, model.map == map, Modifier.weight(1f)) { model.selectMap(map) }
                }
            }
        }
        Text(world.note, color = Color(0xFFC5D0D8), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        FlightSettings(model)
        ProgressSettings(model)
    }
        Text(
            APP_VERSION,
            color = Muted,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .clickable(onClickLabel = "What changed", onClick = onChangelog)
                .padding(top = 8.dp, bottom = 4.dp),
        )
    }
    }
    }
}

@Composable
internal fun ConnectButton(phase: LinkPhase, onConnect: () -> Unit, onAskDisconnect: () -> Unit, modifier: Modifier) {
    Button(
        onClick = { if (connectPressAsksBeforeDisconnect(phase)) onAskDisconnect() else onConnect() },
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(containerColor = connectColor(phase), contentColor = Color.White),
    ) { Text(connectLabel(phase)) }
}

@Composable
internal fun BackArrow(modifier: Modifier = Modifier) {
    Canvas(modifier.size(22.dp)) {
        val stroke = 2.dp.toPx()
        val midY = size.height * 0.5f
        val tipX = size.width * 0.18f
        val tailX = size.width * 0.84f
        val neckX = size.width * 0.46f
        drawLine(Color.White, Offset(tipX, midY), Offset(tailX, midY), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(Color.White, Offset(tipX, midY), Offset(neckX, size.height * 0.18f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(Color.White, Offset(tipX, midY), Offset(neckX, size.height * 0.82f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
internal fun SideHeading(title: String) {
    Text(
        title.uppercase(),
        color = Color(0xFF9AA4AD),
        fontWeight = FontWeight.SemiBold,
        style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
    )
}

@Composable
internal fun OptionChip(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) Ink else Color.White,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .focusRing(RoundedCornerShape(8.dp))
            .background(if (selected) Color.White else Color(0xFF2A2A2E), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

internal data class CameraPoint(val x: Float, val y: Float, val z: Float)

internal data class HomeArrow(val x: Float, val y: Float, val dirX: Float, val dirY: Float)

/**
 * Yaw and gimbal only. At yaw 0 the camera looks north (+z) and east (+x) is on the right,
 * the same way round as the minimap. The world is left-handed, so right is up cross look.
 * Positive [CameraPoint.z] is in front of the lens. This does not drop points behind the camera.
 */
internal fun cameraPoint(
    worldX: Float,
    worldY: Float,
    worldZ: Float,
    camX: Float,
    camY: Float,
    camZ: Float,
    yawDeg: Float,
    gimbalDeg: Float,
): CameraPoint? {
    val yaw = yawDeg * (PI.toFloat() / 180f)
    val pitch = gimbalDeg * (PI.toFloat() / 180f)
    val lookX = sin(yaw) * cos(pitch)
    val lookY = sin(pitch)
    val lookZ = cos(yaw) * cos(pitch)
    var upX = 0f
    var upY = 1f
    var upZ = 0f
    if (abs(lookY) > 0.95f) {
        upX = sin(yaw)
        upY = 0f
        upZ = cos(yaw)
    }
    val rx = upY * lookZ - upZ * lookY
    val ry = upZ * lookX - upX * lookZ
    val rz = upX * lookY - upY * lookX
    val rlen = hypot(rx, hypot(ry, rz))
    if (rlen < 1e-4f) return null
    val rightX = rx / rlen
    val rightY = ry / rlen
    val rightZ = rz / rlen
    val camUpX = lookY * rightZ - lookZ * rightY
    val camUpY = lookZ * rightX - lookX * rightZ
    val camUpZ = lookX * rightY - lookY * rightX
    val dx = worldX - camX
    val dy = worldY - camY
    val dz = worldZ - camZ
    return CameraPoint(
        x = dx * rightX + dy * rightY + dz * rightZ,
        y = dx * camUpX + dy * camUpY + dz * camUpZ,
        z = dx * lookX + dy * lookY + dz * lookZ,
    )
}

/**
 * A screen-edge arrow toward the pad, or null when the pad already projects inside the view.
 * Behind the camera, the arrow sits on a side edge near the horizon.
 */
internal fun homeArrow(
    cam: CameraPoint,
    viewWidth: Float,
    viewHeight: Float,
    fovHRadians: Double,
    marginPx: Float = 36f,
): HomeArrow? {
    if (viewWidth <= marginPx * 2f || viewHeight <= marginPx * 2f) return null
    val focal = (viewWidth / 2f) / tan(fovHRadians / 2.0).toFloat()
    val rawX: Float
    val rawY: Float
    if (cam.z >= 0.2f) {
        rawX = viewWidth / 2f + cam.x / cam.z * focal
        rawY = viewHeight / 2f - cam.y / cam.z * focal
        if (rawX in marginPx..(viewWidth - marginPx) && rawY in marginPx..(viewHeight - marginPx)) {
            return null
        }
    } else if (cam.z >= 0f) {
        rawX = viewWidth / 2f + cam.x * focal
        rawY = viewHeight / 2f - cam.y * focal
        if (rawX in marginPx..(viewWidth - marginPx) && rawY in marginPx..(viewHeight - marginPx)) {
            return null
        }
    } else {
        val side = when {
            cam.x > 0.35f -> 1f
            cam.x < -0.35f -> -1f
            else -> -1f
        }
        rawX = viewWidth / 2f + side * viewWidth
        rawY = viewHeight / 2f
    }
    var dx = rawX - viewWidth / 2f
    var dy = rawY - viewHeight / 2f
    if (hypot(dx, dy) < 1f) {
        dx = 1f
        dy = 0f
    }
    val halfW = viewWidth / 2f - marginPx
    val halfH = viewHeight / 2f - marginPx
    val scale = min(halfW / abs(dx), halfH / abs(dy))
    return HomeArrow(
        x = viewWidth / 2f + dx * scale,
        y = viewHeight / 2f + dy * scale,
        dirX = dx,
        dirY = dy,
    )
}

internal fun DrawScope.drawHomeArrow(arrow: HomeArrow, color: Color = Color.White) {
    val len = hypot(arrow.dirX, arrow.dirY).coerceAtLeast(1f)
    val ux = arrow.dirX / len
    val uy = arrow.dirY / len
    val px = -uy
    val py = ux
    val baseX = arrow.x - ux * 22f
    val baseY = arrow.y - uy * 22f
    val path = Path().apply {
        moveTo(arrow.x, arrow.y)
        lineTo(baseX + px * 9f, baseY + py * 9f)
        lineTo(baseX - px * 9f, baseY - py * 9f)
        close()
    }
    drawPath(path, color)
    drawPath(path, Ink.copy(alpha = 0.55f), style = Stroke(width = 2f))
}
