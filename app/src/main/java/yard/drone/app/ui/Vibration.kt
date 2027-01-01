package yard.drone.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role

/** The moments that the pilot feels. There is never a steady buzz, because that says nothing. */
internal enum class Buzz {
    /** A button on the screen, or one of the remote's. */
    TICK,

    /** The shutter, and the right button in the remote's lesson. */
    CLICK,

    /** Feet on the ground. */
    LAND,

    /** Twice, short: the battery runs low, or the signal or the remote is gone. */
    WARN,
    CRASH,
}

/** Plays a [Buzz] as well as the phone can: newer motors do real clicks and thuds, older ones only run for a moment. */
internal class Vibration(context: Context) {
    private val motor: Vibrator? = when {
        Build.VERSION.SDK_INT >= 31 -> context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else -> context.getSystemService(Vibrator::class.java)
    }?.takeIf { it.hasVibrator() }

    // The plain call has a newer form, but this one works on every Android.
    @Suppress("DEPRECATION")
    fun play(what: Buzz) {
        val motor = motor ?: return
        // A tick follows what the phone's settings say about touches. The others belong to the game.
        val kind = if (what == Buzz.TICK) AudioAttributes.USAGE_ASSISTANCE_SONIFICATION else AudioAttributes.USAGE_GAME
        val touch = AudioAttributes.Builder().setUsage(kind).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        // Some phones throw when they are asked for something their motor cannot do.
        runCatching { motor.vibrate(rich(motor, what) ?: plain(what), touch) }
    }

    @SuppressLint("NewApi")
    private fun rich(motor: Vibrator, what: Buzz): VibrationEffect? {
        if (Build.VERSION.SDK_INT < 30) return null
        val thud = if (Build.VERSION.SDK_INT >= 31) Composition.PRIMITIVE_THUD else Composition.PRIMITIVE_CLICK
        val parts = when (what) {
            Buzz.TICK -> listOf(Part(Composition.PRIMITIVE_TICK, 0.6f))
            Buzz.CLICK -> listOf(Part(Composition.PRIMITIVE_CLICK, 0.8f))
            Buzz.LAND -> listOf(Part(thud, 0.5f))
            Buzz.WARN -> listOf(Part(Composition.PRIMITIVE_CLICK, 1f), Part(Composition.PRIMITIVE_CLICK, 1f, 110))
            Buzz.CRASH -> listOf(Part(thud, 1f), Part(Composition.PRIMITIVE_CLICK, 1f, 30), Part(thud, 1f, 60), Part(Composition.PRIMITIVE_TICK, 0.7f, 90))
        }
        if (!motor.areAllPrimitivesSupported(*parts.map { it.kind }.toIntArray())) return null
        return VibrationEffect.startComposition().apply { for (part in parts) addPrimitive(part.kind, part.strength, part.waitMs) }.compose()
    }

    private class Part(val kind: Int, val strength: Float, val waitMs: Int = 0)

    /** Pauses and runs in turn, in milliseconds, and how strong each is, up to 255. */
    private fun plain(what: Buzz): VibrationEffect = when (what) {
        Buzz.TICK -> VibrationEffect.createOneShot(10, 70)
        Buzz.CLICK -> VibrationEffect.createOneShot(18, 150)
        Buzz.LAND -> VibrationEffect.createOneShot(35, 120)
        Buzz.WARN -> VibrationEffect.createWaveform(longArrayOf(0, 40, 110, 40), intArrayOf(0, 200, 0, 200), -1)
        Buzz.CRASH -> VibrationEffect.createWaveform(longArrayOf(0, 180, 50, 90), intArrayOf(0, 255, 0, 160), -1)
    }
}

/** What a tap on a button feels like. */
internal val LocalTick = staticCompositionLocalOf<() -> Unit> { {} }

/** [clickable], with a light tick in the fingers. */
@Composable
internal fun Modifier.tappable(enabled: Boolean = true, onClickLabel: String? = null, role: Role? = null, onClick: () -> Unit): Modifier =
    clickable(enabled = enabled, onClickLabel = onClickLabel, role = role, onClick = ticking(onClick))

/** For buttons that bring their own way to be clicked. */
@Composable
internal fun ticking(onClick: () -> Unit): () -> Unit {
    val tick = LocalTick.current
    return {
        tick()
        onClick()
    }
}
