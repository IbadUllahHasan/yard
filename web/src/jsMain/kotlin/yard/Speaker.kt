package yard.drone.web

import kotlinx.browser.document
import kotlinx.browser.window
import org.khronos.webgl.Float32Array
import org.khronos.webgl.set
import yard.drone.app.audio.Synth
import yard.drone.app.ui.YardViewModel
import kotlin.math.roundToInt

/** Plays what the flight sounds like, a little ahead of time and piece by piece. It is the app's own sound. */
internal class Speaker(private val model: YardViewModel) {
    private var out: dynamic = null
    private var synth: Synth? = null
    private var chunk = ShortArray(0)
    private var rate = 0
    private var nextAt = 0.0
    private var playing = false

    init {
        // A page may only make a sound once somebody has touched it.
        for (kind in listOf("pointerup", "click", "keydown")) window.addEventListener(kind, { wake() }, true)
        document.addEventListener("visibilitychange", { if (document.asDynamic().hidden.unsafeCast<Boolean>()) out?.suspend() else if (out != null) wake() })
    }

    private fun wake() {
        try {
            if (out == null) open()
            if (out.state != "running") out.resume()?.catch { }
        } catch (_: Throwable) {
            // No sound here.
        }
    }

    private fun open() {
        val kind: dynamic = js("window.AudioContext || window.webkitAudioContext") ?: return
        out = try {
            js("new kind({sampleRate: 22050, latencyHint: 'interactive'})")
        } catch (_: Throwable) {
            js("new kind()")
        }
        rate = out.sampleRate.unsafeCast<Double>().roundToInt()
        synth = Synth(rate)
        chunk = ShortArray((rate * CHUNK_S).roundToInt())
    }

    fun frame() {
        val synth = synth ?: return
        if (out.state != "running") return
        val wanted = model.audible
        if (!wanted && !playing) return
        if (!playing) model.sound.clear()
        playing = wanted
        val now = out.currentTime.unsafeCast<Double>()
        // After a stall it starts afresh.
        if (nextAt < now) nextAt = now + 0.01
        while (nextAt < now + AHEAD_S) {
            synth.fill(chunk, model.sound, silence = !wanted)
            play()
            if (!wanted) return
        }
    }

    private fun play() {
        val piece = out.createBuffer(1, chunk.size, rate)
        val to = piece.getChannelData(0).unsafeCast<Float32Array>()
        for (i in chunk.indices) to[i] = chunk[i] / 32_768f
        val source = out.createBufferSource()
        source.buffer = piece
        source.connect(out.destination)
        source.start(nextAt)
        nextAt += chunk.size.toDouble() / rate
    }

    private companion object {
        const val CHUNK_S = 0.04

        /** Enough for a slow phone that draws 20 pictures a second. */
        const val AHEAD_S = 0.12
    }
}
