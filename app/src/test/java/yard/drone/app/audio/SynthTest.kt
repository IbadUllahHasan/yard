package yard.drone.app.audio

import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SynthTest {
    private val rate = 22_050
    private val sound = FlightSound()
    private val synth = Synth(rate)

    private fun play(seconds: Float): ShortArray {
        val chunks = (seconds * rate / 512).toInt()
        return (0 until chunks).flatMap { ShortArray(512).also { synth.fill(it, sound) }.toList() }.toShortArray()
    }

    private fun loudness(samples: ShortArray) = sqrt(samples.sumOf { it.toDouble() * it } / samples.size)

    @Test
    fun aParkedDroneIsSilentAndMotorsAreHeard() {
        assertEquals(0.0, loudness(play(0.3f)), 0.0)
        sound.rpm = 9_640f
        play(0.1f)
        val hover = loudness(play(0.5f))
        assertTrue("$hover", hover in 1_500.0..12_000.0)
        sound.rpm = 13_000f
        play(0.1f)
        assertTrue(loudness(play(0.5f)) > hover * 1.2)
        sound.loudness = Loudness.LOW
        play(0.1f)
        assertTrue(loudness(play(0.5f)) < hover)
        sound.loudness = Loudness.OFF
        play(0.1f)
        assertEquals(0.0, loudness(play(0.2f)), 0.0)
    }

    @Test
    fun theHumFollowsTheBladesOfTheMotors() {
        sound.rpm = 9_640f
        play(0.1f)
        val samples = play(1f)
        fun strength(hertz: Double): Double {
            var re = 0.0
            var im = 0.0
            for ((i, s) in samples.withIndex()) {
                re += s * kotlin.math.cos(2 * Math.PI * hertz * i / rate)
                im += s * kotlin.math.sin(2 * Math.PI * hertz * i / rate)
            }
            return sqrt(re * re + im * im)
        }
        val near = (300..345).maxOf { strength(it.toDouble()) }
        val away = (400..445).maxOf { strength(it.toDouble()) }
        assertTrue("$near against $away", near > 4 * away)
    }

    @Test
    fun everyCueIsHeardOnceAndNothingClicks() {
        for (cue in Cue.entries) {
            sound.cue(cue)
            assertTrue("$cue", loudness(play(0.2f)) > 500.0)
            play(1.5f)
            assertEquals("$cue", 0.0, loudness(play(0.2f)), 0.0)
        }
        sound.rpm = 9_640f
        val start = play(0.1f)
        assertTrue(start.toList().zipWithNext().take(256).all { (a, b) -> abs(a - b) < 4_000 })
    }
}
