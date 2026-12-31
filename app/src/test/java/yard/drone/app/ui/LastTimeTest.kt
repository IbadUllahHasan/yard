package yard.drone.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LastTimeTest {
    private val starts = PictureStarts(FlightSettingsTest.MapPrefs(mutableMapOf()))

    @Test
    fun aDriverThatClosesYardGetsALighterPictureAndThenNone() {
        starts.begin()
        assertTrue(starts.gentle)
        assertFalse(starts.off)
        starts.begin()
        assertTrue(starts.off)
        // "Try 3D again"
        starts.worked()
        assertFalse(starts.off)
    }

    @Test
    fun aPictureThatRunsLeavesNothingBehind() {
        repeat(5) {
            starts.begin()
            starts.worked()
            assertFalse(starts.gentle)
        }
    }
}
