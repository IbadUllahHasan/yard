package yard.drone.app.sim

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** What a hidden thing to search for looks like. */
enum class Lost { HIKER, RAFT }

/** What goes wrong in an emergency, for as long as a step lasts. */
enum class Trouble {
    /** The sticks no longer reach the drone, and after a moment it flies home by itself. */
    SIGNAL,

    /** A wind that comes out of nowhere. */
    GUST,

    /** Most of the charge is gone at once. */
    BATTERY,

    /** Nothing holds the drone in place. */
    GPS,
}

/** One thing to do in a lesson. [mark] is where it happens, if the pilot is shown that. */
sealed class Step(val text: String) {
    open val mark: Spot? get() = null

    /** Climb to [height] above the pad. */
    class Rise(text: String, val height: Float) : Step(text)

    /** Turn the nose toward a spot. */
    class Turn(text: String, val toward: Spot) : Step(text) {
        override val mark get() = toward
    }

    /** Fly to a ring, and through it. With [facing], it counts only while the nose points there. */
    class Reach(text: String, val at: Spot, val facing: Spot? = null) : Step(text) {
        override val mark get() = at
    }

    /** Stay in one place for [seconds]. Drifting out starts the count again. */
    class Hold(text: String, val at: Spot, val seconds: Double) : Step(text) {
        override val mark get() = at
    }

    /** Let go of the sticks for [seconds] in a row. */
    class Wait(text: String, val seconds: Double) : Step(text)

    /** Point the camera down to [degrees], where 0 is the horizon and −90 straight down. */
    class Tilt(text: String, val degrees: Float) : Step(text)

    /**
     * Keep [at] in the middle of the picture for [seconds], from no more than [within] meters away.
     * With [from], that has to happen at this spot. Something [lost] has no mark.
     */
    class Look(
        text: String,
        val at: Spot,
        val seconds: Double,
        val within: Float = 40f,
        val from: Spot? = null,
        val lost: Lost? = null,
    ) : Step(text) {
        override val mark get() = if (lost != null) null else from ?: at
    }

    /** Land within [LandingRun.RADIUS] of a spot. */
    class Land(text: String, val at: Spot, val onPad: Boolean = false) : Step(text) {
        override val mark get() = at
    }
}

/** What the third star asks for. */
enum class Finesse(val label: String) {
    SMOOTH("no more than 3 sudden stick moves"),
    CENTERED("every landing within half a meter of the middle"),
}

/** Where the drone is and where it looks, as a lesson needs to know it. */
data class LessonView(val at: Spot, val yawDeg: Float, val gimbalDeg: Float, val standing: Boolean, val handsOff: Boolean = false)

/** Counts one flight of a lesson, step by step. The clock starts at takeoff. */
class LessonRun(val steps: List<Step>) {
    var next = 0
        private set
    var seconds = 0.0
        private set

    /** Sudden stick moves so far. */
    var jolts = 0
        private set

    /** The furthest any landing was from the middle of its target, in meters. */
    var widest = 0f
        private set

    /** What is still missing for this step: seconds to go, or what is wrong. */
    var hint: String? = null
        private set
    private var held = 0.0
    private var sinceSample = 0.0
    private var sample: FloatArray? = null

    val done: Boolean get() = next == steps.size

    /** True when this moment finished a step. */
    fun fly(dt: Double, view: LessonView): Boolean {
        if (done) return false
        seconds += dt
        hint = null
        if (!isDone(steps[next], dt, view)) return false
        next++
        held = 0.0
        hint = null
        return true
    }

