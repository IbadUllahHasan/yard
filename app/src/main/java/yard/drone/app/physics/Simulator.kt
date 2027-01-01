package yard.drone.app.physics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Fixed 2 ms steps, at most [MAX_SUBSTEPS] per frame.
 * A 30 Hz frame needs 17 steps, and the view model allows a 50 ms frame,
 * so the cap is 25 rather than 5. Five would drop most of a 30 Hz frame
 * and the 30 Hz and 120 Hz paths would not agree.
 *
 * A new simulator already hovers at 1.5 m. [reset] puts the drone on the pad with the motors off.
 */
class Simulator(val params: PhysicsParams, private val seed: Long = 1L) {
    val state: DroneState = DroneState()

    /** What the drone can hit on this map. */
    var obstacles: List<Obstacle> = emptyList()
        set(value) {
            field = value
            nearby = ObstacleGrid(value)
        }
    private var nearby = ObstacleGrid(emptyList())

    /** What drives or sails close to the drone right now. It can be hit, but not landed on. */
    var moving: List<Obstacle> = emptyList()

    /** The land under the map. */
    var ground: Terrain = FlatLand

    /** What the drone flew into. It stays where it stopped until [reset] or [adoptCamera]. */
    var crash: ObstacleKind? = null
        private set

    var motorsOn: Boolean = true
        private set

    /** Time until the propellers turn fast enough to lift the drone. */
    private var spinUp: Double = 0.0

    val onGround: Boolean get() = state.onGround

    private val rng = Rng(seed)
    private val delayP = DoubleArray(DELAY_SIZE)
    private val delayR = DoubleArray(DELAY_SIZE)
    private val delayT = DoubleArray(DELAY_SIZE)
    private val delayY = DoubleArray(DELAY_SIZE)
    private var delayHead: Int = 0
    private var delaySeen: Int = 0

    private var accum: Double = 0.0
    private var vcmdF: Double = 0.0
    private var vcmdR: Double = 0.0

    /** The push from the wind as the flight controller has felt it so far, east and north, m/s². */
    private var pushE: Double = 0.0
    private var pushN: Double = 0.0
    private var gustE: Double = 0.0
    private var gustN: Double = 0.0
    private var windE: Double = 0.0
    private var windN: Double = 0.0

    /** The wind on the drone now, gusts included, in m/s. */
    val windSpeed: Double get() = hypot(windE, windN)

    /** How fast the air moves past the drone, in m/s. */
    val airSpeed: Double get() = hypot(state.vx - windE, state.vy - windN)

    /** What the drone comes to rest on when it drops from here. It floats, for a while. */
    val landsAt: Double get() = maxOf(state.floor, ground.water?.takeIf { ground.isWater(state.x, state.y) } ?: state.floor)

    /** The compass heading the wind blows toward. */
    val windTowardDeg: Double get() = Math.toDegrees(atan2(windE, windN))

    fun step(frameDt: Double, sticks: Sticks) {
        if (frameDt <= 0.0 || crash != null) return
        accum += frameDt
        var n = 0
        while (accum + 1e-12 >= DT && n < MAX_SUBSTEPS) {
            substep(DT, sticks)
            if (crash != null) return
            accum -= DT
            n++
        }
        if (n == MAX_SUBSTEPS) accum = 0.0
    }

    fun startMotors() {
        if (motorsOn || crash != null) return
        motorsOn = true
        spinUp = SPIN_UP_S
    }

    /** Only on the ground. In the air this does nothing. */
    fun stopMotors() {
        if (!onGround) return
        motorsOn = false
        rest()
    }

    fun reset() {
        crash = null
        motorsOn = false
        spinUp = 0.0
        rng.reseed(seed)
        delayP.fill(0.0)
        delayR.fill(0.0)
        delayT.fill(0.0)
        delayY.fill(0.0)
        delayHead = 0
        delaySeen = 0
        accum = 0.0
        vcmdF = 0.0
        vcmdR = 0.0
        pushE = 0.0
        pushN = 0.0
        gustE = 0.0
        gustN = 0.0
        windE = 0.0
        windN = 0.0
        state.x = 0.0
        state.y = 0.0
        state.z = 0.0
        state.floor = 0.0
        state.vx = 0.0
        state.vy = 0.0
        state.vz = 0.0
        state.psi = 0.0
        state.tiltF = 0.0
        state.tiltR = 0.0
        state.yawRate = 0.0
        state.rpm = 0.0
        state.thrustLimited = false
        state.attiFallback = false
        state.tiltDeg = 0.0
        state.holdX = 0.0
        state.holdY = 0.0
        state.holdZ = 0.0
        state.holding = false
        state.altHolding = false
    }

