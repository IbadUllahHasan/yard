package yard.drone.app.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import java.io.File
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import yard.drone.app.audio.Cue
import yard.drone.app.audio.FlightSound
import yard.drone.app.audio.Loudness
import yard.drone.app.input.ControllerDesk
import yard.drone.app.input.Controls
import yard.drone.app.input.Learning
import yard.drone.app.input.Pace
import yard.drone.app.input.Pad
import yard.drone.app.input.PadJob
import yard.drone.app.input.RemoteButton
import yard.drone.app.input.RemoteKeys
import yard.drone.app.input.StickOrigin
import yard.drone.app.physics.Battery
import yard.drone.app.physics.HomePilot
import yard.drone.app.physics.PadPilot
import yard.drone.app.physics.ParamId
import yard.drone.app.physics.PhysicsMode
import yard.drone.app.physics.PhysicsParams
import yard.drone.app.physics.ReturnPath
import yard.drone.app.physics.Simulator
import yard.drone.app.physics.StickFeel
import yard.drone.app.physics.Sticks
import yard.drone.app.physics.Wind
import yard.drone.app.physics.bodyRadius
import yard.drone.app.physics.climbSticks
import yard.drone.app.physics.stopSticks
import yard.drone.app.physics.toCamera
import yard.drone.app.protocol.Axes
import yard.drone.app.sim.Activity
import yard.drone.app.sim.Aircraft
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.AutoShot
import yard.drone.app.sim.ChallengeResult
import yard.drone.app.sim.ChaseCamera
import yard.drone.app.sim.CrashFall
import yard.drone.app.sim.Finesse
import yard.drone.app.sim.FlightLog
import yard.drone.app.sim.FlightSummary
import yard.drone.app.sim.GateRace
import yard.drone.app.sim.LandingRun
import yard.drone.app.sim.LessonResult
import yard.drone.app.sim.LessonRun
import yard.drone.app.sim.LessonView
import yard.drone.app.sim.Place
import yard.drone.app.sim.ShotPath
import yard.drone.app.sim.ShotPilot
import yard.drone.app.sim.SpeedMode
import yard.drone.app.sim.Spot
import yard.drone.app.sim.Track
import yard.drone.app.sim.TrackRecorder
import yard.drone.app.sim.TrackShelf
import yard.drone.app.sim.Trouble
import yard.drone.app.usb.LinkPhase

/** Which of the app's three screens is up. */
enum class Screen { WELCOME, CHOOSE, FLIGHT }

/**
 * [PARKED] is before a flight and after it, on the ground with the motors off. A finished race leaves the
 * drone hovering there. [CRASHED] is the fall after a hit.
 */
enum class Stage { PARKED, TAKING_OFF, FLYING, LANDING, CRASHED }

/** Where the pilot looks from: the drone's own camera, or a little behind the drone. */
internal enum class ViewFrom(val label: String) { CAMERA("Camera"), BEHIND("Behind drone") }

/** What the shutter button takes. */
internal enum class Capture(val label: String) { PHOTO("Photo"), VIDEO("Video") }

/** How a photo or a video turned out. [uri] is where it is, when it was saved. */
internal class Captured(val text: String, val uri: Uri?, val film: Boolean)

class YardViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("yard", Context.MODE_PRIVATE)

    var aircraft by mutableStateOf(AircraftState.start())
        private set

    /** Where the picture is taken from. In the camera view that is the drone's own lens. */
    var eye by mutableStateOf(AircraftState.start())
        private set
    var mode by mutableStateOf(SpeedMode.NORMAL)
        private set
    var returnHome by mutableStateOf(false)
        private set
    var screen by mutableStateOf(Screen.WELCOME)
        private set
    var stage by mutableStateOf(Stage.PARKED)
        private set
    var pilot by mutableStateOf("")
        private set

    /** The flight that just ended. Reset, a map change and leaving the flight clear it. */
    var summary by mutableStateOf<FlightSummary?>(null)
        private set

    /** The battery, from 1 down to 0. */
    var charge by mutableFloatStateOf(1f)
        private set

    /** Whole seconds until a low battery sends the drone home. Null when it is not about to. */
    var returnsInSeconds by mutableStateOf<Int?>(null)
        private set

    /** Something the pilot should know, for a few seconds. */
    var notice by mutableStateOf<String?>(null)
        private set
    private var noticeUntilMs = 0L
    private var peopleUntilMs = 0L

    /** The last person that the drone touched, and what they have to say about it. */
    private var bump: Bump? = null
    private var remark by mutableStateOf<String?>(null)
    private var lastRemark: String? = null

    /** The clock that the traffic goes by. It stands still while the flight does. */
    internal var lifeSeconds = 0f
    private var life = Life(emptyList())
    var touch by mutableStateOf(Axes.center())
        private set
    var shown by mutableStateOf(Axes.center())
        private set
    var pace by mutableStateOf(Pace.SILENT)
        private set
    var phase by mutableStateOf<LinkPhase>(LinkPhase.NoDevice)
        private set
    internal var map by mutableStateOf(FlightMap.NEIGHBOURHOOD)
        private set

    var activity by mutableStateOf(Activity.FREE)
        private set

    /** The gate or target that is up next, counted from 0. */
    var nextGoal by mutableIntStateOf(0)
        private set
    var raceSeconds by mutableFloatStateOf(0f)
        private set
    var landingPoints by mutableIntStateOf(0)
        private set

    /** The lesson or job that is chosen. It counts only in the flight school. */
    internal var mission by mutableStateOf(Mission.TUTORIAL)
        private set

    /** Seconds to go in this step of a lesson, or what is wrong. */
    var lessonHint by mutableStateOf<String?>(null)
        private set

    /** What is wrong right now, in an emergency lesson. */
    var trouble by mutableStateOf<Trouble?>(null)
        private set
    private var secondsLost = 0.0

    /** Sudden stick moves so far in this lesson. */
    var jolts by mutableIntStateOf(0)
        private set

    /** False until the pilot has said once whether flying is new to them. */
    var knowsPilot by mutableStateOf(prefs.getBoolean(KNOWS_PILOT, false))
        private set

    /** The whole map from above, in place of the flight picture. */
    var mapOpen by mutableStateOf(false)
        private set

    /** The red flash after a hit, from 1 down to 0. */
    var flash by mutableFloatStateOf(0f)
        private set

    /** False while the app is out of sight. */
    var onScreen by mutableStateOf(true)
        private set

    /** Settings drawer. The flight screen opens and closes it. */
    var sidebarOpen by mutableStateOf(false)
        private set

    /** What the pilot holds, and what its sticks and buttons do. */
    val controller = ControllerDesk(prefs)

    /** The page that sets the controller up and tests it. */
    var controllerOpen by mutableStateOf(false)
        private set

    /** What the house at the top left opens. */
    var homeMenu by mutableStateOf(false)
        private set

    /** Latest raw stick sample from the controller. */
    var liveRemote by mutableStateOf(Axes.center())
        private set

    internal var capture by mutableStateOf(Capture.PHOTO)
        private set

    /** Goes up by one with each photo to take. */
    var photosAsked by mutableIntStateOf(0)
        private set
    var filming by mutableStateOf(false)
        private set
    var filmSeconds by mutableFloatStateOf(0f)
        private set

    /** For a few seconds, how the last photo or video turned out. */
    internal var captured by mutableStateOf<Captured?>(null)
        private set
    private var capturedUntilMs = 0L

    /** The white blink of a photo, from 1 down to 0. */
    var blink by mutableFloatStateOf(0f)
        private set

    /** 2 shows everything twice as large. It glides to [zoomTo]. */
    var zoom by mutableFloatStateOf(1f)
        private set
    var zoomTo by mutableFloatStateOf(1f)
        private set

    /** The list of automatic shots. */
    var shotMenu by mutableStateOf(false)
        private set

    /** The automatic shot that is flying now, and the seconds it has left. */
    var autoShot by mutableStateOf<AutoShot?>(null)
        private set
    var shotSeconds by mutableIntStateOf(0)
        private set
    private var shotPilot: ShotPilot? = null
    private var shotFilms = false

    private var remoteAtMs: Long? = null
    private var nowMs by mutableLongStateOf(0L)

    internal val physicsParams = PhysicsParams(PhysicsMode.NORMAL)
    private val simulator = Simulator(physicsParams, seed = 1L)
    private val stickBuf = Sticks()
    private val returnPath = ReturnPath()
    private val battery = Battery()
    private val log = FlightLog()
    private val fall = CrashFall()
    private val chase = ChaseCamera()
    private var race = GateRace(emptyList())
    private var landings = LandingRun(emptyList())
    private var lesson = LessonRun(emptyList())
    private var recorder = TrackRecorder()

    /** The best race on this course so far. */
    private var rival: Track? = null
    private val tracks = TrackShelf(app.filesDir?.let { File(it, "tracks") })

    /** How far behind the best race the pilot was at the last gate, in seconds. Ahead is negative. */
    var split by mutableStateOf<Float?>(null)
        private set

    /** Today's challenge. It stays the same until the pilot chooses a flight again. */
    internal var daily by mutableStateOf(Daily.of(LocalDate.now()))
        private set

    /** Set after a finished daily challenge. */
    internal var dailyResult by mutableStateOf<DailyResult?>(null)
        private set

    /** What day it is. Tests change it. */
    internal var today: () -> LocalDate = LocalDate::now
    private var gimbalDeg = 0f

    /** What the speaker plays. */
    val sound = FlightSound()
    private var secondsToBeep = 0.0

    /** A takeoff needs the left stick to have rested first, so a held stick cannot start the next flight. */
    private var stickRested = false
    private var handsOff = false
    private var secondsOnGround = 0.0

    /** The drone has its points for this target and has not left it yet. */
    private var standsOnTarget = false
    private var secondsToReturn = 0.0
    private var saidLow = false
    private var pilotKeepsFlying = false
    private var airborne = false

    var physicsMode by mutableStateOf(PhysicsMode.NORMAL)
        private set
    /** The wind right now, gusts included, for the arrow in the top bar. */
    var windSpeed by mutableFloatStateOf(0f)
        private set
    var windTowardDeg by mutableFloatStateOf(0f)
        private set

    var wind by mutableStateOf(Wind.CALM)
        private set
    var stickFeel by mutableStateOf(StickFeel.STANDARD)
        private set
    internal var units by mutableStateOf(Units.METRIC)
        private set
    internal var stickSize by mutableStateOf(StickSize.MEDIUM)
        private set
    internal var graphics by mutableStateOf(Graphics.AUTO)
        private set

    /** What the picture is now, for the settings. */
    internal var pictureNow by mutableStateOf<Sharpness?>(null)

    /** The lesson about the DJI remote while it is open. */
    internal var guide by mutableStateOf<RemoteGuide?>(null)
        private set
    private var knowsRemote by mutableStateOf(prefs.getBoolean(KNOWS_REMOTE, false))

    /** The landing that the pilot asked for. [Stage.LANDING] without it is the battery's, and nobody can stop that one. */
    var landsHere by mutableStateOf(false)
        private set

    /** Whether the Land button shows its two ways down. */
    var landMenu by mutableStateOf(false)
        private set
    private var landMenuUntilMs = 0L

    /** The pause button of the remote: the sticks do nothing until they have been let go. */
    private var braking = false
    private var brakeRested = false

    /** Where the camera is on its way to, after a press that levels it or points it down. */
    private var gimbalGoal: Float? = null

    /** What the phone's motor should do now. The screen plugs itself in here. */
    internal var onBuzz: (Buzz) -> Unit = {}
    var vibrates by mutableStateOf(prefs.getBoolean(VIBRATES, true))
        private set

    /** The speed test while it runs, and what it found. */
    internal var speedRun by mutableStateOf<SpeedRun?>(null)
        private set
    internal var speedResults by mutableStateOf<List<SpeedResult>?>(null)
        private set
    internal var light by mutableStateOf(Daylight.DAY)
        private set
    internal var weather by mutableStateOf(Weather.CLEAR)
        private set
    var ghosts by mutableStateOf(true)
        private set

    internal var viewFrom by mutableStateOf(ViewFrom.CAMERA)
        private set
    var loudness by mutableStateOf(Loudness.FULL)
        private set

    /** Whether the speaker has anything to do. */
    val audible: Boolean
        get() = (guide != null || screen == Screen.FLIGHT && !paused) && onScreen && loudness != Loudness.OFF

    /** How fast the propellers turn. 1 is a hover. */
    val propSpeed: Float
        get() = if (simulator.motorsOn && simulator.crash == null) (simulator.state.rpm / physicsParams.get(ParamId.HOVER_RPM)).toFloat() else 0f

    /** The settings, the big map, the house menu, the controller page and the speed test hold the flight still. */
    val paused: Boolean
        get() = sidebarOpen || mapOpen || homeMenu || controllerOpen || testingSpeed || guide != null
    val testingSpeed: Boolean
        get() = speedRun != null || speedResults != null

    /** The wind that blows now. */
    val windNow: Wind
        get() = when (activity) {
            Activity.SCHOOL -> mission.wind
            Activity.DAILY -> daily.wind
            else -> wind
        }

    /** The light and the weather now. Lessons are flown in clear air, because some of them are about finding things. */
    internal val lightNow: Daylight
        get() = if (activity == Activity.DAILY) daily.light else light
    internal val weatherNow: Weather
        get() = when (activity) {
            Activity.SCHOOL -> Weather.CLEAR
            Activity.DAILY -> daily.weather
            else -> weather
        }

    /** The gates and targets of this flight. */
    internal val course: Course
        get() = if (activity == Activity.DAILY) daily.course else courseOf(map)

    /** Lessons and the daily challenge bring their own map, wind and weather. */
    val setsItsOwnScene: Boolean
        get() = activity == Activity.SCHOOL || activity == Activity.DAILY

    val remoteDriving: Boolean
        get() = pace == Pace.LIVE || pace == Pace.SLOW

    /** Whether a DJI remote has flown Yard on this phone. Others need no button for one. */
    private var hadRemote by mutableStateOf(prefs.getBoolean(HAD_REMOTE, false))

    /** A pilot with a remote, and it is not there. Yard keeps looking by itself, but a button feels better. */
    val missesRemote: Boolean
        get() = hadRemote && phase !is LinkPhase.Connected && controller.pad == null

    fun onReconnect() = say(
        when {
            controller.cable.isEmpty() -> "Your phone sees no remote. Is it on, and is the cable in its bottom port?"
            else -> "Connecting to the remote."
        },
    )

    fun onLink(next: LinkPhase, axes: Axes, atMs: Long) {
        if (next is LinkPhase.Connected && phase !is LinkPhase.Connected) {
            // What was said about the missing remote is over.
            if (hadRemote) notice = null
            hadRemote = true
        }
        if (next !is LinkPhase.Connected && phase is LinkPhase.Connected) {
            remoteKeys.letGo()
            if (screen == Screen.FLIGHT && stage != Stage.PARKED && !paused) buzz(Buzz.WARN)
        }
        phase = next
        if (next is LinkPhase.NoDevice) controller.meet(null)
        if (next is LinkPhase.Connected && atMs > 0L) {
            liveRemote = axes
            remoteAtMs = atMs
            pace = Pace.LIVE
            shown = axes
            if (!knowsRemote && guide == null && nothingGoesOn) openGuide()
        } else {
            liveRemote = Axes.center()
            remoteAtMs = null
            pace = Pace.SILENT
        }
    }

    /** Whether the remote's lesson can come up without getting in the way. */
    private val nothingGoesOn: Boolean
        get() = onScreen && !controllerOpen && !testingSpeed &&
            (screen != Screen.FLIGHT || stage == Stage.PARKED && summary == null && !paused)

    /** Shows what the remote's buttons do. It comes up by itself the first time a remote connects. */
    fun openGuide() {
        guide = RemoteGuide(knowsAll = knowsRemote).also {
            it.onRight = { whole ->
                buzz(if (whole) Buzz.CLICK else Buzz.TICK)
                if (whole) sound.cue(Cue.GOOD)
            }
            it.onNamed = controller::nameBits
        }
    }

    fun closeGuide() {
        guide = null
        knowsRemote = true
        prefs.edit().putBoolean(KNOWS_REMOTE, true).apply()
        sound.rpm = 0f
    }

    /** The end of the lesson leads on to a flight, unless it came up in the middle of one. */
    fun finishGuide() {
        closeGuide()
        if (screen == Screen.WELCOME && knowsPilot) openChoice()
    }

    fun frame(dtSeconds: Float, now: Long = System.currentTimeMillis()) {
        // While the phone stalls nobody can read, so messages wait for the picture.
        val stalled = (now - nowMs - STALL_MS).coerceIn(0L, NOTICE_MS)
        noticeUntilMs += stalled
        capturedUntilMs += stalled
        nowMs = now
        val age = remoteAtMs?.let { now - it }
        val choice = Controls.choose(if (remoteAtMs != null) liveRemote else null, age, touch, controller.axes)
        pace = choice.pace
        shown = choice.axes
        if (controllerOpen && choice.origin != StickOrigin.TOUCH) controller.watch(choice.axes)
        if (now >= capturedUntilMs) captured = null
        remoteKeys.frame(now, choice.axes.wheel)
        guide?.let {
            sound.rpm = 0f
            sound.air = 0f
            sound.rain = false
            return it.frame(dtSeconds.coerceIn(0f, 0.1f), liveRemote, mode)
        }
        if (screen != Screen.FLIGHT || !paused) lifeSeconds += dtSeconds.coerceIn(0f, 0.05f)
        if (screen != Screen.FLIGHT || paused) return
        meetOthers()
        if (filming) filmSeconds += dtSeconds
        val sticks = Controls.command(choice.axes)
        val dt = dtSeconds.coerceIn(0f, 0.05f)
        if (now >= noticeUntilMs) notice = null
        stickBuf.set(
            sticks.pitch.toDouble(),
            sticks.roll.toDouble(),
            sticks.climb.toDouble(),
            sticks.yaw.toDouble(),
        )
        if (landMenu && (stickBuf.moved() || now >= landMenuUntilMs || stage == Stage.CRASHED)) landMenu = false
        val wheel = Aircraft.shape(sticks.wheel)
        if (remoteKeys.zooms) {
            // Fn is held, so the dial zooms instead.
            zoomTo = (zoomTo * exp(wheel * ZOOM_RATE * dt)).coerceIn(1f, MOST_ZOOM)
        } else {
            if (wheel != 0f) gimbalGoal = null
            gimbalDeg = (gimbalDeg + wheel * Aircraft.GIMBAL_RATE_DEG * dt).coerceIn(LOWEST_GIMBAL_DEG, 0f)
        }
        gimbalGoal?.let { goal ->
            val step = SWING_RATE_DEG * dt
            gimbalDeg += (goal - gimbalDeg).coerceIn(-step, step)
            if (gimbalDeg == goal || autoShot != null) gimbalGoal = null
        }
        zoom += (zoomTo - zoom) * (1f - exp(-dt / ZOOM_S))
        blink = (blink - dt / BLINK_S).coerceAtLeast(0f)
        val descend = stickBuf.throttle < -FIRM_STICK
        val before = spot()
        handsOff = !stickBuf.moved()
        if (activity == Activity.SCHOOL && stage == Stage.FLYING && !returnHome) {
            lesson.feel(dt.toDouble(), stickBuf.pitch, stickBuf.roll, stickBuf.throttle, stickBuf.yaw)
            jolts = lesson.jolts
        }
        steer(dt.toDouble())
        simulator.step(dt.toDouble(), stickBuf)
        when (stage) {
            Stage.PARKED -> Unit
            Stage.CRASHED -> {
                fall.step(dt.toDouble())
                if (fall.settled) endFlight()
            }
            else -> follow(dt.toDouble(), descend, before)
        }
        publish(dt.toDouble())
        sound.rpm = if (simulator.crash == null) simulator.state.rpm.toFloat() else 0f
        sound.rain = weatherNow == Weather.RAIN
        sound.air = if (simulator.crash == null && !simulator.onGround) simulator.airSpeed.toFloat() else 0f
    }

    /** The traffic around the drone. People on foot step aside in time, but the pilot hears about it. */
    private fun meetOthers() {
        val here = spot()
        simulator.moving = if (here.y - simulator.landsAt < TRAFFIC_HEIGHT) life.solids(lifeSeconds, here.x, here.z) else emptyList()
        meetPerson(here)
        if (stage != Stage.FLYING || notice != null || remark != null || nowMs < peopleUntilMs) return
        if (!life.isTooCloseToPeople(lifeSeconds, here)) return
        peopleUntilMs = nowMs + PEOPLE_MS
        say(TOO_CLOSE)
    }

    /** Bumping into somebody hurts nobody: the drone bounces off, and they say what they think of it. */
    private fun meetPerson(here: Spot) {
        val last = bump
        if (last != null && lifeSeconds - last.at > REMARK_S) remark = null
        if (simulator.onGround || simulator.crash != null || stage == Stage.PARKED) return
        val hit = life.bumped(lifeSeconds, here) ?: return
        bounceOff(hit)
        // Whoever keeps pushing hears one line at a time.
        if (last != null && lifeSeconds - last.at < BETWEEN_REMARKS_S) return
        val lines = if (last?.who == hit.who && lifeSeconds - last.at < AGAIN_S) AgainLines else BumpLines
        remark = (lines - setOfNotNull(lastRemark)).random().also { lastRemark = it }
        bump = hit
        // They say it themselves now.
        if (notice == TOO_CLOSE) notice = null
        buzz(Buzz.LAND)
    }

    private fun bounceOff(hit: Bump) {
        val state = simulator.state
        val away = if (hypot(hit.east, hit.north) > 0.05f) atan2(hit.east, hit.north).toDouble() else Math.toRadians(state.psi)
        val speed = (hypot(state.vx, state.vy) * 0.4).coerceIn(1.2, 3.0)
        // Straight back if there is room, or else to a side, so that the bounce is not what breaks the drone.
        val way = listOf(0.0, 0.8, -0.8, 1.6, -1.6).map { away + it }.firstOrNull {
            simulator.isClear(state.x + sin(it) * BOUNCE_ROOM, state.y + cos(it) * BOUNCE_ROOM, state.z, room = 0.3)
        }
        val along = if (way == null) 0.0 else speed
        simulator.bounce(sin(way ?: 0.0) * along, cos(way ?: 0.0) * along, if (hit.over || way == null) 1.5 else 0.5)
    }

    /** What somebody says now, and the spot over their head. */
    internal val spoken: Pair<String, Spot>?
        get() {
            val text = remark ?: return null
            return text to life.overHead(bump?.who ?: return null, lifeSeconds)
        }

    /** What moves on the map by itself, as seen from [eye]. From high above it would only be dots. */
    internal fun lifeAround(eye: AircraftState): List<Pose> =
        if (mapOpen) emptyList() else life.poses(lifeSeconds, Spot(eye.x, eye.y, eye.z), if (screen == Screen.FLIGHT) spot() else null, zoom, bump)

    private fun spot() = Spot(simulator.state.x.toFloat(), simulator.state.z.toFloat(), simulator.state.y.toFloat())

    /** Hands the sticks to whoever is flying: the pilot, the takeoff, the return or the landing. */
    private fun steer(dt: Double) {
        when (stage) {
            Stage.PARKED -> {
                if (abs(stickBuf.throttle) < SMALL_STICK) stickRested = true
                if (stickRested && stickBuf.throttle > FIRM_STICK) if (canKeepFlying) keepGoing() else takeOff()
                stickBuf.clear()
            }
            Stage.TAKING_OFF -> {
                val pilotTakesOver = stickBuf.throttle < -SMALL_STICK ||
                    (simulator.state.clearance > LIFTED && stickBuf.moved())
                if (pilotTakesOver || !PadPilot.takeOff(simulator.state, physicsParams, stickBuf)) stage = Stage.FLYING
            }
            Stage.FLYING -> if (trouble == Trouble.SIGNAL) {
                stickBuf.clear()
                beepEvery(1.0, dt)
                secondsLost += dt
                if (!returnHome && secondsLost > SIGNAL_S) startReturn()
                if (returnHome) homeSticks()
            } else if (returnHome) homeSticks() else if (braking) brakeSticks() else shotPilot?.let { flyShot(it, dt) }
            Stage.LANDING -> if (landsHere && stickBuf.throttle > FIRM_STICK) stopLanding() else PadPilot.land(simulator.state, physicsParams, stickBuf)
            Stage.CRASHED -> stickBuf.clear()
        }
    }

    /** Stops the drone, whatever the sticks say, until they have been let go and the drone hangs still. */
    private fun brakeSticks() {
        val moved = stickBuf.moved()
        if (!moved) brakeRested = true else if (brakeRested) braking = false
        if (!braking) return
        val state = simulator.state
        if (brakeRested && hypot(hypot(state.vx, state.vy), state.vz) < STILL_SPEED) braking = false
        stopSticks(stickBuf, state, coasts())
    }

    private fun coasts() = physicsMode == PhysicsMode.ATTI || trouble == Trouble.GPS || simulator.state.attiFallback

    private fun flyShot(pilot: ShotPilot, dt: Double) {
        if (stickBuf.moved()) return stopShot()
        val state = simulator.state
        // The way was free when it was planned. This is for a gust that nobody planned.
        if (!simulator.isClear(state.x + state.vx * LOOK_AHEAD_S, state.y + state.vy * LOOK_AHEAD_S, state.z + state.vz * LOOK_AHEAD_S, room = 0.5)) {
            stickBuf.clear()
            stopShot()
            return say("Shot stopped. That was getting close.")
        }
        gimbalDeg = pilot.steer(dt, simulator.state, physicsParams, gimbalDeg, stickBuf)
        shotSeconds = ceil(pilot.path.seconds - pilot.time).toInt().coerceAtLeast(0)
        if (!pilot.done) return
        stickBuf.clear()
        stopShot()
    }

    fun toggleShotMenu() {
        shotMenu = !shotMenu && canShoot
    }

    /** Automatic shots belong to free flights. In a lesson or a race the pilot flies. */
    val canShoot: Boolean
        get() = activity == Activity.FREE && stage == Stage.FLYING && !returnHome && summary == null

    /** Flies around whatever is in the middle of the drone's camera, and films it. */
    fun startShot(shot: AutoShot) {
        shotMenu = false
        if (!canShoot || autoShot != null) return
        if (physicsMode == PhysicsMode.ATTI) return say("Automatic shots need position hold. Turn off ATTI mode in the settings.")
        val state = simulator.state
        val subject = ShotPath.subject(
            Place(state.x, state.y, state.z), aircraft.yawDeg.toDouble(), gimbalDeg.toDouble(), simulator.obstacles, simulator.ground,
        ) ?: return say("Point the camera at a house, a tree or the ground first, no more than 60 m away.")
        val circles = shot == AutoShot.CIRCLE || shot == AutoShot.SPIRAL
        if (circles && hypot(subject.east - state.x, subject.north - state.y) < ShotPath.NEAREST) {
            return say("Too close to fly around that. Back off a little.")
        }
        val path = ShotPath.plan(shot, subject, state, physicsParams, ::hasShotRoom)
            ?: return say("Something is in the way of that shot. Fly higher or farther off.")
        notice = null
        shotPilot = ShotPilot(path)
        shotSeconds = ceil(path.seconds).toInt()
        autoShot = shot
        shotFilms = !filming
        if (shotFilms) startFilm()
    }

    /** In a gust the drone leaves its path by up to a meter and a half. */
    private fun hasShotRoom(at: Place): Boolean = SHOT_SIDES.all { (east, north, up) ->
        simulator.isClear(at.east + east, at.north + north, at.up + up, room = SHOT_ROOM)
    }

    /** Also when the pilot takes over. The film so far is kept. */
    fun stopShot() {
        if (autoShot == null) return
        shotPilot = null
        autoShot = null
        if (shotFilms) stopFilm()
        shotFilms = false
    }

    internal fun selectCapture(next: Capture) {
        if (!filming) capture = next
    }

    /** Takes a photo, or starts or ends a video. */
    fun pressShutter() {
        if (screen != Screen.FLIGHT || paused || summary != null) return
        buzz(Buzz.CLICK)
        if (filming) return stopFilm()
        sound.cue(Cue.SHUTTER)
        if (capture == Capture.VIDEO) return startFilm()
        blink = 1f
        photosAsked++
    }

    private fun startFilm() {
        filmSeconds = 0f
        filming = true
    }

    fun stopFilm() {
        filming = false
    }

    internal fun onCaptured(text: String, uri: Uri?, film: Boolean = false) {
        captured = Captured(text, uri, film)
        capturedUntilMs = nowMs + NOTICE_MS
    }

    /** From 1 to 2 to 4 and back, as far as the camera of a Mini 2 goes. */
    fun nextZoom() {
        zoomTo = if (zoomTo >= MOST_ZOOM) 1f else if (zoomTo >= 2f) MOST_ZOOM else 2f
    }

    private fun Sticks.moved(): Boolean = maxOf(abs(pitch), abs(roll), abs(throttle), abs(yaw)) > SMALL_STICK

    /** Battery, the flight's numbers, and whether the flight is over. */
    private fun follow(dt: Double, descend: Boolean, before: Spot) {
        battery.drain(dt, simulator.state, physicsParams)
        log.add(dt, simulator.state)
        if (simulator.crash != null) {
            fall.start(simulator.state.z, simulator.landsAt)
            stage = Stage.CRASHED
            // The film rolls on, because a crash is worth seeing twice.
            shotFilms = false
            stopShot()
            returnHome = false
            returnsInSeconds = null
            landsHere = false
            notice = null
            sound.cue(Cue.CRASH)
            buzz(Buzz.CRASH)
            return
        }
        if ((activity == Activity.GATES || activity == Activity.DAILY && !race.done) && !simulator.onGround && flyGates(dt, before)) return
        if (activity == Activity.SCHOOL && flyLesson(dt)) return
        if (stage == Stage.TAKING_OFF) return
        if (!simulator.onGround) airborne = true else if (airborne) touchDown()
        secondsOnGround = if (simulator.onGround) secondsOnGround + dt else 0.0
        val lands = activity == Activity.LANDING || activity == Activity.DAILY && race.done
        if (lands && secondsOnGround > STANDS_S && landOnTarget()) return
        // Next to a target, the pilot gets a moment to lift off and try again.
        val school = activity == Activity.SCHOOL
        val missed = (lands || school) && stage == Stage.FLYING && !returnHome
        if (missed && secondsOnGround > STANDS_S) {
            say(if (school) "Not done yet. Lift off and carry on." else "Not on the target. Lift off and try again.")
        }
        val wait = if (!missed && (descend || returnHome || stage == Stage.LANDING)) MOTORS_STOP_S else MOTORS_IDLE_S
        if (secondsOnGround > wait) {
            simulator.stopMotors()
            endFlight()
        } else if (!simulator.onGround) {
            watchBattery(dt)
        }
    }

    private fun touchDown() {
        airborne = false
        landMenu = false
        buzz(Buzz.LAND)
        // On a target, or next to one, the flight goes on. Only a free flight ends with this landing.
        if (landsHere && activity != Activity.FREE && activity != Activity.GATES) {
            landsHere = false
            stage = Stage.FLYING
        }
    }

    /** True when that was the last gate. */
    private fun flyGates(dt: Double, before: Spot): Boolean {
        val passed = race.fly(dt, before, spot())
        raceSeconds = race.seconds.toFloat()
        recorder.add(raceSeconds, spot(), aircraft.yawDeg)
        if (!passed) return false
        recorder.gate(raceSeconds)
        split = rival?.gateSeconds?.getOrNull(nextGoal)?.let { raceSeconds - it }
        nextGoal = race.next
        val ends = race.done && activity == Activity.GATES
        sound.cue(if (ends) Cue.FINISH else Cue.GOOD)
        if (race.done) keepTrack()
        if (ends) endFlight() else if (race.done) say("All gates in ${raceClock(raceSeconds)}. Now land on the pad.")
        return ends
    }

    /** The next race is against this one, if it was quicker than the one before. */
    private fun keepTrack() {
        val track = recorder.track() ?: return
        if (track.seconds < (rival?.seconds ?: Float.MAX_VALUE)) tracks.save(trackName, trackDay, track)
    }

    private val trackName: String
        get() = if (activity == Activity.DAILY) "daily" else "gates_${map.name}"
    private val trackDay: Long
        get() = if (activity == Activity.DAILY) daily.day.toEpochDay() else 0L

    /** The pilot's own best race so far, flying along. Null when there is none, and next to the camera. */
    internal fun ghostFor(eye: AircraftState): AircraftState? {
        if (!ghosts || screen != Screen.FLIGHT || mapOpen || race.done || stage == Stage.PARKED || stage == Stage.CRASHED) return null
        val then = rival?.at(race.seconds.toFloat()) ?: return null
        if (then.at.distance(eye.x, eye.y, eye.z) < GHOST_ROOM) return null
        return AircraftState.start().copy(x = then.at.x, y = then.at.y, z = then.at.z, yawDeg = then.yawDeg)
    }

    /** True when that was the end of the lesson, and while the drone stands on a target it has landed on. */
    private fun flyLesson(dt: Double): Boolean {
        val passed = lesson.fly(dt, LessonView(spot(), aircraft.yawDeg, gimbalDeg, secondsOnGround > STANDS_S, handsOff))
        raceSeconds = lesson.seconds.toFloat()
        lessonHint = lesson.hint
        if (!passed) return standsOnTarget
        nextGoal = lesson.next
        meet(if (lesson.done) null else mission.troubles[nextGoal])
        notice = null
        standsOnTarget = secondsOnGround > STANDS_S
        sound.cue(if (lesson.done) Cue.FINISH else Cue.GOOD)
        if (lesson.done) {
            if (standsOnTarget) simulator.stopMotors()
            endFlight()
        }
        return lesson.done || standsOnTarget
    }

    /** True while the drone stands on a target. The motors stay on, unless it was the last one. */
    /** Something goes wrong, or is over. */
    private fun meet(next: Trouble?) {
        if (next == trouble) return
        trouble = next
        secondsLost = 0.0
        loadParams()
        if (next == null) return
        returnHome = false
        if (landsHere) stopLanding()
        sound.cue(Cue.BEEP)
        buzz(Buzz.WARN)
        if (next == Trouble.BATTERY) {
            battery.fill(FAULT_CHARGE)
            // The way home is longer than this charge, so the drone does not offer it.
            pilotKeepsFlying = true
            saidLow = true
        }
    }

    private fun landOnTarget(): Boolean {
        if (standsOnTarget) return true
        val points = landings.land(spot()) ?: return false
        standsOnTarget = true
        landingPoints = landings.points
        nextGoal = (if (activity == Activity.DAILY) race.gates.size else 0) + landings.next
        sound.cue(if (landings.done) Cue.FINISH else Cue.GOOD)
        if (landings.done) {
            simulator.stopMotors()
            endFlight()
        } else {
            say("$points points. Push the left stick up and fly to the next target.")
        }
        return true
    }

    private fun beepEvery(seconds: Double, dt: Double) {
        secondsToBeep -= dt
        if (secondsToBeep > 0.0) return
        secondsToBeep = seconds
        sound.cue(Cue.BEEP)
    }

    private fun watchBattery(dt: Double) {
        standsOnTarget = false
        val state = simulator.state
        val left = battery.charge
        if (left <= Battery.LOW) beepEvery(if (stage == Stage.LANDING && !landsHere || returnsInSeconds != null) 1.0 else 4.0, dt)
        if (stage == Stage.LANDING && !landsHere) return
        // A drone on its way home may use the reserve.
        val spare = if (returnHome) RETURN_MAY_USE else 0.0
        if (left <= Battery.neededToLand(state.clearance, physicsParams) - spare) {
            returnHome = false
            returnsInSeconds = null
            stopShot()
            landsHere = false
            landMenu = false
            stage = Stage.LANDING
            buzz(Buzz.WARN)
            return
        }
        if (left <= Battery.LOW && !saidLow) {
            saidLow = true
            buzz(Buzz.WARN)
            if (!returnHome && !landsHere) say("Battery low. Head back to the pad.")
        }
        val toHome = hypot(state.x - PAD_EAST, state.y - PAD_NORTH)
        if (returnHome || landsHere || pilotKeepsFlying || left > Battery.neededForReturn(toHome, state.z, physicsParams)) {
            returnsInSeconds = null
            return
        }
        secondsToReturn = if (returnsInSeconds == null) RETURN_COUNTDOWN_S else secondsToReturn - dt
        if (secondsToReturn > 0.0) {
            returnsInSeconds = ceil(secondsToReturn).toInt()
        } else {
            // Whoever stops this return wants to fly on.
            pilotKeepsFlying = true
            startReturn()
        }
    }

    private fun endFlight() {
        stage = Stage.PARKED
        stopShot()
        stopFilm()
        stickRested = false
        returnHome = false
        returnsInSeconds = null
        landsHere = false
        landMenu = false
        notice = null
        val used = (if (activity == Activity.SCHOOL) mission.charge else 1.0) - battery.charge
        val ended = log.summary(used, simulator.crash, prefs.getFloat(LONGEST, 0f))
            .copy(challenge = challengeResult(), lesson = lessonResult())
        dailyResult = dailyResult()
        summary = ended
        if (ended.isLongest) prefs.edit().putFloat(LONGEST, ended.longestSeconds).apply()
    }

    /** Only a race or landing run that was finished counts, and the best one of each map is kept. */
    private fun challengeResult(): ChallengeResult? {
        val value = when {
            activity == Activity.GATES && race.done -> race.seconds.toFloat()
            activity == Activity.LANDING && landings.done -> landings.points.toFloat()
            else -> return null
        }
        val key = bestKey(activity)
        val before = prefs.getFloat(key, -1f)
        val isBest = before < 0f || if (activity == Activity.GATES) value < before else value > before
        if (isBest) prefs.edit().putFloat(key, value).apply()
        return ChallengeResult(activity, value, if (isBest) value else before, isBest)
    }

    /** Today's best score stays, and the days in a row with a finished flight are counted. */
    private fun dailyResult(): DailyResult? {
        if (activity != Activity.DAILY || !landings.done) return null
        val seconds = race.seconds.toFloat()
        val score = daily.score(seconds, landings.points)
        val today = daily.day.toEpochDay()
        val last = prefs.getLong(DAILY_DAY, -1L)
        val before = if (last == today) prefs.getInt(DAILY_BEST, 0) else 0
        val streak = when (last) {
            today -> prefs.getInt(DAILY_STREAK, 1)
            today - 1 -> prefs.getInt(DAILY_STREAK, 0) + 1
            else -> 1
        }
        val edit = prefs.edit().putLong(DAILY_DAY, today).putInt(DAILY_STREAK, streak)
        if (score > before) edit.putInt(DAILY_BEST, score)
        edit.apply()
        return DailyResult(daily, score, seconds, landings.points, best = maxOf(score, before), isBest = score > before, streak = streak)
    }

    /** Today's best score, or null before the first finished flight of the day. */
    internal val dailyBest: Int?
        get() = prefs.getInt(DAILY_BEST, 0).takeIf { it > 0 && prefs.getLong(DAILY_DAY, -1L) == daily.day.toEpochDay() }

    /** Days in a row, up to today or yesterday. */
    internal val dailyStreak: Int
        get() = if (daily.day.toEpochDay() - prefs.getLong(DAILY_DAY, -9L) in 0L..1L) prefs.getInt(DAILY_STREAK, 0) else 0

    /** Keeps the most stars a lesson has brought. The tutorial only remembers that it was finished. */
    private fun lessonResult(): LessonResult? {
        if (activity != Activity.SCHOOL) return null
        val flown = mission
        val result = LessonResult(
            title = flown.title,
            finished = lesson.done,
            graded = flown.graded,
            inTime = lesson.seconds <= flown.par,
            fine = if (flown.finesse == Finesse.SMOOTH) lesson.jolts <= LessonRun.MOST_JOLTS else lesson.widest <= LessonRun.CLOSE,
            best = 0,
        )
        if (!result.finished) return result.copy(best = starsOf(flown))
        val shut = Mission.entries.filter { !isOpen(it) }
        val edit = prefs.edit().putBoolean(Progress.doneKey(flown), true)
        if (result.stars > starsOf(flown)) edit.putInt(Progress.starKey(flown), result.stars)
        edit.apply()
        return result.copy(best = starsOf(flown), opened = shut.filter(::isOpen).map { it.title })
    }

    internal fun starsOf(mission: Mission): Int = prefs.getInt(Progress.starKey(mission), 0)
    internal fun isDone(mission: Mission): Boolean = prefs.getBoolean(Progress.doneKey(mission), false)
    internal fun isOpen(mission: Mission): Boolean = starCount() >= mission.needs

    /** All the stars of the flight school so far. */
    fun starCount(): Int = Mission.entries.sumOf(::starsOf)

    /** What to fly after this one: the next one that is open and not finished, or null when there is none. */
    internal fun nextMission(): Mission? {
        val from = mission.ordinal
        val order = Mission.entries.drop(from + 1) + Mission.entries.take(from)
        return order.firstOrNull { isOpen(it) && !isDone(it) }
    }

    /** Stars and best results as text, for a file. */
    fun progress(): String = Progress.write(prefs.all.orEmpty())

    /** Adds what is better in this text to what is here. False when it is something else. */
    fun addProgress(text: String): Boolean {
        val better = Progress.merge(text, prefs.all.orEmpty()) ?: return false
        val edit = prefs.edit()
        for ((key, value) in better) when (value) {
            is Int -> edit.putInt(key, value)
            is Float -> edit.putFloat(key, value)
            is Boolean -> edit.putBoolean(key, value)
        }
        edit.apply()
        return true
    }

    private fun bestKey(activity: Activity) = Progress.bestKey(activity, map)

    /** The best time or points on this map so far. */
    fun best(activity: Activity): Float? = prefs.getFloat(bestKey(activity), -1f).takeIf { it >= 0f }

    private fun say(text: String) {
        notice = text
        noticeUntilMs = nowMs + NOTICE_MS
    }

    /** Starts the motors and rises to a hover. The pilot can take over on the way. */
    fun takeOff() {
        if (screen != Screen.FLIGHT || stage != Stage.PARKED || summary != null) return
        simulator.startMotors()
        secondsOnGround = 0.0
        stage = Stage.TAKING_OFF
    }

    /** After a landing the flight can go on from right there, unless something was finished or broken. */
    val canKeepFlying: Boolean
        get() {
            val ended = summary ?: return false
            if (ended.crash != null || ended.challenge != null || ended.lesson?.finished == true || dailyResult != null) return false
            return !needsBattery || activity == Activity.FREE
        }

    /** The charge is too low to go on with. */
    val needsBattery: Boolean
        get() = battery.charge <= Battery.LOW

    /** Takes off again from where the drone has landed. An almost empty battery is swapped first. */
    fun keepGoing() {
        if (!canKeepFlying) return
        if (needsBattery) {
            battery.fill()
            log.clear()
            saidLow = false
            pilotKeepsFlying = false
        }
        summary = null
        takeOff()
    }

    /** Cancels the return that a low battery is about to start. It does not ask again on this flight. */
    fun keepFlying() {
        pilotKeepsFlying = true
        returnsInSeconds = null
    }

    fun openChoice() {
        meetToday()
        reset()
        screen = Screen.CHOOSE
    }

    /** A new day brings a new challenge, but never in the middle of a flight. */
    private fun meetToday() {
        val next = Daily.of(today())
        if (next === daily) return
        daily = next
        if (activity == Activity.DAILY) useScene()
    }

    fun selectGhosts(on: Boolean) {
        ghosts = on
        prefs.edit().putBoolean(GHOSTS, on).apply()
    }

    /** The pilot's answer to whether flying is new. Beginners go straight to their first lesson. */
    fun meetPilot(isNew: Boolean) {
        knowsPilot = true
        prefs.edit().putBoolean(KNOWS_PILOT, true).apply()
        if (!isNew) return openChoice()
        selectActivity(Activity.SCHOOL)
        selectMission(Mission.TUTORIAL)
        openFlight()
    }

    internal fun selectMission(next: Mission) {
        if (!isOpen(next)) return
        mission = next
        useScene()
        simulator.reset()
        park()
    }

    /** The map and wind that the flight brings along, or else the pilot's own. */
    private fun useScene() {
        val wanted = when (activity) {
            Activity.SCHOOL -> mission.map
            Activity.DAILY -> daily.map
            else -> saved("map", FlightMap.NEIGHBOURHOOD)
        }
        if (wanted != map) {
            map = wanted
            useWorld()
        }
        windNow.applyTo(physicsParams)
    }

    /** Opens the map in place of the picture, or closes it. The flight waits. */
    fun toggleMap() {
        mapOpen = !mapOpen && screen == Screen.FLIGHT
        if (mapOpen) sidebarOpen = false
    }

    /** Freezes the flight and asks what is next, so a stray tap on the house ends nothing. */
    fun openHomeMenu() {
        if (screen != Screen.FLIGHT) return
        sidebarOpen = false
        mapOpen = false
        homeMenu = true
    }

    fun closeHomeMenu() {
        homeMenu = false
    }

    /** Ends the flight and goes back to the first screen. */
    fun leaveToWelcome() {
        reset()
        openWelcome()
    }

    fun openWelcome() {
        screen = Screen.WELCOME
    }

    fun openFlight() {
        reset()
        screen = Screen.FLIGHT
    }

    fun namePilot(name: String) {
        val tidy = name.trim().take(MAX_NAME)
        if (tidy == pilot) return
        pilot = tidy
        prefs.edit().putString(PILOT, tidy).apply()
    }

    fun onVisible() {
        onScreen = true
    }

    /** The app went out of sight, so a drone in the air has to wait. */
    fun onHidden() {
        onScreen = false
        // Not while flying, because nothing is saved then.
        if (hadRemote) prefs.edit().putBoolean(HAD_REMOTE, true).apply()
        if (speedRun != null) closeSpeedTest()
        controller.rest()
        stopFilm()
        if (screen == Screen.FLIGHT && stage != Stage.PARKED && !paused) openSidebar()
    }

    /** Points the camera, from 0 at the horizon to −90 straight down. */
    fun tiltCamera(degrees: Float) {
        // An automatic shot keeps the camera on what it films.
        if (autoShot != null) return
        gimbalGoal = null
        gimbalDeg = degrees.coerceIn(LOWEST_GIMBAL_DEG, 0f)
        publish(0.0)
    }

    fun onTouch(axes: Axes) {
        if (!remoteDriving) touch = axes
    }

    fun onRemoteMode(next: SpeedMode) {
        mode = next
        if (physicsMode == PhysicsMode.ATTI) return
        val mapped = physicsOf(next)
        if (mapped != physicsMode) applyPreset(mapped)
    }

    fun selectMode(next: SpeedMode) {
        if (remoteDriving) return
        mode = next
        if (physicsMode == PhysicsMode.ATTI) return
        val mapped = physicsOf(next)
        if (mapped != physicsMode) applyPreset(mapped)
    }

    /** ATTI has no position hold: the drone coasts and drifts with the wind until the pilot stops it. */
    fun allowCoasting(on: Boolean) {
        applyPreset(if (on) PhysicsMode.ATTI else physicsOf(mode))
    }

    fun selectWind(next: Wind) {
        wind = next
        windNow.applyTo(physicsParams)
        save("wind", next)
    }

    fun selectStickFeel(next: StickFeel) {
        stickFeel = next
        loadParams()
        save("stick_feel", next)
    }

    internal fun selectUnits(next: Units) {
        units = next
        save("units", next)
    }

    internal fun selectStickSize(next: StickSize) {
        stickSize = next
        save("stick_size", next)
    }

    internal fun selectGraphics(next: Graphics) {
        graphics = next
        save("graphics", next)
    }

    fun startSpeedTest() {
        sidebarOpen = false
        speedResults = null
        speedRun = SpeedRun()
    }

    internal fun onTestPicture(gapMs: Float, chipMs: Float?) {
        val run = speedRun ?: return
        run.frame(gapMs, chipMs)
        if (!run.done) return
        speedResults = run.results
        speedRun = null
    }

    /** Back to the settings, where the test began, so that a flight does not go on by itself. */
    fun closeSpeedTest() {
        speedRun = null
        speedResults = null
        if (screen == Screen.FLIGHT) openSidebar()
    }

    internal fun selectLight(next: Daylight) {
        light = next
        save("light", next)
    }

    internal fun selectWeather(next: Weather) {
        weather = next
        save("weather", next)
    }

    internal fun selectView(next: ViewFrom) {
        viewFrom = next
        chase.reset(aircraft.yawDeg)
        publish(0.0)
        save("view", next)
    }

    fun selectLoudness(next: Loudness) {
        loudness = next
        sound.loudness = next
        save("sound", next)
    }

    fun selectVibration(on: Boolean) {
        vibrates = on
        prefs.edit().putBoolean(VIBRATES, on).apply()
        // So that the pilot feels what was switched on.
        buzz(Buzz.LAND)
    }

    internal fun buzz(what: Buzz) {
        if (vibrates && onScreen) onBuzz(what)
    }

    fun selectActivity(next: Activity) {
        if (next == activity) return
        daily = Daily.of(today())
        activity = next
        save("activity", next)
        if (next == Activity.SCHOOL) mission = Mission.entries.firstOrNull { isOpen(it) && !isDone(it) } ?: Mission.TUTORIAL
        useScene()
        reset()
    }

    private fun save(key: String, value: Enum<*>) = prefs.edit().putString(key, value.name).apply()

    private inline fun <reified T : Enum<T>> saved(key: String, fallback: T): T {
        val name = prefs.getString(key, null)
        return enumValues<T>().firstOrNull { it.name == name } ?: fallback
    }

    /** Knows a press from a hold, and one press of Fn from two. */
    private val remoteKeys = RemoteKeys(
        press = ::pressRemote,
        hold = { if (screen == Screen.FLIGHT && !paused) goHome() },
        waitsForTwo = { controller.learning is Learning.Button || controller.remoteButtons[RemoteButton.FN_TWICE] != null },
    )

    /** A button of the DJI remote went down or up. */
    fun onRemoteButton(code: Int, down: Boolean, bits: Int = 0) {
        controller.saw(code, bits)
        guide?.let {
            if (down && it.tries) buzz(Buzz.TICK)
            return it.button(code, down, bits)
        }
        if (down) remoteKeys.down(code, nowMs) else remoteKeys.up(code, nowMs)
    }

    /** The pilot picks what the remote's buttons do. */
    private fun pressRemote(code: Int) {
        val job = controller.press(code)
        controller.release(code)
        if (!controllerOpen) act(job)
    }

    /** A gamepad came, or with null the last one went. */
    fun onPad(next: Pad?) {
        if (next != null) return controller.plug(next)
        if (controller.pad == null) return
        val flying = stage == Stage.FLYING && screen == Screen.FLIGHT
        controller.unplug()
        if (flying) say("The controller is gone. The sticks on the screen fly now.")
    }

    /** True when the flight takes the sticks. On the other screens Android moves the selection with them. */
    fun onPadMove(values: Map<Int, Float>): Boolean {
        controller.move(values)
        return controllerOpen || (screen == Screen.FLIGHT && !paused)
    }

    /** True when Yard takes the press. The rest is Android's, which moves through the menus with it. */
    fun onPadKey(code: Int, down: Boolean): Boolean {
        if (!down) {
            controller.release(code)
            return false
        }
        val job = controller.press(code)
        return controllerOpen || act(job)
    }

    /** The button that opened a menu closes it again. All others do nothing here while a menu is open. */
    private fun act(job: PadJob?): Boolean {
        if (screen != Screen.FLIGHT) return false
        if (testingSpeed || guide != null) return true
        if (paused) {
            when {
                homeMenu && job == PadJob.MENU -> closeHomeMenu()
                mapOpen && job == PadJob.MAP -> toggleMap()
                sidebarOpen && job == PadJob.SETTINGS -> closeSidebar()
                else -> return false
            }
            return true
        }
        if (job != null) perform(job)
        if (job != null && job != PadJob.PHOTO && job != PadJob.TILT_UP && job != PadJob.TILT_DOWN) buzz(Buzz.TICK)
        return true
    }

    private fun perform(job: PadJob) {
        when (job) {
            PadJob.TAKE_OFF -> when {
                canKeepFlying -> keepGoing()
                summary != null -> reset()
                stage == Stage.PARKED -> takeOff()
                else -> toggleReturnHome()
            }
            PadJob.LAND -> if (landsHere) stopLanding() else landHere()
            PadJob.BRAKE -> brake()
            PadJob.LEVEL -> swingCamera()
            PadJob.PHOTO -> pressShutter()
            PadJob.CAPTURE -> selectCapture(if (capture == Capture.PHOTO) Capture.VIDEO else Capture.PHOTO)
            PadJob.ZOOM -> nextZoom()
            PadJob.SLOWER -> SpeedMode.entries.getOrNull(mode.ordinal - 1)?.let(::selectMode)
            PadJob.FASTER -> SpeedMode.entries.getOrNull(mode.ordinal + 1)?.let(::selectMode)
            // These two count for as long as they are held. See PadSetup.read.
            PadJob.TILT_UP, PadJob.TILT_DOWN -> Unit
            PadJob.VIEW -> selectView(if (viewFrom == ViewFrom.CAMERA) ViewFrom.BEHIND else ViewFrom.CAMERA)
            PadJob.MAP -> toggleMap()
            PadJob.MENU -> openHomeMenu()
            PadJob.SETTINGS -> openSidebar()
            PadJob.START_AGAIN -> reset()
        }
    }

    fun openController() {
        controller.clearTest()
        controllerOpen = true
    }

    fun closeController() {
        controller.stopLearning()
        controllerOpen = false
    }

    fun toggleReturnHome() {
        if (returnHome && trouble != Trouble.SIGNAL) returnHome = false else goHome()
    }

    private fun goHome() {
        if (returnHome || trouble == Trouble.SIGNAL) return
        if (trouble == Trouble.GPS) return say("No GPS, so the drone cannot find the way home. Fly it by hand.")
        startReturn()
    }

    /** Opens or closes the choice between landing here and flying home. It goes away by itself. */
    fun toggleLandMenu() {
        landMenu = !landMenu && canLand
        landMenuUntilMs = nowMs + LAND_MENU_MS
    }

    fun closeLandMenu() {
        landMenu = false
    }

    private val canLand: Boolean
        get() = !simulator.onGround && (stage == Stage.FLYING || stage == Stage.TAKING_OFF) && trouble != Trouble.SIGNAL

    /** Straight down, wherever the drone is. The right stick still moves it, and the left stick up stops it. */
    fun landHere() {
        landMenu = false
        if (!canLand) return
        if (simulator.ground.isWater(simulator.state.x, simulator.state.y)) return say("That is water. Fly over dry land first.")
        stopShot()
        returnHome = false
        returnsInSeconds = null
        braking = false
        notice = null
        landsHere = true
        stage = Stage.LANDING
    }

    fun stopLanding() {
        if (!landsHere) return
        landsHere = false
        stage = Stage.FLYING
    }

    /** Stops whatever the drone is doing by itself, and the drone too. */
    private fun brake() {
        if (simulator.onGround || trouble == Trouble.SIGNAL) return
        if (returnsInSeconds != null) keepFlying()
        returnHome = false
        stopLanding()
        stopShot()
        if (stage == Stage.TAKING_OFF) stage = Stage.FLYING
        if (stage != Stage.FLYING) return
        braking = true
        brakeRested = false
    }

    /** Straight down, or back to straight ahead. */
    private fun swingCamera() {
        if (autoShot != null) return
        gimbalGoal = if ((gimbalGoal ?: gimbalDeg) > LOWEST_GIMBAL_DEG / 2f) LOWEST_GIMBAL_DEG else 0f
    }

    private fun startReturn() {
        if (simulator.onGround || (stage != Stage.FLYING && stage != Stage.TAKING_OFF && !landsHere)) return
        stopShot()
        landMenu = false
        landsHere = false
        braking = false
        stage = Stage.FLYING
        returnPath.reset()
        notice = null
        returnsInSeconds = null
        returnHome = true
    }

    /** Puts the drone on the pad with a full battery, ready for a new flight. */
    fun reset() {
        simulator.reset()
        park()
        sidebarOpen = false
        mapOpen = false
        homeMenu = false
    }

    private fun useWorld() {
        val world = builtWorld(map)
        simulator.obstacles = world.obstacles
        simulator.ground = world.terrain
        simulator.moving = emptyList()
        life = Life.of(map, activity)
    }

    private fun park() {
        stage = Stage.PARKED
        stopShot()
        stopFilm()
        shotMenu = false
        blink = 0f
        zoom = 1f
        zoomTo = 1f
        stickRested = false
        returnHome = false
        landsHere = false
        landMenu = false
        braking = false
        gimbalGoal = null
        airborne = false
        notice = null
        returnsInSeconds = null
        summary = null
        saidLow = false
        pilotKeepsFlying = false
        battery.fill(if (activity == Activity.SCHOOL) mission.charge else 1.0)
        log.clear()
        flash = 0f
        bump = null
        remark = null
        life = Life.of(map, activity)
        recorder = TrackRecorder()
        rival = if (activity == Activity.GATES || activity == Activity.DAILY) tracks.load(trackName, trackDay, course.gates.size) else null
        split = null
        dailyResult = null
        race = GateRace(course.gates)
        landings = LandingRun(course.targets)
        lesson = LessonRun(if (activity == Activity.SCHOOL) mission.steps else emptyList())
        lessonHint = null
        jolts = 0
        standsOnTarget = false
        meet(null)
        nextGoal = 0
        raceSeconds = 0f
        landingPoints = 0
        gimbalDeg = 0f
        touch = Axes.center()
        chase.reset(0f)
        publish(0.0)
    }

    internal fun selectMap(next: FlightMap) {
        // A lesson belongs to its map, and so does today's challenge.
        if (next == map || setsItsOwnScene) return
        map = next
        save("map", next)
        useWorld()
        simulator.reset()
        park()
    }

    /** Opens the settings sidebar. The flight screen can call this. */
    fun openSidebar() = openSidebar(sideTab)

    internal fun openSidebar(tab: SideTab) {
        sideTab = tab
        mapOpen = false
        homeMenu = false
        sidebarOpen = true
    }

    /** Which part of the settings is open. It stays while the app runs. */
    internal var sideTab by mutableStateOf(SideTab.WORLD)

    /** Closes the settings sidebar. The flight screen can call this. */
    fun closeSidebar() {
        sidebarOpen = false
    }

    /** Opens the sidebar when it is closed, and closes it when it is open. */
    fun toggleSidebar() {
        if (sidebarOpen) closeSidebar() else openSidebar()
    }

    /** On-screen knobs follow the hand. Sideways is reversed for the aircraft only. */
    fun sticksOnScreen(): Axes = when {
        remoteDriving -> liveRemote
        controller.axes != Axes.center() -> controller.axes
        else -> touch
    }

    init {
        loadPhysics()
        map = saved("map", FlightMap.NEIGHBOURHOOD)
        activity = saved("activity", Activity.FREE)
        viewFrom = saved("view", ViewFrom.CAMERA)
        loudness = saved("sound", Loudness.FULL)
        sound.loudness = loudness
        pilot = prefs.getString(PILOT, null).orEmpty()
        useWorld()
        if (activity == Activity.SCHOOL) mission = Mission.entries.firstOrNull { isOpen(it) && !isDone(it) } ?: Mission.TUTORIAL
        useScene()
        reset()
    }

    private fun loadPhysics() {
        dropOldSliderValues()
        wind = saved("wind", Wind.CALM)
        stickFeel = saved("stick_feel", StickFeel.STANDARD)
        units = saved("units", Units.METRIC)
        stickSize = saved("stick_size", StickSize.MEDIUM)
        graphics = saved("graphics", Graphics.AUTO)
        light = saved("light", Daylight.DAY)
        weather = saved("weather", Weather.CLEAR)
        ghosts = prefs.getBoolean(GHOSTS, true)
        physicsMode = saved("phys_mode", PhysicsMode.NORMAL)
        if (physicsMode != PhysicsMode.ATTI) mode = speedOf(physicsMode)
        loadParams()
    }

    /** Before 1.4, every flight number had a slider. Those saved numbers are no longer read. */
    private fun dropOldSliderValues() {
        val old = prefs.all?.keys.orEmpty().filter { it.startsWith("ph_") || it == "phys_unlock" }
        if (old.isEmpty()) return
        val edit = prefs.edit()
        for (key in old) edit.remove(key)
        edit.apply()
    }

    private fun loadParams() {
        physicsParams.load(if (trouble == Trouble.GPS) PhysicsMode.ATTI else physicsMode)
        stickFeel.applyTo(physicsParams)
        windNow.applyTo(physicsParams)
        if (trouble != Trouble.GUST) return
        physicsParams.set(ParamId.WIND_SPEED, GUST_SPEED)
        physicsParams.set(ParamId.GUST_SIGMA, GUST_SWING)
    }

    private fun applyPreset(next: PhysicsMode) {
        physicsMode = next
        loadParams()
        save("phys_mode", next)
    }

    /** Climbs over whatever is between the drone and the pad. True while it has the sticks. */
    private fun clearTheWay(): Boolean {
        val move = returnPath.next(
            simulator.state,
            PAD_EAST,
            PAD_NORTH,
            physicsParams.bodyRadius(),
            simulator.obstacles,
            simulator.ground,
        )
        if (move == ReturnPath.Move.GO) return false
        val atti = coasts()
        if (move == ReturnPath.Move.CLIMB) {
            climbSticks(stickBuf, simulator.state, atti, simulator.obstacles)
        } else {
            stopSticks(stickBuf, simulator.state, atti)
        }
        if (move == ReturnPath.Move.BLOCKED) {
            returnHome = false
            say(returnBlockedMessage(returnPath.overhead))
        }
        return true
    }

    private fun homeSticks() {
        if (clearTheWay()) return
        HomePilot.steer(simulator.state, physicsParams, PAD_EAST, PAD_NORTH, stickBuf)
    }

    private fun publish(dt: Double) {
        val pose = simulator.state.toCamera()
        val falling = simulator.crash != null
        aircraft = AircraftState(
            x = pose.x,
            y = if (falling) fall.up.toFloat() else pose.y,
            z = pose.z,
            vx = pose.vx,
            vy = pose.vy,
            vz = pose.vz,
            yawDeg = pose.yawDeg,
            yawRate = pose.yawRateDeg,
            gimbalDeg = gimbalDeg,
            homeX = PAD_EAST.toFloat(),
            homeZ = PAD_NORTH.toFloat(),
            pitchDeg = if (falling) fall.pitchDeg.toFloat() else pose.pitchDeg,
            rollDeg = if (falling) fall.rollDeg.toFloat() else pose.rollDeg,
            floor = pose.floor,
        )
        flash = if (falling) fall.flash else 0f
        eye = if (viewFrom == ViewFrom.BEHIND) {
            chase.follow(dt, aircraft) { x, y, z -> simulator.isClear(x, z, y, room = 0.25) }
        } else {
            aircraft.copy(
                // On the ground the lens is still a hand's width up.
                y = maxOf(aircraft.y, simulator.landsAt.toFloat() + LENS_HEIGHT),
                gimbalDeg = (gimbalDeg + if (falling) fall.pitchDeg.toFloat() else 0f).coerceIn(-90f, 90f),
                leanDeg = if (falling) fall.rollDeg.toFloat() else 0f,
            )
        }
        charge = battery.charge.toFloat()
        windSpeed = simulator.windSpeed.toFloat()
        windTowardDeg = simulator.windTowardDeg.toFloat()
    }

    private fun physicsOf(mode: SpeedMode): PhysicsMode = when (mode) {
        SpeedMode.SPORT -> PhysicsMode.SPORT
        SpeedMode.NORMAL -> PhysicsMode.NORMAL
        SpeedMode.CINE -> PhysicsMode.CINE
    }

    private fun speedOf(mode: PhysicsMode): SpeedMode = when (mode) {
        PhysicsMode.SPORT -> SpeedMode.SPORT
        PhysicsMode.CINE -> SpeedMode.CINE
        PhysicsMode.ATTI, PhysicsMode.NORMAL -> SpeedMode.NORMAL
    }

    internal companion object {
        /** The pad is in the middle of every map. */
        private const val PAD_EAST = 0.0
        private const val DAILY_DAY = "daily_day"
        private const val DAILY_BEST = "daily_best"
        private const val DAILY_STREAK = "daily_streak"
        private const val GHOSTS = "ghosts"

        /** How long a drone hovers without a signal before it turns for home. */
        private const val SIGNAL_S = 3.0
        private const val FAULT_CHARGE = 0.075
        private const val GUST_SPEED = 10.0
        private const val GUST_SWING = 1.5

        /** Closer than this, the ghost would fill the picture. */
        private const val GHOST_ROOM = 2.5f
        private const val PAD_NORTH = 0.0
        private const val NOTICE_MS = 6000L
        private const val STALL_MS = 250L

        /** How long nothing more is said about people that are too close. */
        private const val PEOPLE_MS = 15_000L
        private const val TOO_CLOSE = "Too close to people. Give them room."

        /** How long a remark stays, the pause until the next one, and how long somebody remembers a drone. */
        private const val REMARK_S = 3.2f
        private const val BETWEEN_REMARKS_S = 2f
        private const val AGAIN_S = 20f
        private const val BOUNCE_ROOM = 1.0

        /** Nothing that drives or sails reaches higher than this. */
        private const val TRAFFIC_HEIGHT = 9f
        private const val KNOWS_REMOTE = "knows_remote"
        private const val VIBRATES = "vibrates"
        private const val LAND_MENU_MS = 6_000L
        private const val STILL_SPEED = 0.3

        /** How fast a press swings the camera, and how fast the dial zooms: to twice as near in half a second. */
        private const val SWING_RATE_DEG = 120f
        private const val ZOOM_RATE = 1.4f
        private const val MOST_ZOOM = 4f
        private const val PILOT = "pilot"
        private const val HAD_REMOTE = "had_remote"
        private const val KNOWS_PILOT = "knows_pilot"
        private const val LONGEST = Progress.LONGEST
        const val MAX_NAME = 20
        private const val LOWEST_GIMBAL_DEG = -90f
        private const val LENS_HEIGHT = 0.14f
        private const val SMALL_STICK = 0.1
        private const val FIRM_STICK = 0.5
        private const val LIFTED = 0.3
        private const val ZOOM_S = 0.12f
        private const val BLINK_S = 0.25f
        private const val LOOK_AHEAD_S = 0.5

        /** An automatic shot stays twice this far from everything. */
        private const val SHOT_ROOM = 1.0
        private val SHOT_SIDES = listOf(
            Triple(0.0, 0.0, 0.0), Triple(SHOT_ROOM, 0.0, 0.0), Triple(-SHOT_ROOM, 0.0, 0.0),
            Triple(0.0, SHOT_ROOM, 0.0), Triple(0.0, -SHOT_ROOM, 0.0), Triple(0.0, 0.0, SHOT_ROOM), Triple(0.0, 0.0, -SHOT_ROOM),
        )

        /** On the ground, the motors stop this soon when the drone was told to come down, or left alone. */
        private const val MOTORS_STOP_S = 0.7
        private const val MOTORS_IDLE_S = 4.0

        /** Standing this long on a target counts as a landing. */
        private const val STANDS_S = 0.4
        private const val RETURN_COUNTDOWN_S = 10.0
        private const val RETURN_MAY_USE = 0.03
    }
}