    private fun isDone(step: Step, dt: Double, view: LessonView): Boolean = when (step) {
        is Step.Rise -> view.at.y >= step.height
        is Step.Turn -> keep(dt, abs(offNose(view, step.toward)) < TURNED_DEG, 0.4)
        is Step.Reach -> {
            val there = view.at.distance(step.at.x, step.at.y, step.at.z) < REACH
            val turned = step.facing == null || abs(offNose(view, step.facing)) < FACING_DEG
            if (there && !turned) hint = "Turn the nose toward it"
            there && turned
        }
        is Step.Hold -> {
            val there = view.at.distance(step.at.x, step.at.y, step.at.z) < REACH
            keep(dt, there, step.seconds, showTime = true)
        }
        is Step.Tilt -> view.gimbalDeg <= step.degrees
        is Step.Wait -> {
            if (!view.handsOff) hint = "Let go of the sticks"
            keep(dt, view.handsOff, step.seconds)
        }
        is Step.Look -> {
            val away = view.at.distance(step.at.x, step.at.y, step.at.z)
            val centered = offLens(view, step.at) < CENTER_DEG
            val placed = step.from == null || view.at.distance(step.from.x, step.from.y, step.from.z) < REACH + 0.8f
            if (step.lost != null && centered && away >= step.within && away < 2f * step.within) hint = "Something is there. Get closer."
            if (step.from != null && placed && !centered) hint = "Point the camera at it"
            keep(dt, centered && placed && away < step.within, step.seconds, showTime = true)
        }
        is Step.Land -> {
            val off = hypot(view.at.x - step.at.x, view.at.z - step.at.z)
            val landed = view.standing && off < LandingRun.RADIUS && abs(view.at.y - step.at.y) < 0.5f
            if (landed) widest = maxOf(widest, off)
            landed
        }
    }

    private fun keep(dt: Double, good: Boolean, seconds: Double, showTime: Boolean = false): Boolean {
        held = if (good) held + dt else 0.0
        if (good && showTime) hint = "${ceil((seconds - held).coerceAtLeast(0.0)).toInt()} s"
        return held >= seconds
    }

    /** Hands over the pilot's sticks, to notice when they jump. */
    fun feel(dt: Double, pitch: Double, roll: Double, climb: Double, yaw: Double) {
        sinceSample += dt
        val before = sample
        if (before != null && sinceSample < SAMPLE_S) return
        val now = floatArrayOf(pitch.toFloat(), roll.toFloat(), climb.toFloat(), yaw.toFloat())
        if (before != null && now.indices.any { abs(now[it] - before[it]) > JOLT }) jolts++
        sample = now
        sinceSample = 0.0
    }

    companion object {
        /** Closer than this to a ring's middle counts as there. It is the size of the opening. */
        const val REACH = Gate.RADIUS
        private const val TURNED_DEG = 12f
        private const val FACING_DEG = 40f
        private const val CENTER_DEG = 14f
        const val MOST_JOLTS = 3
        const val CLOSE = 0.5f
        private const val JOLT = 0.7f
        private const val SAMPLE_S = 0.12

        /** Degrees from the nose to a spot, to the right above zero. */
        private fun offNose(view: LessonView, spot: Spot): Float {
            val toward = Math.toDegrees(atan2((spot.x - view.at.x).toDouble(), (spot.z - view.at.z).toDouble()))
            return ((toward - view.yawDeg + 540.0).mod(360.0) - 180.0).toFloat()
        }

        /** Degrees between the middle of the picture and a spot. */
        private fun offLens(view: LessonView, spot: Spot): Float {
            val yaw = Math.toRadians(view.yawDeg.toDouble())
            val tilt = Math.toRadians(view.gimbalDeg.toDouble())
            val dx = spot.x - view.at.x
            val dy = spot.y - view.at.y
            val dz = spot.z - view.at.z
            val away = view.at.distance(spot.x, spot.y, spot.z).coerceAtLeast(1e-3f)
            val along = (dx * sin(yaw) * cos(tilt) + dy * sin(tilt) + dz * cos(yaw) * cos(tilt)) / away
            return Math.toDegrees(acos(along.coerceIn(-1.0, 1.0))).toFloat()
        }
    }
}

/** How a lesson went. [stars] is 0 when it was not finished, and for the tutorial, which has none. */
data class LessonResult(
    val title: String,
    val finished: Boolean,
    val graded: Boolean,
    val inTime: Boolean,
    val fine: Boolean,
    /** The most stars this lesson has brought so far. */
    val best: Int,
    /** Jobs that these stars have opened. */
    val opened: List<String> = emptyList(),
) {
    val stars: Int get() = if (!finished || !graded) 0 else 1 + (if (inTime) 1 else 0) + (if (fine) 1 else 0)
}