    /** Copy a picture pose into the east/north/up state. Does not change parameters. */
    fun adoptCamera(east: Float, up: Float, north: Float, yawDeg: Float) {
        crash = null
        motorsOn = true
        spinUp = 0.0
        state.x = east.toDouble()
        state.y = north.toDouble()
        state.z = up.toDouble()
        state.floor = floorUnder(state.x, state.y, state.z)
        state.vx = 0.0
        state.vy = 0.0
        state.vz = 0.0
        state.psi = Math.toRadians(yawDeg.toDouble())
        state.tiltF = 0.0
        state.tiltR = 0.0
        state.yawRate = 0.0
        vcmdF = 0.0
        vcmdR = 0.0
        pushE = 0.0
        pushN = 0.0
        state.holding = false
        state.altHolding = false
        delayP.fill(0.0)
        delayR.fill(0.0)
        delayT.fill(0.0)
        delayY.fill(0.0)
        delayHead = 0
        delaySeen = 0
        accum = 0.0
    }

    fun modeLabel(): String {
        if (state.attiFallback) return "ATTI (fallback)"
        return when (params.mode) {
            PhysicsMode.SPORT -> "Sport"
            PhysicsMode.NORMAL -> "Normal"
            PhysicsMode.CINE -> "Cine"
            PhysicsMode.ATTI -> "ATTI"
        }
    }

