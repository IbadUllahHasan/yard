package yard.drone.web

import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import yard.drone.app.ui.Capture
import yard.drone.app.ui.FlightPicture
import yard.drone.app.ui.YardViewModel
import kotlin.js.Date

/** Takes the photos and videos that the model asks for. */
internal class CameraWork(private val model: YardViewModel, private val picture: FlightPicture) {
    private class Rolling(val recorder: dynamic, val kind: String) {
        val pieces = ArrayList<Blob>()
        var waits = false
    }

    private var photos = model.photosAsked
    private var rolling: Rolling? = null

    /** What this browser can write, best first for a phone's gallery. Null when it writes no videos. */
    private val kind: String? = js("typeof MediaRecorder === 'function' && typeof HTMLCanvasElement.prototype.captureStream === 'function'").unsafeCast<Boolean>()
        .let { if (it) KINDS.firstOrNull { one -> js("MediaRecorder").isTypeSupported(one).unsafeCast<Boolean>() } else null }

    /** A phone that only just keeps up with the flight gets no video on top of it. */
    val films: Boolean get() = kind != null && (rolling != null || !picture.now.plain)

    fun frame() {
        if (!films && model.capture == Capture.VIDEO && !model.filming) model.selectCapture(Capture.PHOTO)
        if (model.photosAsked != photos) {
            photos = model.photosAsked
            picture.photograph { keep(it, "jpg", "Photo saved", film = false) }
        }
        // An automatic shot flies without a video too.
        if (model.filming && rolling == null) if (films) start() else model.stopFilm()
        val now = rolling ?: return
        if (!model.filming) return stop(now)
        if (model.paused == now.waits) return
        now.waits = model.paused
        if (now.waits) now.recorder.pause() else now.recorder.resume()
    }

    private fun start() {
        val kind = kind ?: return
        val stream = picture.film(FPS)
        try {
            val how: dynamic = js("({})")
            how.mimeType = kind
            how.videoBitsPerSecond = BITS
            val recorder = js("(function (stream, how) { return new MediaRecorder(stream, how) })")(stream, how)
            val next = Rolling(recorder, kind)
            recorder.ondataavailable = { event: dynamic -> if (event.data.size > 0) next.pieces += event.data.unsafeCast<Blob>() }
            recorder.onerror = { if (rolling === next) model.stopFilm() }
            recorder.onstop = {
                for (track in stream.getTracks()) track.stop()
                val type = kind.substringBefore(';')
                keep(Blob(next.pieces.toTypedArray(), BlobPropertyBag(type)).takeIf { next.pieces.isNotEmpty() }, type.substringAfter('/'), "Video saved", film = true)
            }
            // In pieces, so that a long one does not sit in the encoder.
            recorder.start(1_000)
            rolling = next
        } catch (why: Throwable) {
            console.error(why)
            picture.endFilm()
            model.stopFilm()
            model.onCaptured("This browser could not start a video.", null)
        }
    }

    private fun stop(last: Rolling) {
        rolling = null
        picture.endFilm()
        if (last.recorder.state != "inactive") last.recorder.stop()
    }

    private fun keep(file: Blob?, ending: String, words: String, film: Boolean) {
        if (file == null) return model.onCaptured("Nothing was saved.", null)
        val now = Date()
        fun two(number: Int) = number.toString().padStart(2, '0')
        val name = "yard-${now.getFullYear()}${two(now.getMonth() + 1)}${two(now.getDate())}-${two(now.getHours())}${two(now.getMinutes())}${two(now.getSeconds())}.$ending"
        Saving.save(file, name) { worked -> model.onCaptured(if (worked) "$words in your downloads." else "Nothing was saved.", null, film) }
    }

    private companion object {
        const val FPS = 30
        const val BITS = 12_000_000
        val KINDS = listOf("video/mp4;codecs=avc1.640028", "video/mp4;codecs=avc1.42E028", "video/mp4", "video/webm;codecs=vp9", "video/webm;codecs=vp8", "video/webm")
    }
}
