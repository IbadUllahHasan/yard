package yard.drone.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import yard.drone.app.sim.Activity

/**
 * Stars and best results as a small text file, one per line, that a pilot can keep anywhere.
 * What is loaded is added to what the phone already has, and the better of the two stays.
 */
internal object Progress {
    private const val TITLE = "Yard progress 1"
    const val LONGEST = "longest_seconds"

    /** Nothing Yard writes comes near this many characters. */
    const val MOST_CHARS = 20_000

    fun starKey(mission: Mission) = "stars_${mission.name}"
    fun doneKey(mission: Mission) = "done_${mission.name}"
    fun bestKey(activity: Activity, map: FlightMap) = "best_${activity.name}_${map.name}"

    fun write(saved: Map<String, *>): String {
        val lines = rules.keys.sorted().mapNotNull { key -> saved[key]?.let { "$key=$it" } }
        return (listOf(TITLE) + lines).joinToString("\n", postfix = "\n")
    }

    /** The values worth keeping, or null when this is not a progress file. */
    fun merge(text: String, saved: Map<String, *>): Map<String, Any>? {
        val lines = text.take(MOST_CHARS).lines().map { it.trim() }
        if (lines.first() != TITLE) return null
        return lines.drop(1).mapNotNull { line ->
            val key = line.substringBefore('=')
            val value = rules[key]?.invoke(line.substringAfter('=', ""), saved[key]) ?: return@mapNotNull null
            key to value
        }.toMap()
    }

    /** For each key, what to store given the text from the file and the value now, or null to leave it. */
    private val rules: Map<String, (String, Any?) -> Any?> = buildMap {
        for (mission in Mission.entries) {
            put(starKey(mission)) { text, now -> text.toIntOrNull()?.takeIf { it in 1..3 && it > (now as? Int ?: 0) } }
            put(doneKey(mission)) { text, _ -> true.takeIf { text == "true" } }
        }
        val real = { text: String -> text.toFloatOrNull()?.takeIf { it.isFinite() && it > 0f && it < 100_000f } }
        put(LONGEST) { text, now -> real(text)?.takeIf { it > (now as? Float ?: 0f) } }
        for (map in FlightMap.entries) {
            put(bestKey(Activity.GATES, map)) { text, now -> real(text)?.takeIf { it < (now as? Float ?: Float.MAX_VALUE) } }
            put(bestKey(Activity.LANDING, map)) { text, now -> real(text)?.takeIf { it > (now as? Float ?: 0f) } }
        }
    }
}

/** Two buttons that open Android's own file screens, so Yard itself needs no permission. */
@Composable
internal fun ProgressSettings(model: YardViewModel) {
    val files = LocalContext.current.contentResolver
    var said by remember { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { place ->
        if (place == null) return@rememberLauncherForActivityResult
        val written = runCatching { files.openOutputStream(place, "wt")!!.use { it.write(model.progress().toByteArray()) } }.isSuccess
        said = if (written) "Saved." else "The file could not be written."
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { place ->
        if (place == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            files.openInputStream(place)!!.bufferedReader().use { reader ->
                val chars = CharArray(Progress.MOST_CHARS)
                var length = 0
                while (length < chars.size) {
                    val read = reader.read(chars, length, chars.size - length)
                    if (read < 0) break
                    length += read
                }
                String(chars, 0, length)
            }
        }.getOrNull()
        said = if (text != null && model.addProgress(text)) "Loaded. The better results were kept." else "That is not a Yard progress file."
    }
    SideHeading("Stars and best results")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        OptionChip("Save to a file", false, Modifier.weight(1f)) { save.launch("yard-progress.txt") }
        OptionChip("Load a file", false, Modifier.weight(1f)) { load.launch(arrayOf("text/plain", "application/octet-stream")) }
    }
    Text(
        said ?: "To keep them, or to move them to another phone.",
        color = Color(0xFFC5D0D8),
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = 6.dp),
    )
}
