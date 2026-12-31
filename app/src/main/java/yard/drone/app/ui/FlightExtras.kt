package yard.drone.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import yard.drone.app.physics.Battery
import yard.drone.app.sim.Activity
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.ChallengeResult
import yard.drone.app.sim.Finesse
import yard.drone.app.sim.FlightSummary
import yard.drone.app.sim.LessonResult
import yard.drone.app.sim.LandingRun
import yard.drone.app.sim.Spot
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.tan

private val LowRed = Color(0xFFFF5B5B)

/** The battery in the top bar. It turns red when it is low. */
@Composable
internal fun BatteryReading(charge: Float) {
    val color = if (charge <= Battery.LOW) LowRed else Color.White
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp, end = 10.dp)) {
        Canvas(Modifier.size(width = 22.dp, height = 11.dp)) {
            val line = 1.5.dp.toPx()
            val body = size.width - 2.5.dp.toPx()
            val corner = CornerRadius(2.dp.toPx())
            drawRoundRect(
                color, Offset(line / 2f, line / 2f), Size(body - line, size.height - line), corner, Stroke(line),
            )
            drawRect(color, Offset(body, size.height * 0.3f), Size(size.width - body, size.height * 0.4f))
            val room = body - 4f * line
            drawRect(color, Offset(2f * line, 2f * line), Size(room * charge, size.height - 4f * line))
        }
        Text(
            percent(charge),
            color = color,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(start = 5.dp),
        )
    }
}

internal fun percent(share: Float): String = "${(share * 100f).roundToInt()}%"

/** Where a finger on the slider points the camera: the horizon at the top, straight down at the bottom. */
internal fun tiltAt(y: Float, height: Float, inset: Float): Float {
    val travel = (height - 2f * inset).coerceAtLeast(1f)
    return -90f * ((y - inset) / travel).coerceIn(0f, 1f)
}

