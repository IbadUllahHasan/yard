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

    /** Shadows get softer further from what throws them, and the mirror is sharper. */
    ALL,
}

/** What the renderer is asked for. [scale] is the share of the screen's sharpness, each way. */
internal data class Sharpness(val scale: Float, val shadows: Boolean, val effects: Effects)

/**
 * Keeps the Auto picture smooth. When too many frames come late it first drops the effects that cost the
 * most, then makes the picture less sharp, and at last drops the shadows. When all has been well for a
 * while it tries the step back up, and waits longer before the next try each time that did not hold.
 */
internal class AutoSharpness {
    private var step = 0
    private var frames = 0
    private var late = 0
    private var windowMs = 0f
    private var calmMs = 0f
    private var patienceMs = FIRST_PATIENCE_MS
    private var sinceRaiseMs = Float.POSITIVE_INFINITY

    val now: Sharpness get() = STEPS[step]

    /** [gapMs] is the time since the last picture. Returns true when [now] has changed. */
    fun frame(gapMs: Float): Boolean {
        // The app was away, or a map was loading. That says nothing about the phone.
        if (gapMs > AWAY_MS) return false
        frames++
        if (gapMs > LATE_MS) late++
        windowMs += gapMs
        if (windowMs < WINDOW_MS) return false
        val struggling = late > frames * LATE_SHARE
        val smooth = late <= frames * CALM_SHARE
        calmMs = if (smooth) calmMs + windowMs else 0f
        sinceRaiseMs += windowMs
        frames = 0
        late = 0
        windowMs = 0f
        if (struggling && step < STEPS.lastIndex) {
            if (sinceRaiseMs < RAISE_TRIAL_MS) patienceMs = (patienceMs * 2f).coerceAtMost(LAST_PATIENCE_MS)
            step++
            calmMs = 0f
            return true
        }
        if (calmMs >= patienceMs && step > 0) {
            step--
            calmMs = 0f
            sinceRaiseMs = 0f
            return true
        }
        return false
    }

    companion object {
        val STEPS = listOf(
            Sharpness(1f, shadows = true, Effects.MANY),
            Sharpness(1f, shadows = true, Effects.SOME),
            Sharpness(0.85f, shadows = true, Effects.SOME),
            Sharpness(0.7f, shadows = true, Effects.SOME),
            Sharpness(0.7f, shadows = true, Effects.NONE),
            Sharpness(0.7f, shadows = false, Effects.NONE),
            Sharpness(0.55f, shadows = false, Effects.NONE),
        )
        private const val WINDOW_MS = 1_000f
        private const val AWAY_MS = 1_000f

        /** At 60 pictures a second they are 17 ms apart, and a missed one makes it 33. */
        private const val LATE_MS = 25f
        private const val LATE_SHARE = 0.2f
        private const val CALM_SHARE = 0.03f
        private const val FIRST_PATIENCE_MS = 8_000f
        private const val LAST_PATIENCE_MS = 120_000f
        private const val RAISE_TRIAL_MS = 5_000f
    }
}
