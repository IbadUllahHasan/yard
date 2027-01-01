package yard.drone.app.ui

import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.io.File
import android.app.Activity as AndroidActivity

/**
 * Counts how often the 3D picture was started without ever showing up. A graphics driver that fails takes
 * the whole app with it, and nothing in the app can catch that. So the count is saved before the start, and
 * cleared once the picture runs. After one failure Yard tries the lightest picture, and after two none.
 */
internal class PictureStarts(private val prefs: SharedPreferences) {
    val failed: Int get() = prefs.getInt(KEY, 0)
    val gentle: Boolean get() = failed == 1
    val off: Boolean get() = failed >= 2

    /** Has to be on the disk before the driver gets its turn. */
    fun begin() {
        prefs.edit().putInt(KEY, failed + 1).commit()
    }

    fun worked() = prefs.edit().putInt(KEY, 0).apply()

    companion object {
        private const val KEY = "starts_without_picture"
        fun of(context: Context) = PictureStarts(context.getSharedPreferences("picture", Context.MODE_PRIVATE))
    }
}

/** Why Yard closed by itself the last time. It stays on the phone unless the pilot shares it. */
internal object CrashNote {
    private var listening = false

    private fun file(context: Context) = File(context.filesDir, "last-crash.txt")

    fun listen(context: Context) {
        if (listening) return
        listening = true
        val app = context.applicationContext
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Whatever goes wrong here must not hide the crash itself.
            runCatching { file(app).writeText(error.stackTraceToString().take(MOST_LETTERS)) }
            before?.uncaughtException(thread, error)
        }
    }

    /** The reason, once. After a failed graphics driver there is only what Android noted. */
    fun take(context: Context, pictureFailed: Boolean): String? {
        val saved = runCatching { file(context).takeIf { it.exists() }?.readText().also { file(context).delete() } }.getOrNull()
        return saved ?: if (pictureFailed) "The 3D picture did not start.\n" + androidsWord(context) else null
    }

    private fun androidsWord(context: Context): String {
        if (Build.VERSION.SDK_INT < 30) return ""
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val last = runCatching { manager?.getHistoricalProcessExitReasons(null, 0, 1)?.firstOrNull() }.getOrNull() ?: return ""
        return "Android: reason ${last.reason}, status ${last.status}, ${last.description ?: "no words"}"
    }

    // The first lines say what happened, and a message has to fit into other apps.
    private const val MOST_LETTERS = 6000
}

@Composable
internal fun ClosedLastTime(reason: String, pictureOff: Boolean, onAgain: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    Dialog(onClose) {
        Column(
            Modifier.widthIn(max = 460.dp).background(Color(0xFF16191D), RoundedCornerShape(16.dp)).padding(20.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                if (pictureOff) "The 3D picture stops Yard on this phone" else "Yard closed by itself last time",
                color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium,
            )
            Text(
                (if (pictureOff) "So Yard started without it. " else "") +
                    "Please share the reason, so that it can be fixed. It names your phone and what went wrong, and nothing about you.",
                color = Color(0xFFE4EAEF), style = MaterialTheme.typography.bodyMedium,
            )
            Text(reason.lineSequence().first().take(200), color = Muted, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OptionChip("Share the reason", true, Modifier.weight(1f)) {
                    context.shareText("Yard closed", "Share the reason", "Yard $APP_VERSION on ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n$reason")
                }
                if (pictureOff) OptionChip("Try 3D again", false, Modifier.weight(1f)) {
                    onAgain()
                    (context as? AndroidActivity)?.recreate()
                }
                OptionChip("Close", false, Modifier.weight(1f), onClose)
            }
        }
    }
}

internal fun Context.shareText(subject: String, title: String, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, text)
    try {
        startActivity(Intent.createChooser(send, title))
    } catch (_: ActivityNotFoundException) {
        // A phone without any app to share with.
    }
}
