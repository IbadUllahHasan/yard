package yard.drone.app.physics

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePilotTest {
    private class Flight(
        val landed: Boolean,
        val seconds: Double,
        val overshoot: Double,
        val lowestAwayFromPad: Double,
        val touchdownSpeed: Double,
        val x: Double,
        val y: Double,
    ) {
        override fun toString() =
            "landed=$landed after ${seconds.toInt()} s, overshoot $overshoot, lowest away $lowestAwayFromPad, " +
                "touchdown $touchdownSpeed, at $x, $y"
    }

    @Test
    fun landsOnThePadFromEveryDistanceInEveryMode() {
        for (mode in PhysicsMode.entries) {
            for (distance in listOf(10.0, 30.0, 100.0)) {
                for (bearing in listOf(0.0, 90.0, 215.0)) {
                    for (yaw in listOf(0f, 130f)) {
                        val flight = fly(Presets.of(mode), distance, bearing, yaw)
                        val label = "$mode from $distance m bearing $bearing yaw $yaw: $flight"
                        assertTrue(label, flight.landed)
                        assertTrue(label, flight.seconds < 90.0)
                        assertTrue(label, flight.overshoot < 1.0)
                        assertTrue(label, flight.lowestAwayFromPad > 7.0)
                        assertTrue(label, flight.touchdownSpeed < 0.8)
                    }
                }
            }
        }
    }

    @Test
    fun landsWhenReturnStartsAtFullSpeedAwayFromThePad() {
        for (mode in PhysicsMode.entries) {
            val flight = fly(Presets.of(mode), 30.0, 0.0, 0f, runUpSeconds = 6.0)
            assertTrue("$mode $flight", flight.landed)
            assertTrue("$mode $flight", flight.overshoot < 1.0)
        }
    }

    @Test
    fun landsFromHighAboveInTheWind() {
        for (mode in PhysicsMode.entries) {
            val params = Presets.of(mode)
            params.set(ParamId.WIND_SPEED, 4.0)
            params.set(ParamId.WIND_DIR, 70.0)
            val flight = fly(params, 30.0, 0.0, 0f, height = 14.0)
            assertTrue("$mode $flight", flight.landed)
        }
    }

    @Test
    fun landsInEveryWindTheSettingsOffer() {
        for (wind in Wind.entries) {
            for (mode in PhysicsMode.entries) {
                for (feel in StickFeel.entries) {
                    val params = Presets.of(mode).also(feel::applyTo).also(wind::applyTo)
                    val flight = fly(params, 30.0, 215.0, 0f)
                    assertTrue("$wind $mode $feel $flight", flight.landed)
                }
            }
        }
    }

    @Test
    fun landsOnAPadThatIsNotAtTheOrigin() {
        val flight = fly(Presets.of(PhysicsMode.NORMAL), 30.0, 90.0, 0f, homeEast = 12.0, homeNorth = -7.0)
        assertTrue("$flight", flight.landed)
        assertEquals(12.0, flight.x, PAD_RADIUS)
        assertEquals(-7.0, flight.y, PAD_RADIUS)
    }

    private fun fly(
        params: PhysicsParams,
        distance: Double,
        bearingDeg: Double,
        yawDeg: Float,
        height: Double = 8.0,
        homeEast: Double = 0.0,
        homeNorth: Double = 0.0,
        runUpSeconds: Double = 0.0,
    ): Flight {
        val bearing = Math.toRadians(bearingDeg)
        val outX = sin(bearing)
        val outY = cos(bearing)
        val sim = Simulator(params, 1L)
        sim.adoptCamera(
            (homeEast + outX * distance).toFloat(),
            height.toFloat(),
            (homeNorth + outY * distance).toFloat(),
            yawDeg,
        )
        val sticks = Sticks()
        val dt = 1.0 / 60.0
        sticks.pitch = 1.0
        repeat((runUpSeconds / dt).toInt()) { sim.step(dt, sticks) }

        var t = 0.0
        var overshoot = 0.0
        var lowest = Double.MAX_VALUE
        var touchdown = 0.0
        var landed = false
        while (t < 300.0 && !landed) {
            HomePilot.steer(sim.state, params, homeEast, homeNorth, sticks)
            if (sim.state.z > 0.0) touchdown = -sim.state.vz
            sim.step(dt, sticks)
            t += dt
            val x = sim.state.x - homeEast
            val y = sim.state.y - homeNorth
            overshoot = maxOf(overshoot, -(x * outX + y * outY))
            if (hypot(x, y) > 1.0) lowest = minOf(lowest, sim.state.z)
            landed = sim.onGround && hypot(x, y) < PAD_RADIUS
        }
        return Flight(landed, t, overshoot, lowest, touchdown, sim.state.x, sim.state.y)
    }

    private companion object {
        /** Half the pad's width is 1.6 m. */
        const val PAD_RADIUS = 0.8
    }
}