    private fun substep(dt: Double, sticks: Sticks) {
        val expo = params.get(ParamId.EXPO)
        val pr = params.get(ParamId.DEADZONE_PR) / 100.0
        val yt = params.get(ParamId.DEADZONE_YT) / 100.0
        val pitch = shape(sticks.pitch, pr, expo)
        val roll = shape(sticks.roll, pr, expo)
        val throttle = shape(sticks.throttle, yt, expo)
        val yawIn = shape(sticks.yaw, yt, expo)
        val samples = round(params.get(ParamId.INPUT_DELAY) / DT).toInt().coerceIn(0, DELAY_SIZE - 1)
        val dPitch = delay(delayP, pitch, samples)
        val dRoll = delay(delayR, roll, samples)
        val dThrottle = delay(delayT, throttle, samples)
        val dYaw = delay(delayY, yawIn, samples)
        delayHead = (delayHead + 1) and DELAY_MASK
        delaySeen++

        val dir = Math.toRadians(params.get(ParamId.WIND_DIR))
        val steady = params.get(ParamId.WIND_SPEED)
        gustE = ou(gustE, params.get(ParamId.GUST_TAU), params.get(ParamId.GUST_SIGMA), dt)
        gustN = ou(gustN, params.get(ParamId.GUST_TAU), params.get(ParamId.GUST_SIGMA), dt)
        windE = steady * sin(dir) + gustE
        windN = steady * cos(dir) + gustN
        val wind = hypot(windE, windN)

        if (!motorsOn || spinUp > 0.0) {
            spinUp = (spinUp - dt).coerceAtLeast(0.0)
            state.rpm = if (motorsOn) idleRpm() * (1.0 - spinUp / SPIN_UP_S) else 0.0
            return
        }

        val source = params.get(ParamId.POS_SOURCE).toInt()
        val surface = params.get(ParamId.SURFACE_OK) >= 0.5
        val gps = params.get(ParamId.GPS_LOCK) >= 0.5
        val visionBand = state.clearance in 0.5..10.0 && surface
        val vision = when (source) {
            1 -> visionBand
            0 -> visionBand
            else -> false
        }
        val useGps = when (source) {
            2 -> gps
            0 -> !vision && gps
            else -> false
        }
        val positioned = params.mode != PhysicsMode.ATTI && source != 3 && (vision || useGps)
        state.attiFallback = params.mode != PhysicsMode.ATTI && !positioned
        val atti = params.mode == PhysicsMode.ATTI || state.attiFallback

        val tiltMax = Math.toRadians(params.get(ParamId.TILT_DEG))
        val windOn = params.get(ParamId.WIND_TILT_ON)
        val windTilt = Math.toRadians(params.get(ParamId.WIND_TILT_DEG))
        var tiltCap = tiltMax
        if (!atti && (params.mode == PhysicsMode.NORMAL || params.mode == PhysicsMode.CINE) && wind >= windOn) {
            tiltCap = windTilt
        }
        val g = G
        val s = sin(state.psi)
        val c = cos(state.psi)
        val vF = state.vx * s + state.vy * c
        val vR = state.vx * c - state.vy * s
        val speedH = hypot(state.vx, state.vy)

        if (atti) {
            state.holding = false
            vcmdF = 0.0
            vcmdR = 0.0
            var tf = dPitch * tiltMax
            var tr = dRoll * tiltMax
            val mag = hypot(tf, tr)
            if (mag > tiltMax && mag > 0.0) {
                val scale = tiltMax / mag
                tf *= scale
                tr *= scale
            }
            val att = lagAlpha(dt, params.get(ParamId.TAU_ATT))
            state.tiltF += att * (tf - state.tiltF)
            state.tiltR += att * (tr - state.tiltR)
        } else {
            val centered = dPitch == 0.0 && dRoll == 0.0
            val vmax = params.get(ParamId.VMAX)
            var targetF: Double
            var targetR: Double
            if (centered && (state.holding || speedH < params.get(ParamId.HOLD_SPEED))) {
                if (!state.holding) {
                    // Hold the spot where the drone will come to rest, so it does not back up to get there.
                    val coast = 1.0 / params.get(ParamId.KV) + params.get(ParamId.TAU_ATT)
                    state.holdX = state.x + state.vx * coast
                    state.holdY = state.y + state.vy * coast
                    state.holding = true
                }
                var ve = -params.get(ParamId.KP_POS) * (state.x - state.holdX)
                var vn = -params.get(ParamId.KP_POS) * (state.y - state.holdY)
                val vm = hypot(ve, vn)
                val clamp = params.get(ParamId.HOLD_VMAX)
                if (vm > clamp && vm > 0.0) {
                    val scale = clamp / vm
                    ve *= scale
                    vn *= scale
                }
                targetF = ve * s + vn * c
                targetR = ve * c - vn * s
            } else {
                state.holding = false
                targetF = dPitch * vmax
                targetR = dRoll * vmax
                val mag = hypot(targetF, targetR)
                if (mag > vmax && mag > 0.0) {
                    val scale = vmax / mag
                    targetF *= scale
                    targetR *= scale
                }
            }
            // Stick speed commands lag by tau_cmd. The hold target is applied
            // immediately so attitude lag, not command lag, limits the hover.
            val cmd = if (state.holding) 1.0 else lagAlpha(dt, params.get(ParamId.TAU_CMD))
            vcmdF += cmd * (targetF - vcmdF)
            vcmdR += cmd * (targetR - vcmdR)

            val kv = params.get(ParamId.KV)
            val kd = params.get(ParamId.KD)
            var aF = kv * (vcmdF - vF) + kd * vF - (pushE * s + pushN * c)
            var aR = kv * (vcmdR - vR) + kd * vR - (pushE * c - pushN * s)
            val aMag = hypot(aF, aR)
            val aMax = g * tan(tiltCap)
            if (aMag > aMax) {
                val scale = aMax / aMag
                aF *= scale
                aR *= scale
            }
            val att = lagAlpha(dt, params.get(ParamId.TAU_ATT))
            val tf = atan(aF / g)
            val tr = atan(aR / g)
            state.tiltF += att * (tf - state.tiltF)
            state.tiltR += att * (tr - state.tiltR)
        }

        if (!atti && dThrottle == 0.0) {
            if (!state.altHolding) {
                // Level off at the height the climb or descent can stop at, rather than dipping back.
                val brake = params.get(if (state.vz > 0.0) ParamId.AZ_DOWN else ParamId.AZ_UP)
                state.holdZ = (state.z + state.vz * abs(state.vz) / (2.0 * brake.coerceAtLeast(0.1))).coerceAtLeast(state.floor)
                state.altHolding = true
            }
            val altCap = params.get(ParamId.ALT_VMAX)
            stateVzTarget = (params.get(ParamId.KP_ALT) * (state.holdZ - state.z)).coerceIn(-altCap, altCap)
        } else if (dThrottle == 0.0) {
            state.altHolding = false
            stateVzTarget = 0.0
        } else {
            state.altHolding = false
            val cap = if (dThrottle > 0.0) params.get(ParamId.ASCENT) else params.get(ParamId.DESCENT)
            stateVzTarget = dThrottle * cap
        }
        // Near the ground the drone slows its own descent, and the air it pushes down cushions it.
        val cushion = groundCushion(state.clearance)
        val gentle = (TOUCHDOWN_SPEED + SLOW_PER_METER * state.clearance) * (1.0 - CUSHION_SLOWS * cushion)
        val slowed = stateVzTarget < -gentle
        val vzCmd = if (slowed) -gentle else stateVzTarget
        // Stick climb uses tau_vz. Altitude hold uses a shorter lag so it settles without bobbing.
        val vzTau = when {
            state.altHolding -> HOLD_VZ_TAU
            slowed -> minOf(SLOWED_VZ_TAU, params.get(ParamId.TAU_VZ))
            else -> params.get(ParamId.TAU_VZ)
        }
        val vzAlpha = lagAlpha(dt, vzTau)
        val tiltAngle = atan(hypot(tan(state.tiltF), tan(state.tiltR)))
        val cosTilt = cos(tiltAngle).coerceAtLeast(0.05)
        val upCap = params.get(ParamId.AZ_UP)
        val tw = params.get(ParamId.MAX_TW)
        val upEff = minOf(upCap, tw * g * cosTilt - g)
        var az = vzAlpha * (vzCmd - state.vz) / dt
        val limited = az > upEff
        if (az > upEff) az = upEff
        val downCap = params.get(ParamId.AZ_DOWN)
        if (az < -downCap) az = -downCap
        state.vz += az * dt

        val aForward = g * tan(state.tiltF)
        val aRight = g * tan(state.tiltR)
        var ax = aForward * s + aRight * c
        var ay = aForward * c - aRight * s
        val vax = state.vx - windE
        val vay = state.vy - windN
        val air = hypot(vax, vay)
        val kd = params.get(ParamId.KD)
        val kq = params.get(ParamId.KQ)
        ax -= kd * vax + kq * air * vax
        ay -= kd * vay + kq * air * vay
        // Whatever moved the drone beyond its own tilt and still-air drag must be wind.
        val feel = lagAlpha(dt, params.get(ParamId.TAU_WIND))
        pushE += feel * (ax - (aForward * s + aRight * c) + kd * state.vx - pushE)
        pushN += feel * (ay - (aForward * c - aRight * s) + kd * state.vy - pushN)
        state.vx += ax * dt
        state.vy += ay * dt
        // Attitude lag can carry Cine past the published cap. The cap is a limit.
        if (!atti) {
            val vmax = params.get(ParamId.VMAX)
            val speed = hypot(state.vx, state.vy)
            if (vmax > 0.0 && speed > vmax) {
                val scale = vmax / speed
                state.vx *= scale
                state.vy *= scale
            }
        }
        val fromX = state.x
        val fromY = state.y
        val fromZ = state.z
        state.x += state.vx * dt
        state.y += state.vy * dt
        state.z += state.vz * dt
        val water = ground.water
        if (water != null && state.z < water + WET && ground.isWater(state.x, state.y)) {
            stopAgainst(ObstacleKind.WATER, fromX, fromY, fromZ)
            return
        }
        state.floor = floorUnder(state.x, state.y, fromZ)
        if (state.onGround) {
            if (state.speedH() > HARD_TOUCH || onSteepGround()) {
                stopAgainst(ObstacleKind.GROUND, fromX, fromY, fromZ)
                return
            }
            if (state.vz <= 0.0) {
                state.x = fromX
                state.y = fromY
                state.floor = floorUnder(fromX, fromY, fromZ)
                state.z = state.floor
                rest()
                state.rpm = idleRpm()
                return
            }
            state.z = maxOf(state.z, state.floor)
        }
        // The fastest step is 6 cm, less than the drone is wide, so it cannot skip past a thin pole.
        val body = params.bodyRadius()
        val hit = nearby.at(state.x, state.y).firstOrNull {
            it.distance(state.x, state.y, state.z) < body && !isBelow(it, state.z)
        } ?: moving.firstOrNull { it.distance(state.x, state.y, state.z) < body }
        if (hit != null) {
            stopAgainst(hit.kind, fromX, fromY, fromZ)
            return
        }

        val yawMax = Math.toRadians(params.get(ParamId.YAW_RATE))
        val yawCmd = dYaw * yawMax
        val yawAlpha = lagAlpha(dt, params.get(ParamId.TAU_YAW))
        state.yawRate += yawAlpha * (yawCmd - state.yawRate)
        state.psi += state.yawRate * dt

        val specific = (g + az) / cosTilt
        val hover = params.get(ParamId.HOVER_RPM)
        val maxRpm = params.get(ParamId.MAX_RPM)
        val rawRpm = if (specific <= 0.0) 0.0 else hover * sqrt(specific / g / (1.0 + CUSHION_LIFTS * cushion))
        state.thrustLimited = limited || rawRpm > maxRpm
        state.rpm = rawRpm.coerceAtMost(maxRpm)
        state.tiltDeg = Math.toDegrees(tiltAngle)
    }

