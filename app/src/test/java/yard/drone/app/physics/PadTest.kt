package yard.drone.app.physics

import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PadTest {
    private val every = PhysicsMode.entries.flatMap { mode -> Wind.entries.map { mode to it } }

    private fun parked(mode: PhysicsMode, wind: Wind = Wind.CALM) =
        Simulator(Presets.of(mode).also(wind::applyTo), 3L).also { it.reset() }

    @Test
    fun aParkedDroneIgnoresWindAndSticks() {
        for ((mode, wind) in every) {
            val sim = parked(mode, wind)
            val sticks = Sticks().also { it.set(1.0, 1.0, 1.0, 1.0) }
            repeat(200) { sim.step(0.02, sticks) }
            assertEquals(0.0, abs(sim.state.x) + abs(sim.state.y) + sim.state.z + abs(sim.state.psi), 0.0)
            assertEquals(0.0, sim.state.rpm, 0.0)
        }
    }

    @Test
    fun takeoffEndsInAHoverAboveThePad() {
        for ((mode, wind) in every) {
            val sim = parked(mode, wind)
            val sticks = Sticks()
            sim.startMotors()
            var seconds = 0.0
            while (PadPilot.takeOff(sim.state, sim.params, sticks) && seconds < 20.0) {
                sim.step(0.02, sticks)
                seconds += 0.02
            }
            assertTrue("$mode $wind took $seconds s", seconds in 1.0..6.0)
            // ATTI drifts with the wind, as it should.
            if (mode == PhysicsMode.ATTI) continue
            val away = hypot(sim.state.x, sim.state.y)
            assertTrue("$mode $wind drifted $away", away < 1.6)
            sticks.clear()
            repeat(200) { sim.step(0.02, sticks) }
            assertEquals("$mode $wind", PadPilot.HOVER_HEIGHT, sim.state.z, 0.15)
        }
    }

    @Test
    fun landingIsGentleHoweverHardTheStickIsHeld() {
        for ((mode, wind) in every) {
            val sim = parked(mode, wind)
            sim.adoptCamera(0f, 20f, 0f, 0f)
            val sticks = Sticks()
            var touchdown = 0.0
            var seconds = 0.0
            while (!sim.onGround && seconds < 60.0) {
                sticks.clear()
                PadPilot.land(sim.state, sim.params, sticks)
                touchdown = -sim.state.vz
                sim.step(0.002, sticks)
                seconds += 0.002
            }
            assertTrue("$mode $wind", sim.onGround)
            assertTrue("$mode $wind touched down at $touchdown", touchdown in 0.1..0.5)
            val x = sim.state.x
            sticks.set(1.0, 0.0, -1.0, 0.0)
            repeat(50) { sim.step(0.02, sticks) }
            assertEquals("$mode $wind slid", x, sim.state.x, 0.0)
            sim.stopMotors()
            assertFalse(sim.motorsOn)
        }
    }

    @Test
    fun theLastHalfMeterIsCushioned() {
        val sim = parked(PhysicsMode.NORMAL)
        val idle = Sticks()
        fun hoverRpm(height: Float): Double {
            sim.adoptCamera(0f, height, 0f, 0f)
            repeat(100) { sim.step(0.02, idle) }
            assertEquals(height.toDouble(), sim.state.z, 0.02)
            return sim.state.rpm
        }
        val high = hoverRpm(5f)
        assertEquals(sim.params.get(ParamId.HOVER_RPM), high, 1.0)
        assertEquals(high, hoverRpm(0.5f), 1.0)
        assertTrue(hoverRpm(0.2f) < high * 0.99)
        assertTrue(hoverRpm(0.05f) < hoverRpm(0.2f))
    }

    @Test
    fun theMotorsDoNotStopInTheAir() {
        val sim = Simulator(Presets.of(PhysicsMode.NORMAL))
        sim.stopMotors()
        assertTrue(sim.motorsOn)
    }

    @Test
    fun aCalmHoverLastsThirtyOneMinutesAndHardFlyingLess() {
        fun minutes(mode: PhysicsMode, wind: Wind, sticks: Sticks): Double {
            val sim = parked(mode, wind)
            sim.adoptCamera(0f, 20f, 0f, 0f)
            val battery = Battery()
            var seconds = 0.0
            while (battery.charge > 0.5) {
                sim.step(0.05, sticks)
                battery.drain(0.05, sim.state, sim.params)
                seconds += 0.05
            }
            return 2.0 * seconds / 60.0
        }
        val hover = minutes(PhysicsMode.NORMAL, Wind.CALM, Sticks())
        val sport = minutes(PhysicsMode.SPORT, Wind.CALM, Sticks().also { it.pitch = 1.0 })
        val climb = minutes(PhysicsMode.SPORT, Wind.CALM, Sticks().also { it.throttle = 1.0 })
        val windy = minutes(PhysicsMode.NORMAL, Wind.GUSTY, Sticks())
        assertEquals(31.0, hover, 0.2)
        assertTrue("sport $sport", sport in 14.0..22.0)
        assertTrue("climb $climb", climb < 26.0)
        assertTrue("windy $windy", windy in 20.0..30.5)
    }
}
