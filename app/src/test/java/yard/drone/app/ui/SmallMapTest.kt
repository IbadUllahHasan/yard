package yard.drone.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import yard.drone.app.sim.AircraftState
import kotlin.math.hypot

class SmallMapTest {
    private fun drone(x: Float, z: Float, y: Float = 10f) = AircraftState.start().copy(x = x, y = y, z = z)

    /** The color [x] meters east and [z] north of the pad, as red, green and blue. */
    private fun IntArray.at(x: Float, z: Float, reach: Float, side: Int): List<Int> {
        val pixel = this[((reach - z) / (2f * reach) * side).toInt() * side + ((x + reach) / (2f * reach) * side).toInt()]
        return listOf(pixel shr 16 and 255, pixel shr 8 and 255, pixel and 255)
    }

    @Test
    fun theDroneIsInTheMiddleAndMetersAreTrue() {
        for ((x, z) in listOf(0f to 0f, 20f to 0f, -300f to 170f)) {
            val window = mapAround(drone(x, z), 208f, 140f)
            assertEquals(104f, window.x(x), 0.01f)
            assertEquals(70f, window.y(z), 0.01f)
            // East is right and north is up, both by the same number of pixels a meter.
            assertEquals(104f + 20f * window.scale, window.x(x + 20f), 0.01f)
            assertEquals(70f - 20f * window.scale, window.y(z + 20f), 0.01f)
        }
        assertTrue(mapAround(drone(0f, 0f, y = 80f), 208f, 140f).halfMeters > 2f * mapAround(drone(0f, 0f, y = 5f), 208f, 140f).halfMeters)
    }

    @Test
    fun aFarPadWaitsAtTheEdgeAndPointsHome() {
        val near = mapAround(drone(12f, -8f), 208f, 140f)
        assertNull(mapPoint(0f, 0f, near, 9f).out)
        for ((x, z) in listOf(300f to 0f, -300f to 40f, 90f to -400f, 200f to 200f)) {
            val home = mapPoint(0f, 0f, mapAround(drone(x, z), 208f, 140f), 9f)
            assertTrue(home.at.x in 9f..199f && home.at.y in 9f..131f)
            val out = home.out
            assertNotNull(out)
            assertEquals(1f, hypot(out!!.x, out.y), 0.01f)
            assertEquals("$x $z", 0f, out.x * z + out.y * x, 0.5f)
            assertTrue(out.x * -x + out.y * z > 0f)
        }
    }

    @Test
    fun thePictureShowsWhatIsReallyThere() {
        val side = 430
        val coast = seenFromAbove(coastWorld, 215f, side)
        val sea = coast.at(0f, 190f, 215f, side)
        val land = coast.at(-40f, -60f, 215f, side)
        assertTrue("sea $sea", sea[2] > sea[0] + 40)
        assertTrue("land $land", land[1] > land[2])

        // A white fishing boat out at sea, and the lighthouse on its headland.
        assertTrue(coast.at(-70f, 150f, 215f, side).min() > sea.max())
        val city = seenFromAbove(cityWorld, 600f, side)
        val river = city.at(0f, 240f, 600f, side)
        assertTrue("river $river", river[2] > river[0] + 20)
    }
}