    /** Leaves the drone at its last clear spot with the motors off. */
    private fun stopAgainst(hit: ObstacleKind, x: Double, y: Double, z: Double) {
        crash = hit
        state.x = x
        state.y = y
        state.z = z
        state.vx = 0.0
        state.vy = 0.0
        state.vz = 0.0
        state.tiltF = 0.0
        state.tiltR = 0.0
        state.tiltDeg = 0.0
        state.yawRate = 0.0
        state.rpm = 0.0
        state.thrustLimited = false
        state.holding = false
        state.altHolding = false
        state.floor = floorUnder(x, y, z)
        accum = 0.0
    }

    /** Throws the drone off with this speed, east, north and up in m/s. It breaks nothing, and hovers again right after. */
    fun bounce(east: Double, north: Double, up: Double) {
        if (crash != null || onGround) return
        state.vx = east
        state.vy = north
        state.vz = up
        vcmdF = 0.0
        vcmdR = 0.0
        state.holding = false
        state.altHolding = false
    }

    /** Whether nothing solid is within [room] of a point, the land and the water included. */
    fun isClear(east: Double, north: Double, up: Double, room: Double): Boolean {
        if (up - room < maxOf(ground.height(east, north), ground.water ?: Double.NEGATIVE_INFINITY)) return false
        return nearby.at(east, north).none { it.distance(east, north, up) < room }
    }

