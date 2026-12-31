package yard.drone.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import yard.drone.app.sim.Activity
import yard.drone.app.sim.AutoShot
import kotlin.math.roundToInt

private val FilmRed = Color(0xFFFF3B30)
private val Shade = Color(0x66101418)

/** Photo or video, automatic shots, zoom and the shutter, above the right stick. */
@Composable
internal fun CameraButtons(model: YardViewModel, modifier: Modifier) {
    val context = LocalContext.current
    Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (model.filming) {
            Text(
                "● ${clock(model.filmSeconds)}",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.background(FilmRed, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 4.dp),
            )
        } else {
            Row(Modifier.background(Shade, RoundedCornerShape(14.dp))) {
                for (kind in Capture.entries) {
                    val chosen = kind == model.capture
                    Text(
                        kind.label,
                        color = if (chosen) Ink else Color.White,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .background(if (chosen) Color.White else Color.Transparent, RoundedCornerShape(14.dp))
                            .clickable { model.selectCapture(kind) }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (model.activity == Activity.FREE) {
                RoundChip("Auto", "Automatic shots", on = model.shotMenu || model.autoShot != null, enabled = model.canShoot, model::toggleShotMenu)
            }
            RoundChip("${model.zoomTo.roundToInt()}×", "Zoom", on = model.zoomTo > 1f, enabled = true, model::nextZoom)
            Shutter(model)
        }
        model.captured?.let { last ->
            Text(
                last.text,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .background(Panel, RoundedCornerShape(6.dp))
                    .clickable(enabled = last.uri != null) { last.uri?.let { context.showInGallery(it, last.film) } }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun Shutter(model: YardViewModel) {
    val what = if (model.filming) "Stop the video" else if (model.capture == Capture.PHOTO) "Take a photo" else "Start a video"
    Canvas(
        Modifier
            .size(46.dp)
            .background(Shade, CircleShape)
            .clickable(onClickLabel = what, role = Role.Button, onClick = model::pressShutter),
    ) {
        val line = 2.5.dp.toPx()
        drawCircle(Color.White, size.width / 2f - line / 2f, style = Stroke(line))
        if (model.filming) {
            val side = size.width * 0.36f
            drawRoundRect(FilmRed, Offset((size.width - side) / 2f, (size.height - side) / 2f), Size(side, side), CornerRadius(3.dp.toPx()))
        } else {
            drawCircle(if (model.capture == Capture.PHOTO) Color.White else FilmRed, size.width / 2f - 2.2f * line)
        }
    }
}

@Composable
private fun RoundChip(label: String, action: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(38.dp)
            .background(if (on) Color.White else Shade, CircleShape)
            .border(1.5.dp, Color.White.copy(alpha = if (enabled || on) 1f else 0.4f), CircleShape)
            .clickable(enabled = enabled, onClickLabel = action, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = (if (on) Ink else Color.White).copy(alpha = if (enabled || on) 1f else 0.4f),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

/** The automatic shots to pick from, or how the one that is flying gets on. */
@Composable
internal fun ShotBar(model: YardViewModel, modifier: Modifier) {
    val flying = model.autoShot
    if (flying == null && !(model.shotMenu && model.canShoot)) return
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.background(Panel, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (flying != null) {
                Text("${flying.label}   ${model.shotSeconds} s", color = Color.White, fontWeight = FontWeight.Bold)
                Text("Move a stick to stop", color = Color(0xFFC5D0D8), style = MaterialTheme.typography.bodySmall)
            } else {
                Text(
                    "Put what you want to film in the middle, then pick a shot.",
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (shot in AutoShot.entries) {
                        Text(
                            shot.label,
                            color = Ink,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .background(Color.White, RoundedCornerShape(8.dp))
                                .clickable { model.startShot(shot) }
                                .padding(horizontal = 9.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
    }
}
