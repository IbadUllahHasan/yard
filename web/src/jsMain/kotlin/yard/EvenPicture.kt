package yard.drone.app.ui

/**
 * Does on the website what [AutoSharpness] does in the app, but an even picture comes before a sharp one:
 * it goes a step down for fewer late pictures, and waits longer before it tries the step back up.
 */
internal class EvenPicture(private val steps: List<Sharpness> = STEPS, start: Int = 0) {
    var step = start.coerceIn(0, steps.lastIndex)
        private set
    val now: Sharpness get() = steps[step]
    private var frames = 0
    private var late = 0
    private var windowMs = 0f
    private var settleMs = SETTLE_MS
    private var calmMs = 0f
    private var rough = 0
    private var stalls = 0
    private var patienceMs = PATIENCE_MS
    private var sinceRaiseMs = Float.POSITIVE_INFINITY

    /** The light picture is so much faster that it says nothing about the others. One failed try back is enough. */
    private var staysPlain = false

    /** [gapMs] is the time since the last picture. Returns true when [now] has changed. */
    fun frame(gapMs: Float): Boolean {
        if (gapMs > AWAY_MS) {
            // Another tab was in front, or a map was loading. Only a device that does this again and again is slow.
            stalls = if (gapMs > PAUSE_MS) 0 else stalls + 1
            newWindow()
            settleMs = SETTLE_MS
            return stalls >= STALLS && down(steps.size)
        }
        stalls = 0
        if (settleMs > 0f) {
            settleMs -= gapMs
            return false
        }
        frames++
        if (gapMs > LATE * 1_000f / now.fps) late++
        windowMs += gapMs
        // A bad stretch does not have to last a whole second before something happens.
        if (windowMs < WINDOW_MS && late < MANY_LATE) return false
        val share = late.toFloat() / frames
        val times = windowMs / frames * now.fps / 1_000f
        sinceRaiseMs += windowMs
        calmMs = if (share <= CALM_SHARE) calmMs + windowMs else 0f
        rough = if (share > ROUGH_SHARE) rough + 1 else 0
        newWindow()
        // Now and then a picture is late for other reasons, so a few late ones have to come twice in a row.
        if (share > BAD_SHARE || rough >= 2) return down(if (times > FAR_TOO_SLOW) steps.size else if (times > TOO_SLOW) 2 else 1)
        return up()
    }

    private fun newWindow() {
        frames = 0
        late = 0
        windowMs = 0f
    }

    /** Goes down by [count], but never past the first light picture in one go. */
    private fun down(count: Int): Boolean {
        stalls = 0
        rough = 0
        calmMs = 0f
        if (step == steps.lastIndex) return false
        val failed = sinceRaiseMs < RAISE_TRIAL_MS
        if (failed) patienceMs = (patienceMs * 2f).coerceAtMost(LAST_PATIENCE_MS)
        val light = steps.indexOfFirst { it.plain }
        // After a failed try it goes back to where it ran well.
        val next = (step + if (failed) 1 else count).coerceAtMost(if (light > step) light else steps.lastIndex)
        if (steps[next].plain && !now.plain && failed) staysPlain = true
        step = next
        settleMs = CHANGE_MS
        return true
    }

    private fun up(): Boolean {
        if (step == 0) return false
        val better = steps[step - 1]
        val leavesPlain = now.plain && !better.plain
        if (leavesPlain && staysPlain) return false
        // An even 30 does not show whether there is time for 60, and a failed try is plain to see.
        val wait = if (leavesPlain || better.fps > now.fps) patienceMs.coerceAtLeast(FASTER_PATIENCE_MS) else patienceMs
        if (calmMs < wait) return false
        step--
        calmMs = 0f
        sinceRaiseMs = 0f
        settleMs = CHANGE_MS
        return true
    }

    companion object {
        /**
         * The app goes down to 30 pictures a second while the picture is still rich. In first person that is hard on
         * the eyes, so here everything else is given up first, and 30 is only for devices that cannot do more at all.
         */
        val STEPS = AutoSharpness.STEPS.filter { it.fps == 60 && !it.plain } +
            listOf(1f, 0.8f, 0.65f).map { AutoSharpness.LIGHTEST.copy(scale = it, fps = 60) } +
            listOf(0.8f, 0.65f).map { AutoSharpness.LIGHTEST.copy(scale = it) }

        private const val WINDOW_MS = 1_000f

        /** At 60 pictures a second they are 17 ms apart, and a missed one makes it 33. */
        private const val LATE = 1.4f
        private const val MANY_LATE = 10
        private const val CALM_SHARE = 0.03f
        private const val ROUGH_SHARE = 0.06f
        private const val BAD_SHARE = 0.15f
        private const val TOO_SLOW = 1.9f
        private const val FAR_TOO_SLOW = 2.8f
        private const val STALLS = 3
        private const val AWAY_MS = 1_000f
        private const val PAUSE_MS = 2_500f
        private const val SETTLE_MS = 1_500f

        /** The change itself makes a picture or two late. */
        private const val CHANGE_MS = 400f
        private const val PATIENCE_MS = 30_000f
        private const val FASTER_PATIENCE_MS = 60_000f
        private const val LAST_PATIENCE_MS = 240_000f
        private const val RAISE_TRIAL_MS = 6_000f
    }
}