/** Tilts the camera, as the remote's wheel does. The knob follows the wheel too. */
@Composable
internal fun TiltSlider(degrees: Float, onTilt: (Float) -> Unit, modifier: Modifier) {
    val tilt by rememberUpdatedState(onTilt)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            Modifier
                .size(width = 44.dp, height = 170.dp)
                .semantics {
                    contentDescription = "Camera tilt"
                    progressBarRangeInfo = ProgressBarRangeInfo(degrees, -90f..0f)
                    setProgress { tilt(it); true }
                }
                .pointerInput(Unit) {
                    val inset = TiltInset.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        tilt(tiltAt(down.position.y, size.height.toFloat(), inset))
                        drag(down.id) { change ->
                            tilt(tiltAt(change.position.y, size.height.toFloat(), inset))
                            change.consume()
                        }
                    }
                },
        ) {
            val inset = TiltInset.toPx()
            val x = size.width / 2f
            val travel = size.height - 2f * inset
            val shade = Color(0x66101418)
            drawLine(shade, Offset(x, inset), Offset(x, inset + travel), 6.dp.toPx())
            drawLine(Color.White, Offset(x, inset), Offset(x, inset + travel), 2.dp.toPx())
            for (mark in 0..2) {
                val y = inset + travel * mark / 2f
                drawLine(Color.White, Offset(x - 5.dp.toPx(), y), Offset(x + 5.dp.toPx(), y), 2.dp.toPx())
            }
            val knob = Offset(x, inset + travel * (degrees / -90f))
            drawCircle(shade, 11.dp.toPx(), knob)
            drawCircle(Color.White, 9.dp.toPx(), knob)
        }
        Text(
            "${degrees.roundToInt()}°",
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private val TiltInset = 14.dp

/** Whatever the pilot has to read or answer now, in the middle of the picture. One thing at a time. */
@Composable
internal fun FlightMessage(model: YardViewModel, modifier: Modifier) {
    val ended = model.summary
    val countdown = model.returnsInSeconds
    val notice = model.notice
    when {
        ended != null -> SummaryCard(ended, model, modifier)
        model.paused -> Unit
        model.stage == Stage.CRASHED -> Unit
        // An answer to a tap, such as Reconnect, comes before the line that waits here anyway.
        model.stage == Stage.PARKED -> Note(notice ?: if (model.activity == Activity.SCHOOL) lessonIntro(model.mission) else startLine(model.activity), modifier)
        model.landsHere -> Note(notice ?: "Landing here. The right stick moves the spot. Left stick up stops it.", modifier)
        model.stage == Stage.LANDING -> Note("Battery almost empty. Landing here. Steer with the right stick.", modifier)
        countdown != null -> Column(
            modifier.background(Panel, RoundedCornerShape(8.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Battery low. Returning home in $countdown s.", color = Color.White, fontWeight = FontWeight.SemiBold)
            WhiteButton("Keep flying", model::keepFlying)
        }
        notice != null -> Note(notice, modifier)
    }
}

@Composable
private fun Note(text: String, modifier: Modifier) {
    Text(
        text,
        color = Color.White,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        modifier = modifier
            .widthIn(max = 320.dp)
            .background(Panel, RoundedCornerShape(8.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

/** Stays up until the pilot picks what comes next, so what ended the flight cannot be missed. */
@Composable
private fun SummaryCard(
    flight: FlightSummary,
    model: YardViewModel,
    modifier: Modifier,
) {
    val units = model.units
    val lesson = flight.lesson
    Column(
        modifier
            .background(Color(0xE6101418), RoundedCornerShape(12.dp))
            .border(2.dp, if (flight.crash == null) LiveGreen else NotConnectedRed, RoundedCornerShape(12.dp))
            .padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            model.dailyResult?.let { "${it.score} points" } ?: summaryTitle(flight, model.pilot),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleLarge,
        )
        if (lesson != null) LessonStars(lesson, model.mission)
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            val points = flight.challenge?.takeIf { it.activity == Activity.LANDING }
            if (points != null) Figure("Points", "${points.value.roundToInt()}")
            val daily = model.dailyResult
            if (daily != null) {
                Figure("Gates", raceClock(daily.seconds))
                Figure("Landing", "${daily.landing}")
            }
            if (daily == null) Figure("Time", if (flight.challenge?.activity == Activity.GATES) raceClock(flight.challenge.value) else clock(flight.seconds))
            Figure("Distance", units.distance(flight.meters))
            Figure("Highest", units.distance(flight.highest))
            Figure("Top speed", units.speed(flight.topSpeed))
            Figure("Battery used", if (flight.batteryUsed < 0.01f) "<1%" else percent(flight.batteryUsed))
        }
        if (lesson == null) Text(model.dailyResult?.let { dailyLine(it) } ?: flight.challenge?.let { bestLine(it) } ?: longestLine(flight), color = Color(0xFFC5D0D8), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val next = if (lesson?.finished == true) model.nextMission() else null
            if (next != null) WhiteButton("Next: ${next.title}", { model.selectMission(next) })
            model.dailyResult?.let { ShareButton(it) }
            val goesOn = model.canKeepFlying
            if (goesOn) WhiteButton(if (model.needsBattery) "New battery, keep flying" else "Keep flying", model::keepGoing)
            if (next == null && model.dailyResult == null && !goesOn) WhiteButton("Start again", model::reset) else DarkButton("Start again", model::reset)
            DarkButton(if (lesson == null) "Change flight" else "All lessons", model::openChoice)
        }
    }
}

@Composable
private fun Figure(name: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(name, color = Muted, maxLines = 1, style = MaterialTheme.typography.bodySmall)
        Text(value, color = Color.White, maxLines = 1, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DarkButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = ticking(onClick),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A2A2E), contentColor = Color.White),
    ) { Text(label, fontWeight = FontWeight.Bold) }
}

/** Three stars and what each was for, or a word on how to finish. */
@Composable
private fun LessonStars(lesson: LessonResult, mission: Mission) {
    if (!lesson.finished) {
        Text("The flight ended before the last step. Give it another go.", color = Color.White)
        return
    }
    if (lesson.graded) {
        Text(stars(lesson.stars), color = StarGold, style = MaterialTheme.typography.headlineMedium)
        Text(starReasons(lesson, mission), color = Color(0xFFC5D0D8), style = MaterialTheme.typography.bodySmall)
    } else {
        Text("You can fly. The lessons are next.", color = Color.White)
    }
    if (lesson.opened.isNotEmpty()) {
        Text("Now open: ${lesson.opened.joinToString()}", color = StarGold, fontWeight = FontWeight.Bold)
    }
}

internal val StarGold = Color(0xFFFFC845)

internal fun starReasons(lesson: LessonResult, mission: Mission): String {
    fun line(got: Boolean, what: String) = (if (got) "★ " else "☆ ") + what
    return listOf(
        line(true, "Finished"),
        line(lesson.inTime, "Under ${clock(mission.par.toFloat())}"),
        line(lesson.fine, if (mission.finesse == Finesse.SMOOTH) "Smooth sticks" else "Landed in the middle"),
    ).joinToString("     ")
}

internal fun lessonIntro(mission: Mission): String =
    listOf("${mission.title}. ${mission.about}", starLine(mission), "Take off to begin.").filter { it.isNotEmpty() }.joinToString("\n")

@Composable
internal fun WhiteButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = ticking(onClick),
        modifier = modifier.focusRing(CircleShape),
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Ink),
    ) { Text(label, fontWeight = FontWeight.Bold) }
}

