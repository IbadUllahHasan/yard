package yard.drone.app.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Takes the photos and videos that the model asks for. All calls come from the main thread. */
internal class CameraWork(private val context: Context, private val scene: FlightScene, private val model: YardViewModel) {
    val roll = CameraRoll(context)

    /** Outlives the screen, so that a video is saved even when the pilot leaves the app. */
    private val saving = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private class Rolling(val film: Film, val item: CameraRoll.Item)

    private var rolling: Rolling? = null
    private var waits = false
    private var starting = false

    fun photo() = scene.photograph { pixels, size ->
        saving.launch {
            val uri = attempt { roll.savePhoto(pixels, size.width, size.height) }
            withContext(Dispatchers.Main) {
                if (uri != null) model.onCaptured("Photo saved. Tap to see it.", uri) else model.onCaptured(FAILED, null)
            }
        }
    }

    fun startFilm() {
        if (rolling != null || starting) return
        val size = scene.pictureSize()?.let { filmSize(it.width, it.height) } ?: return model.stopFilm()
        starting = true
        saving.launch {
            val next = attempt {
                val item = roll.open(film = true)
                try {
                    Rolling(Film(context, item.file.fileDescriptor, size.width, size.height), item)
                } catch (e: Exception) {
                    roll.drop(item)
                    throw e
                }
            }
            withContext(Dispatchers.Main) { roll(next, size) }
        }
    }

    private fun roll(next: Rolling?, size: PictureSize) {
        starting = false
        if (next == null) {
            model.stopFilm()
            model.onCaptured("This phone could not start a video.", null)
            return
        }
        rolling = next
        waits = false
        scene.film(next.film.surface, size)
        // The pilot may have stopped it in the meantime.
        if (!model.filming) stopFilm() else hold(model.paused)
    }

    /** The settings and the big map hold the flight still, and the video with it. */
    fun hold(paused: Boolean) {
        val film = rolling?.film ?: return
        if (paused == waits) return
        waits = paused
        if (paused) film.pause() else film.resume()
    }

    fun stopFilm() {
        val last = rolling ?: return
        rolling = null
        scene.film(null, null)
        saving.launch {
            val saved = attempt {
                if (last.film.finish()) {
                    roll.keep(last.item)
                    last.item.uri
                } else {
                    roll.drop(last.item)
                    null
                }
            }
            withContext(Dispatchers.Main) {
                if (saved != null) model.onCaptured("Video saved. Tap to see it.", saved, film = true) else model.onCaptured(FAILED, null)
            }
        }
    }

    private inline fun <T> attempt(work: () -> T): T? = try {
        work()
    } catch (e: Exception) {
        Log.w("Yard", "No photo or video", e)
        null
    }

    private companion object {
        const val FAILED = "Nothing was saved. Is the phone's storage full?"
    }
}

@Composable
internal fun CameraWork(model: YardViewModel, scene: FlightScene?) {
    if (scene == null) return
    val context = LocalContext.current
    val work = remember(scene) { CameraWork(context.applicationContext, scene, model) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        model.onCaptured(if (granted) "Thanks. Now tap the shutter again." else "Without that, nothing can be saved in your gallery.", null)
    }
    LaunchedEffect(model.photosAsked) {
        if (model.photosAsked == 0) return@LaunchedEffect
        if (work.roll.mayWrite) work.photo() else ask.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }
    LaunchedEffect(model.filming) {
        if (!model.filming) return@LaunchedEffect work.stopFilm()
        if (work.roll.mayWrite) return@LaunchedEffect work.startFilm()
        model.stopFilm()
        ask.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }
    LaunchedEffect(model.paused) { work.hold(model.paused) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, work) {
        // Out of sight nothing is composed any more, so this cannot wait for the effect above.
        val watch = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) work.stopFilm() }
        owner.lifecycle.addObserver(watch)
        onDispose {
            owner.lifecycle.removeObserver(watch)
            work.stopFilm()
        }
    }
}

/** Shows a photo or a video in the phone's own gallery. */
internal fun Context.showInGallery(uri: Uri, film: Boolean) {
    val look = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, if (film) CameraRoll.FILM_TYPE else CameraRoll.PHOTO_TYPE)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(look)
    } catch (_: ActivityNotFoundException) {
        // A phone without a gallery still has the file.
    }
}