    /** The highest thing the drone could stand on at this spot, no higher than [up]: the land, a roof or a deck. */
    private fun floorUnder(east: Double, north: Double, up: Double): Double {
        var floor = ground.height(east, north)
        for (thing in nearby.at(east, north)) {
            if (thing is Obstacle.Block && thing.extent.maxUp > floor && isBelow(thing, up) && thing.isUnder(east, north)) {
                floor = thing.extent.maxUp
            }
        }
        return floor
    }

    private fun onSteepGround(): Boolean {
        val here = ground.height(state.x, state.y)
        // A roof or a deck above the land is level.
        if (state.floor > here + STEP) return false
        val east = (ground.height(state.x + FEET, state.y) - ground.height(state.x - FEET, state.y)) / (2.0 * FEET)
        val north = (ground.height(state.x, state.y + FEET) - ground.height(state.x, state.y - FEET)) / (2.0 * FEET)
        return hypot(east, north) > STEEPEST
    }

    private fun isBelow(obstacle: Obstacle, up: Double): Boolean =
        obstacle is Obstacle.Block && obstacle.landable && up >= obstacle.extent.maxUp - STEP

    /** Standing on the ground. The feet grip, so nothing slides or turns. */
    private fun rest() {
        state.vx = 0.0
        state.vy = 0.0
        state.vz = 0.0
        state.tiltF = 0.0
        state.tiltR = 0.0
        state.tiltDeg = 0.0
        state.yawRate = 0.0
        state.thrustLimited = false
        state.holding = false
        state.altHolding = false
        vcmdF = 0.0
        vcmdR = 0.0
    }