internal fun summaryTitle(flight: FlightSummary, pilot: String): String = when {
    flight.crash != null -> crashMessage(flight.crash)
    flight.lesson != null -> if (flight.lesson.finished) "${flight.lesson.title}: done" else "${flight.lesson.title}: not finished"
    flight.challenge?.activity == Activity.GATES -> "All gates in ${raceClock(flight.challenge.value)}"
    flight.challenge?.activity == Activity.LANDING -> "${flight.challenge.value.roundToInt()} of ${LandingRun.MOST * 3} points"
    pilot.isEmpty() -> "Landed"
    else -> "Landed. Nice flying, $pilot"
}

internal fun dailyLine(result: DailyResult): String =
    (if (result.isBest) "Your best today" else "Your best today: ${result.best}") + ". " + streakLine(result.streak)

internal fun streakLine(days: Int): String = if (days == 1) "Come back tomorrow for a new one." else "$days days in a row."

internal fun longestLine(flight: FlightSummary): String = when {
    flight.isLongest -> "Your longest flight so far"
    flight.longestSeconds > 0f -> "Longest flight with a landing: ${clock(flight.longestSeconds)}"
    else -> "Land the drone to set a longest flight"
}

internal fun clock(seconds: Float): String {
    val whole = seconds.toInt()
    return "%d:%02d".format(whole / 60, whole % 60)
}

/** To a tenth of a second, for races. */
internal fun raceClock(seconds: Float): String {
    val tenths = (seconds * 10f).toInt()
    return "%d:%02d.%d".format(tenths / 600, tenths / 10 % 60, tenths % 10)
}

internal fun startLine(activity: Activity): String = when (activity) {
    Activity.FREE -> "Tap Take off, or push the left stick up."
    Activity.GATES -> "Fly through the orange gates in order. The clock starts when you take off."
    Activity.LANDING -> "Land on the orange targets, as close to the middle as you can. Take off to begin."
    Activity.DAILY -> "Fly through the gates in order, then land on the pad. The clock starts when you take off."
    Activity.SCHOOL -> "Take off to begin."
}

internal fun bestLine(result: ChallengeResult): String {
    val best = if (result.activity == Activity.GATES) raceClock(result.best) else "${result.best.roundToInt()} points"
    return if (result.isBest) "Your best on this map so far" else "Your best on this map: $best"
}

/** The gate or target to fly to next. Null in a free flight and after the last one. */
internal fun YardViewModel.goal(): Spot? =
    if (activity == Activity.SCHOOL) mission.steps.getOrNull(nextGoal)?.mark else goals().getOrNull(nextGoal)

/** Everything to fly to, in order. A lesson shows only its next mark. */
internal fun YardViewModel.goals(): List<Spot> = when (activity) {
    Activity.FREE, Activity.SCHOOL -> emptyList()
    Activity.GATES -> course.gates.map { it.at }
    Activity.LANDING -> course.targets
    Activity.DAILY -> course.stops
}

