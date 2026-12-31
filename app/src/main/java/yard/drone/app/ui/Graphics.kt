package yard.drone.app.ui

/** How much work the picture may be. */
internal enum class Graphics(val label: String) {
    AUTO("Auto"),
    BATTERY("Battery"),
    HIGH("High"),
}

/** What the light does beyond lighting things. Each has all of the ones before it. */
internal enum class Effects {
    /** Water and glass mirror only what was drawn when the map was loaded. */
    NONE,

    /** Water mirrors the map as it is now, and bright things glow. */
    SOME,

    /** Corners and the ground under things are darker, as they are outdoors. */
    MANY,

    /** Edges are smoother, shadows get softer further from what throws them, and the mirror is sharper. */
    ALL,
}

/** What the renderer is asked for. */
internal data class Sharpness(
    /** The share of the screen's sharpness, each way. */
    val scale: Float,
    /** Whether what is near throws a new shadow in every picture. What stands still always has its painted one. */
    val liveShadows: Boolean,
    val effects: Effects,
    /** Fine patterns that cost much and are hard to see on a small screen. */
    val detail: Boolean = true,
    /** Pictures a second. An even 30 looks smoother than anything uneven above it. */
    val fps: Int = 60,
    /**
     * Without any glow at all, the graphics chip finishes the picture on a different path. That one is the
     * main suspect for the static on Battery in the first 3.0, so a glow too faint to see stays on.
     */
    val faintGlow: Boolean = true,
) {
    /** For the settings and the speed test. */
    val words: String
        get() {
            val sharp = if (scale >= 1f) "full sharpness" else "${(scale * 100).toInt()}% sharpness"
            return "$sharp, up to $fps pictures a second"
        }
}

/** Battery in the test app: the fix, and what else could be behind the static. */
internal enum class BatteryTrial(val label: String, val sharpness: Sharpness) {
    FIX("Fixed", Sharpness(0.7f, liveShadows = false, Effects.NONE, detail = false, fps = 30)),
    OLD("As before", FIX.sharpness.copy(faintGlow = false)),
    OLD_SHARP("Before, sharp", OLD.sharpness.copy(scale = 1f)),
    OLD_SHADOWS("Before, shadows", OLD.sharpness.copy(liveShadows = true)),
}

/**
 * Keeps the picture smooth. When too many frames come late it goes one step down in [steps], and each step is
 * less work for the phone than the one before. When all has been well for a while it tries the step back up,
 * and waits longer before the next try each time that did not hold. [start] is where it was the last time.
 */
internal class AutoSharpness(private val steps: List<Sharpness> = STEPS, start: Int = 0) {
    var step = start.coerceIn(0, steps.lastIndex)
        private set
    private var frames = 0
    private var late = 0
    private var windowMs = 0f
    private var calmMs = 0f

    // A phone that has shown what it can do is not pushed again right away.
    private var patienceMs = if (step > 0) KNOWN_PATIENCE_MS else FIRST_PATIENCE_MS
    private var sinceRaiseMs = Float.POSITIVE_INFINITY
    private var settleMs = SETTLE_MS

    val now: Sharpness get() = steps[step]

    /** [gapMs] is the time since the last picture. Returns true when [now] has changed. */
    fun frame(gapMs: Float): Boolean {
        // The app was away, or a map was loading. That says nothing about the phone, and neither does the moment after.
        if (gapMs > AWAY_MS) {
            settleMs = SETTLE_MS
            return false
        }
        if (settleMs > 0f) {
            settleMs -= gapMs
            return false
        }
        frames++
        if (gapMs > LATE * 1_000f / now.fps) late++
        windowMs += gapMs
        if (windowMs < WINDOW_MS) return false
        val struggling = late > frames * LATE_SHARE
        val smooth = late <= frames * CALM_SHARE
        calmMs = if (smooth) calmMs + windowMs else 0f
        sinceRaiseMs += windowMs
        frames = 0
        late = 0
        windowMs = 0f
        if (struggling && step < steps.lastIndex) {
            if (sinceRaiseMs < RAISE_TRIAL_MS) patienceMs = (patienceMs * 2f).coerceAtMost(LAST_PATIENCE_MS)
            step++
            calmMs = 0f
            return true
        }
        // An even 30 does not show whether there is time for 60, and a failed try is plain to see.
        val wait = if (step > 0 && steps[step - 1].fps > now.fps) patienceMs.coerceAtLeast(FASTER_PATIENCE_MS) else patienceMs
        if (calmMs >= wait && step > 0) {
            step--
            calmMs = 0f
            sinceRaiseMs = 0f
            return true
        }
        return false
    }

    companion object {
        /** For Auto. Down to the slowest phones, which get an even 30 with the still shadows and the mirror. */
        val STEPS = listOf(
            Sharpness(1f, liveShadows = true, Effects.MANY),
            Sharpness(1f, liveShadows = true, Effects.SOME),
            Sharpness(0.85f, liveShadows = true, Effects.SOME),
            Sharpness(0.85f, liveShadows = false, Effects.SOME),
            Sharpness(0.7f, liveShadows = false, Effects.SOME, detail = false),
            Sharpness(0.85f, liveShadows = false, Effects.SOME, fps = 30),
            Sharpness(0.7f, liveShadows = false, Effects.SOME, detail = false, fps = 30),
            Sharpness(0.7f, liveShadows = false, Effects.NONE, detail = false, fps = 30),
            Sharpness(0.55f, liveShadows = false, Effects.NONE, detail = false, fps = 30),
        )

        /** For High, which gives up frames before it gives up how things look. */
        val HIGH_STEPS = listOf(
            Sharpness(1f, liveShadows = true, Effects.ALL),
            Sharpness(1f, liveShadows = true, Effects.MANY),
            Sharpness(0.85f, liveShadows = true, Effects.MANY),
            Sharpness(1f, liveShadows = true, Effects.MANY, fps = 30),
            Sharpness(0.85f, liveShadows = true, Effects.MANY, fps = 30),
        )
        private const val WINDOW_MS = 1_000f
        private const val AWAY_MS = 1_000f
        private const val SETTLE_MS = 1_500f

        /** At 60 pictures a second they are 17 ms apart, and a missed one makes it 33. */
        private const val LATE = 1.4f
        private const val LATE_SHARE = 0.2f
        private const val CALM_SHARE = 0.03f
        private const val FIRST_PATIENCE_MS = 8_000f
        private const val KNOWN_PATIENCE_MS = 30_000f
        private const val FASTER_PATIENCE_MS = 60_000f
        private const val LAST_PATIENCE_MS = 120_000f
        private const val RAISE_TRIAL_MS = 5_000f
    }
}

/** The most lines the picture is drawn with. On a phone's screen more of them only cost time. */
internal const val MOST_LINES = 1_080

/** How large to draw for a screen of this size. The screen itself makes it fit. */
internal fun drawnSize(width: Int, height: Int): PictureSize {
    // Only when it is worth it, because every change of size makes the screen blink.
    if (height <= MOST_LINES * 1.1f) return PictureSize(width, height)
    return PictureSize((width.toFloat() * MOST_LINES / height).toInt().coerceAtLeast(1), MOST_LINES)
}