    private fun idleRpm(): Double = IDLE_SHARE * params.get(ParamId.HOVER_RPM)

    private var stateVzTarget: Double = 0.0

    private fun delay(buf: DoubleArray, sample: Double, samples: Int): Double {
        buf[delayHead] = sample
        if (delaySeen < samples) return 0.0
        return buf[(delayHead - samples) and DELAY_MASK]
    }

    private fun ou(value: Double, tau: Double, sigma: Double, dt: Double): Double {
        val noise = rng.gauss()
        if (tau <= 1e-4) return sigma * noise
        val keep = exp(-dt / tau)
        val spread = if (sigma == 0.0) 0.0 else sigma * sqrt(1.0 - exp(-2.0 * dt / tau))
        return value * keep + spread * noise
    }

    private fun shape(raw: Double, dead: Double, expo: Double): Double {
        val mag = abs(raw).coerceAtMost(1.0)
        if (mag < dead || dead >= 1.0) return 0.0
        val u = (mag - dead) / (1.0 - dead)
        val curved = (1.0 - expo) * u + expo * u * u * u
        return curved.coerceIn(0.0, 1.0) * sign(raw)
    }

    private fun sign(value: Double): Double = when {
        value > 0.0 -> 1.0
        value < 0.0 -> -1.0
        else -> 0.0
    }

    private fun lagAlpha(dt: Double, tau: Double): Double {
        if (tau <= 1e-4) return 1.0
        return 1.0 - exp(-dt / tau)
    }

    companion object {
        const val DT: Double = 0.002
        const val MAX_SUBSTEPS: Int = 25
        private const val HOLD_VZ_TAU: Double = 0.05
        private const val SLOWED_VZ_TAU: Double = 0.15
        /** A touchdown faster than this over the ground tips the drone over. */
        private const val HARD_TOUCH: Double = 4.0
        private const val WET: Double = 0.08
        private const val FEET: Double = 0.15

        /** On ground steeper than this, about 35 degrees, the drone tips over. */
        private const val STEEPEST: Double = 0.7
        private const val STEP: Double = 0.05
        private const val SPIN_UP_S: Double = 0.8
        private const val IDLE_SHARE: Double = 0.35

        /** Fastest descent just above the ground, before the cushion, and how much more each meter allows. */
        private const val TOUCHDOWN_SPEED: Double = 0.6
        private const val SLOW_PER_METER: Double = 0.8

        /** At the ground, the cushion takes this share off a descent and adds this share of lift. */
        private const val CUSHION_SLOWS: Double = 0.4
        private const val CUSHION_LIFTS: Double = 0.15
        private const val CUSHION_HEIGHT: Double = 0.5

        /** From 0 at half a meter up to 1 on the ground. */
        private fun groundCushion(height: Double): Double {
            val near = (1.0 - height / CUSHION_HEIGHT).coerceIn(0.0, 1.0)
            return near * near
        }
        private const val DELAY_SIZE: Int = 128
        private const val DELAY_MASK: Int = 127
    }
}

fun DroneState.toCamera(): CameraPose {
    val deg = 180.0 / PI
    return CameraPose(
        x = x.toFloat(),
        y = z.toFloat(),
        z = y.toFloat(),
        vx = vx.toFloat(),
        vy = vz.toFloat(),
        vz = vy.toFloat(),
        yawDeg = (psi * deg).toFloat(),
        yawRateDeg = (yawRate * deg).toFloat(),
        pitchDeg = (tiltF * deg).toFloat(),
        rollDeg = (tiltR * deg).toFloat(),
        floor = floor.toFloat(),
    )
}