/** How the race or the landing run is going. */
@Composable
internal fun ChallengeReading(model: YardViewModel, modifier: Modifier) {
    if (model.activity == Activity.FREE || model.summary != null) return
    if (model.activity == Activity.SCHOOL) return StepCard(model, modifier)
    val course = model.course
    val race = model.activity == Activity.GATES || model.activity == Activity.DAILY && model.nextGoal < course.gates.size
    val count = if (race) course.gates.size else course.targets.size
    val number = (model.nextGoal + 1).coerceAtMost(count)
    Row(
        modifier.background(Panel, RoundedCornerShape(6.dp)).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            when {
                race -> "Gate $number of $count   ${raceClock(model.raceSeconds)}"
                model.activity == Activity.DAILY -> "Land on the pad   ${raceClock(model.raceSeconds)}"
                else -> "Target $number of $count   ${model.landingPoints} points"
            },
            color = Color.White,
            fontWeight = FontWeight.Bold,
        )
        val split = model.split
        if (split != null) Text(splitLine(split), color = if (split <= 0f) LiveGreen else GoalOrange, fontWeight = FontWeight.Bold)
    }
}

/** How far ahead of the best race, or behind it. */
internal fun splitLine(split: Float): String = (if (split <= 0f) "−%.1f s" else "+%.1f s").format(abs(split))

/** Which step this is, and how the stars are doing. */
internal fun stepLine(mission: Mission, step: Int, seconds: Float, jolts: Int): String {
    val parts = arrayListOf("Step ${step + 1} of ${mission.steps.size}")
    if (mission.graded) parts += "${clock(seconds)} of ${clock(mission.par.toFloat())}"
    if (mission.graded && mission.finesse == Finesse.SMOOTH) parts += "$jolts sudden ${if (jolts == 1) "move" else "moves"}"
    return parts.joinToString("   ")
}

/** What to do now, in the flight school. */
@Composable
private fun StepCard(model: YardViewModel, modifier: Modifier) {
    val step = model.mission.steps.getOrNull(model.nextGoal) ?: return
    if (model.stage == Stage.PARKED || model.stage == Stage.CRASHED) return
    Column(
        modifier.widthIn(max = 330.dp).background(Panel, RoundedCornerShape(8.dp)).padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stepLine(model.mission, model.nextGoal, model.raceSeconds, model.jolts),
            color = Color(0xFFC5D0D8),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(step.text, color = Color.White, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        model.lessonHint?.let { Text(it, color = GoalOrange, fontWeight = FontWeight.Bold) }
    }
}

/** A mark over the next gate or target, or an arrow at the edge when it is out of the picture. */
internal fun DrawScope.drawGoal(goal: Spot, eye: AircraftState, fov: Double) {
    val seen = cameraPoint(goal.x, goal.y, goal.z, eye.x, eye.y, eye.z, eye.yawDeg, eye.gimbalDeg) ?: return
    val arrow = homeArrow(seen, size.width, size.height, fov)
    if (arrow != null) {
        drawHomeArrow(arrow, GoalOrange)
        return
    }
    val focal = size.width / 2f / tan(fov / 2.0).toFloat()
    val depth = max(seen.z, 0.2f)
    // Close by, the gate itself is plain to see.
    if (depth < 8f) return
    val x = size.width / 2f + seen.x / depth * focal
    val y = size.height / 2f - (seen.y + 3.4f) / depth * focal
    val half = 7.dp.toPx()
    val mark = Path().apply {
        moveTo(x, y)
        lineTo(x - half, y - 1.4f * half)
        lineTo(x + half, y - 1.4f * half)
        close()
    }
    drawPath(mark, GoalOrange)
    drawPath(mark, Ink.copy(alpha = 0.55f), style = Stroke(2f))
}

/** The picture from the drone breaks up, and only the readouts are left. */
internal fun DrawScope.drawNoSignal(seconds: Float) {
    drawRect(Color(0xE0181C20))
    // A new set of gray lines ten times a second.
    val random = kotlin.random.Random((seconds * 10f).toInt())
    repeat(60) {
        val y = random.nextFloat() * size.height
        drawRect(
            Color.White.copy(alpha = 0.03f + 0.09f * random.nextFloat()),
            topLeft = Offset(random.nextFloat() * size.width * 0.6f, y),
            size = Size(size.width * (0.2f + random.nextFloat()), 1.dp.toPx() * (1f + 3f * random.nextFloat())),
        )
    }
}
