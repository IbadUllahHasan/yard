package yard.drone.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import yard.drone.app.input.ControllerDesk
import yard.drone.app.input.KnownPads
import yard.drone.app.input.Learning
import yard.drone.app.input.Pace
import yard.drone.app.input.PadJob
import yard.drone.app.input.Standing
import yard.drone.app.input.Tally
import yard.drone.app.input.buttonName
import yard.drone.app.input.controllerReport
import yard.drone.app.protocol.Axes
import yard.drone.app.usb.LinkPhase

/** On the left the controller shows that it works. On the right the pilot says what its buttons do. */
@Composable
internal fun ControllerScreen(model: YardViewModel) {
    val desk = model.controller
    val context = LocalContext.current
    val taps = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF101418))
            .clickable(taps, indication = null) { }
            .padding(start = 40.dp, end = 24.dp, top = 14.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BackArrow(Modifier.clickable(onClickLabel = "Back", onClick = model::closeController).padding(end = 10.dp))
                Text("Test my controller", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
            }
            Text(controllerName(desk), color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(controllerAdvice(desk), color = Quiet, style = MaterialTheme.typography.bodySmall)
            if (desk.pad == null && !model.remoteDriving) Text(cableAdvice(desk, model.phase), color = Color.White, style = MaterialTheme.typography.bodySmall)
            if (desk.pad == null && desk.remote == null) {
                WhiteButton("Share the report", { context.share(model) })
                return@Column
            }
            val now = if (model.remoteDriving) model.liveRemote else desk.axes
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                StickPicture(now.leftX, now.leftY)
                StickPicture(now.rightX, now.rightY)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    for (pair in desk.tally.directions.chunked(2)) {
                        Text(
                            pair.joinToString("   ") { (name, reach) -> (if (reach >= Tally.FULL) "✓ " else "○ ") + name },
                            color = if (pair.all { it.second >= Tally.FULL }) StarGold else Color.White,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            Text(
                "Camera tilt: ${tiltWord(now)}      Pressed: " +
                    desk.tally.pressed.joinToString(", ") { buttonName(it, KnownPads.isPlayStation(desk.pad)) }.ifEmpty { "nothing yet" },
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
            )
            WhiteButton(if (desk.tally.sticksWork) "It works. Share the report" else "Share the report", { context.share(model) })
            Text(
                "The report says which controller and phone you have, and what worked. It says nothing about you.",
                color = Quiet,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
            SideHeading("Sticks")
            val learning = desk.learning
            when {
                learning is Learning.Stick -> Waiting("${learning.stick.push}.", desk::stopLearning)
                desk.pad == null -> Text("A DJI remote needs no setup for its sticks.", color = Quiet, style = MaterialTheme.typography.bodySmall)
                else -> OptionChip("Choose which stick does what", false, Modifier.fillMaxWidth(), desk::learnSticks)
            }
            SideHeading("Buttons")
            Text(
                if (desk.pad == null) "Fn opens the settings and the camera button starts again. The other buttons can do these:"
                else "Tap a line, then press the button for it.",
                color = Quiet,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            for (job in PadJob.entries) {
                if (desk.pad == null && (job == PadJob.TILT_UP || job == PadJob.TILT_DOWN)) continue
                val waits = learning == Learning.Button(job)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                        .focusRing(RoundedCornerShape(8.dp))
                        .background(if (waits) Color.White else Color(0xFF2A2A2E), RoundedCornerShape(8.dp))
                        .clickable { desk.learnButton(job) }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val ink = if (waits) Ink else Color.White
                    Text(job.label, color = ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(
                        if (waits) "Press a button" else desk.buttonOf(job) ?: "None",
                        color = if (waits) Ink else if (desk.buttonOf(job) == null) Muted else StarGold,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (desk.isChanged) OptionChip("Back to the standard setup", false, Modifier.fillMaxWidth().padding(top = 6.dp), desk::forget)
        }
    }
}

@Composable
private fun Waiting(text: String, onStop: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(8.dp)).clickable(onClick = onStop).padding(10.dp)) {
        Text(text, color = Ink, fontWeight = FontWeight.Bold)
        Text("Then let it go. Tap here to stop.", color = Ink, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun StickPicture(x: Float, y: Float) {
    Canvas(Modifier.size(86.dp)) {
        val line = 2.dp.toPx()
        val reach = size.width / 2f - line
        drawCircle(Color(0xFF2A2A2E))
        drawCircle(Color.White, reach, style = Stroke(line))
        val knob = 11.dp.toPx()
        drawCircle(Color.White, knob, center + Offset(x * (reach - knob), -y * (reach - knob)))
    }
}

private fun tiltWord(now: Axes): String = if (now.wheel > 0.1f) "up" else if (now.wheel < -0.1f) "down" else "still"

internal fun controllerName(desk: ControllerDesk): String = desk.remote?.name ?: desk.pad?.name ?: "No controller yet"

/** Whether somebody has flown with it. Nothing here may promise more than people have seen. */
internal fun controllerAdvice(desk: ControllerDesk): String {
    val pad = desk.pad
    return when {
        desk.remote != null -> "An RC-N1 has flown Yard. The RC-N2 and RC-N3 should work, but nobody has tried them yet. Push both sticks all the way round."
        pad == null -> "Connect a gamepad with Bluetooth in your phone's settings, or with a cable. For a DJI remote, switch it on and plug a cable from its bottom port into your phone."
        KnownPads.standing(pad.vendor) == Standing.LIKELY -> "Should work. Push both sticks all the way round, and press each button once."
        else -> "Not tried yet. Push both sticks all the way round. If a direction is wrong, choose the sticks on the right."
    }
}

/** Says how far the DJI remote got, and what helps from there. */
internal fun cableAdvice(desk: ControllerDesk, phase: LinkPhase): String = when {
    desk.cable.isEmpty() ->
        "Is a remote plugged in now? Then your phone can't see it. Turn the cable around, or try another one, because some only charge. " +
            "A USB-C OTG adapter on the phone's side can help too. If your phone shows a notification about USB, open it and let the phone control the USB."
    phase == LinkPhase.NoDevice || phase is LinkPhase.Failed ->
        "Your phone sees the cable, but the sticks don't answer yet. Close DJI Fly and other flying apps, switch the remote off and on, and plug it in again."
    else -> statusWord(phase, Pace.SILENT)
}

private fun Context.share(model: YardViewModel) {
    val text = controllerReport(model.controller, APP_VERSION, "${Build.MANUFACTURER} ${Build.MODEL}", Build.VERSION.RELEASE)
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, "Yard controller test")
        .putExtra(Intent.EXTRA_TEXT, text)
    try {
        startActivity(Intent.createChooser(send, "Share the report"))
    } catch (_: ActivityNotFoundException) {
        // A phone without any app to share with.
    }
}

private val Quiet = Color(0xFFC5D0D8)
