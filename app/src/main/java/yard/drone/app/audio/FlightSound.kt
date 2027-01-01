package yard.drone.app.audio

import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class Loudness(val label: String, val volume: Float) {
    OFF("Off", 0f),
    LOW("Low", 0.35f),
    FULL("Full", 1f),
}

enum class Cue { BEEP, CRASH, GOOD, FINISH, SHUTTER }

/** What the flight sounds like now. The flight writes it, and the sound thread reads it. */
class FlightSound {
    @Volatile var rpm = 0f

    /** Speed through the air, in m/s. */
    @Volatile var air = 0f
    @Volatile var rain = false
    @Volatile var loudness = Loudness.FULL
    private val waiting = ConcurrentLinkedQueue<Cue>()

    fun cue(cue: Cue) {
        // With the sound off nobody takes them out, so a few are enough.
        if (waiting.size < 8) waiting += cue
    }

    internal fun nextCue(): Cue? = waiting.poll()

    fun clear() = waiting.clear()
}

/** Makes the sound out of a few waves and noise, so the app carries no recordings. Mono, 16 bits. */
class Synth(private val rate: Int) {
    private class Tone(val cue: Cue) {
        var at = 0
    }

    private val wave = FloatArray(WAVE + 1) { i ->
        val a = 2.0 * PI * i / WAVE
        // A propeller is a buzz: a strong first tone and a row of weaker ones above it.
        (0.62 * sin(a) + 0.3 * sin(2 * a + 0.7) + 0.2 * sin(3 * a + 1.9) + 0.1 * sin(5 * a) + 0.05 * sin(8 * a)).toFloat()
    }
    private val turn = FloatArray(MOTORS) { it * 0.23f }
    private val noise = Random(5)
    private val tones = ArrayList<Tone>()
    private var rpm = 0f
    private var air = 0f
    private var volume = 0f
    private var wash = 0f
    private var rush = 0f
    private var patter = 0f
    private var hiss = 0f
    private var drop = 0f
    private var wobble = 0.0

    /** Renders the next [out].size samples. Every change is spread over them, so nothing clicks. */
    fun fill(out: ShortArray, sound: FlightSound, silence: Boolean = false) {
        while (true) tones += Tone(sound.nextCue() ?: break)
        val rpmStep = (sound.rpm - rpm) / out.size
        val airStep = (sound.air - air) / out.size
        val volumeStep = ((if (silence) 0f else sound.loudness.volume) - volume) / out.size
        for (i in out.indices) {
            rpm += rpmStep
            air += airStep
            volume += volumeStep
            patter += ((if (sound.rain) 1f else 0f) - patter) / (0.4f * rate)
            var value = motors() + wind() + rain()
            for (tone in tones) value += sample(tone)
            // Bends loud moments round instead of cutting them off.
            val level = value * volume
            out[i] = (level / (1f + abs(level)) * 32_000f).toInt().toShort()
        }
        tones.removeAll { it.at > rate * LONGEST_S }
    }

    private fun motors(): Float {
        val share = (rpm / HOVER_RPM).coerceIn(0f, 2f)
        if (share < 0.02f) return 0f
        wobble += 2.0 * PI * 0.7 / rate
        var sum = 0f
        for (m in 0 until MOTORS) {
            // Two blades pass per turn. The motors never run at quite the same speed, which makes the beat.
            val hertz = rpm / 60f * 2f * (1f + DETUNE[m] + 0.002f * sin(wobble + m * 1.7).toFloat())
            turn[m] += hertz / rate
            if (turn[m] >= 1f) turn[m] -= 1f
            val at = turn[m] * WAVE
            val low = at.toInt()
            sum += wave[low] + (wave[low + 1] - wave[low]) * (at - low)
        }
        wash += (noise.nextFloat() * 2f - 1f - wash) * 0.25f
        return share * share * (0.1f * sum + 0.2f * wash)
    }

    private fun wind(): Float {
        val share = (air / 16f).coerceIn(0f, 1.5f)
        rush += (noise.nextFloat() * 2f - 1f - rush) * (0.02f + 0.06f * share)
        return rush * share * share * 1.6f
    }

    /** A soft hiss, and now and then a drop that lands on the drone itself. */
    private fun rain(): Float {
        if (patter < 0.001f) return 0f
        val dust = noise.nextFloat() * 2f - 1f
        hiss += (dust - hiss) * 0.45f
        if (noise.nextFloat() < 14f / rate) drop = 0.3f + 0.7f * noise.nextFloat()
        drop *= 1f - 420f / rate
        return patter * (0.075f * hiss + 0.16f * drop * dust)
    }

    private fun sample(tone: Tone): Float {
        val t = tone.at++ / rate.toFloat()
        fun note(hertz: Double, from: Float, length: Float): Float {
            val s = t - from
            if (s < 0f || s > length) return 0f
            val edge = minOf(1f, s / 0.006f, (length - s) / 0.03f)
            return sin(2.0 * PI * hertz * s).toFloat() * edge * 0.45f
        }
        return when (tone.cue) {
            Cue.BEEP -> note(2_300.0, 0f, 0.09f) + note(2_300.0, 0.15f, 0.09f)
            Cue.GOOD -> note(880.0, 0f, 0.09f) + note(1_320.0, 0.09f, 0.16f)
            Cue.FINISH -> note(660.0, 0f, 0.12f) + note(880.0, 0.12f, 0.12f) + note(1_320.0, 0.24f, 0.4f)
            // The curtain opens and closes.
            Cue.SHUTTER -> (noise.nextFloat() * 2f - 1f) * (exp(-t * 160f) + if (t > 0.07f) exp(-(t - 0.07f) * 120f) else 0f) * 0.9f
            Cue.CRASH -> {
                val crack = (noise.nextFloat() * 2f - 1f) * exp(-t * 11f) * 1.4f
                val thud = sin(2.0 * PI * (55.0 * t + 6.0 * (1.0 - exp(-t * 14.0)))).toFloat() * exp(-t * 7f) * 1.6f
                crack + thud
            }
        }
    }

    private companion object {
        const val WAVE = 512
        const val MOTORS = 4
        const val HOVER_RPM = 9_640f
        const val LONGEST_S = 1.2f
        val DETUNE = floatArrayOf(-0.011f, 0.004f, 0.013f, -0.003f)
    }
}
