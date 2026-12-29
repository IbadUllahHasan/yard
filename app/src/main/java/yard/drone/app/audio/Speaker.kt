package yard.drone.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private const val RATE = 22_050

/** Plays [sound] until it is cancelled. A phone that gives no audio track stays silent. */
suspend fun playFlight(sound: FlightSound) = withContext(Dispatchers.IO) {
    val track = try {
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(
                AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    .coerceAtLeast(4 * CHUNK),
            )
            .build()
    } catch (_: UnsupportedOperationException) {
        return@withContext
    } catch (_: IllegalArgumentException) {
        return@withContext
    }
    if (track.state != AudioTrack.STATE_INITIALIZED) {
        track.release()
        return@withContext
    }
    val synth = Synth(RATE)
    val chunk = ShortArray(CHUNK)
    sound.clear()
    try {
        track.play()
        // The write waits until there is room, which sets the pace.
        while (coroutineContext.isActive) {
            synth.fill(chunk, sound)
            if (track.write(chunk, 0, chunk.size) < 0) break
        }
        synth.fill(chunk, sound, silence = true)
        track.write(chunk, 0, chunk.size)
        track.stop()
    } finally {
        track.release()
    }
}

/** 23 ms, so a crash is heard when it is seen. */
private const val CHUNK = 512
