package yard.drone.app.input

import kotlin.math.abs

/** The buttons of a DJI remote. [FN_TWICE] is no button of its own, but it can have a job of its own. */
object RemoteButton {
    const val FN = REMOTE_BUTTONS + 1
    const val MODE = REMOTE_BUTTONS + 2

    /** Two bits of the button word are this one. Either of them counts. */
    const val SHUTTER = REMOTE_BUTTONS + 6
    const val PAUSE = REMOTE_BUTTONS + 7
    const val FN_TWICE = REMOTE_BUTTONS + 16

    /** What they do until the pilot changes it. Holding the pause button always flies home. */
    val standard = mapOf(
        SHUTTER to PadJob.PHOTO,
        MODE to PadJob.CAPTURE,
        FN to PadJob.LEVEL,
        FN_TWICE to PadJob.MAP,
        PAUSE to PadJob.BRAKE,
    )
}

/**
 * Two buttons of the remote do more than one thing. A short press of the pause button is a [press], and holding
 * it is a [hold]. Fn waits a moment for its second press, but only when [waitsForTwo], and turning the dial
 * while it is down makes it no press at all.
 */
class RemoteKeys(private val press: (Int) -> Unit, private val hold: () -> Unit, private val waitsForTwo: () -> Boolean) {
    private var pauseSince: Long? = null
    private var fnDown = false
    private var fnTurned = false
    private var fnPressedAt: Long? = null

    /** Whether the dial zooms now instead of tilting the camera. */
    val zooms: Boolean get() = fnDown

    fun down(code: Int, nowMs: Long) {
        when (code) {
            RemoteButton.PAUSE -> pauseSince = nowMs
            RemoteButton.FN -> {
                fnDown = true
                fnTurned = false
            }
            else -> press(code)
        }
    }

    fun up(code: Int, nowMs: Long) {
        when (code) {
            RemoteButton.PAUSE -> {
                if (pauseSince != null) press(code)
                pauseSince = null
            }
            RemoteButton.FN -> {
                val counts = fnDown && !fnTurned
                fnDown = false
                if (counts) pressedFn(nowMs)
            }
        }
    }

    private fun pressedFn(nowMs: Long) {
        if (fnPressedAt != null) {
            fnPressedAt = null
            press(RemoteButton.FN_TWICE)
        } else if (waitsForTwo()) {
            fnPressedAt = nowMs
        } else {
            press(RemoteButton.FN)
        }
    }

    fun frame(nowMs: Long, dial: Float) {
        if (fnDown && abs(dial) > TURNED) fnTurned = true
        pauseSince?.let {
            if (nowMs - it < HOLD_MS) return@let
            pauseSince = null
            hold()
        }
        fnPressedAt?.let {
            // A second press that has begun may take its time.
            if (fnDown || nowMs - it < TWICE_MS) return@let
            fnPressedAt = null
            press(RemoteButton.FN)
        }
    }

    /** The remote is gone, and nothing it still held counts. */
    fun letGo() {
        pauseSince = null
        fnDown = false
        fnPressedAt = null
    }

    companion object {
        const val HOLD_MS = 1_000L
        const val TWICE_MS = 350L
        private const val TURNED = 0.1f
    }
}
