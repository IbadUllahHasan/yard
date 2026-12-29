package yard.drone.app.ui

import yard.drone.app.sim.AircraftState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is handed to the graphics chip. The chip itself is not there in these tests. */
class FlightSceneTest {
    @Test
    fun the3dPictureAndTheHomeArrowLookTheSameWay() {
        for (yaw in listOf(0f, 40f, 90f, -135f, 180f)) {
            for (gimbal in listOf(0f, -30f, -90f)) {
                val craft = AircraftState.start().copy(x = 3f, y = 9f, z = -4f, yawDeg = yaw, gimbalDeg = gimbal)
                val axes = cameraAxes(craft)
                val seen = cameraPoint(12f, 2f, 7f, craft.x, craft.y, craft.z, yaw, gimbal)!!
                val to = doubleArrayOf(12 - axes.eye[0], 2 - axes.eye[1], -7 - axes.eye[2])
                val right = cross(axes.ahead, axes.up)
                assertEquals("yaw $yaw gimbal $gimbal", seen.x.toDouble(), dot(to, right), 1e-3)
                assertEquals("yaw $yaw gimbal $gimbal", seen.y.toDouble(), dot(to, axes.up), 1e-3)
                assertEquals("yaw $yaw gimbal $gimbal", seen.z.toDouble(), dot(to, axes.ahead), 1e-3)
            }
        }
    }

    @Test
    fun everyMapStaysLightEnoughForAPhone() {
        for (map in FlightMap.entries) {
            val parts = meshParts(builtWorld(map))
            val triangles = parts.sumOf { it.indexCount } / 3
            assertTrue("$map has $triangles triangles", triangles in 500..150_000)
            // Each part is at most one draw for the picture and one for the shadows.
            assertTrue("$map has ${parts.size} parts", parts.size <= 75)
            assertTrue(parts.all { it.vertexCount <= 65_535 })
        }
    }

    @Test
    fun everyTriangleFacesTheWayItsLightSays() {
        for (map in FlightMap.entries) {
            for (part in meshParts(builtWorld(map))) {
                fun at(vertex: Int) = DoubleArray(3) { part.vertices.getFloat(vertex * VERTEX_BYTES + it * 4).toDouble() }
                for (i in 0 until part.indexCount step 3) {
                    val corners = List(3) { part.indices.getShort((i + it) * 2).toInt() and 0xFFFF }
                    val (a, b, c) = corners.map(::at)
                    val front = cross(minus(b, a), minus(c, a))
                    val size = sqrt(dot(front, front))
                    if (size < 1e-6) continue
                    val lit = ahead(DoubleArray(4) { part.vertices.getShort(corners[0] * VERTEX_BYTES + 12 + it * 2) / 32767.0 })
                    assertTrue("$map triangle at ${a.toList()}", dot(front, lit) / size > 0.2)
                }
            }
        }
    }

    @Test
    fun aDirectionSurvivesBeingPacked() {
        for (n in listOf(Vec3(0f, 1f, 0f), Vec3(0f, 0f, 1f), Vec3(0f, 0f, -1f), Vec3(-1f, 0f, 0f), unit(1f, -2f, -3f))) {
            val turn = facing(n.x, n.y, n.z)
            assertTrue(turn[3] > 0f)
            val back = ahead(DoubleArray(4) { turn[it].toDouble() })
            assertEquals(n.x.toDouble(), back[0], 1e-3)
            assertEquals(n.y.toDouble(), back[1], 1e-3)
            assertEquals(n.z.toDouble(), back[2], 1e-3)
        }
    }

    @Test
    fun everyMapKeepsTheHomePad() {
        for (map in FlightMap.entries) assertTrue(builtWorld(map).hasHomePad())
    }

    @Test
    fun theSkyIsBrightAtTheHorizonAndBlueAbove() {
        val size = 16
        val sky = Sky.reflection(size)
        assertEquals(size * size * 4 * 6, sky.remaining())
        fun red(face: Int, row: Int) = sky.get(((face * size + row) * size + size / 2) * 4).toInt() and 0xFF
        assertTrue(red(face = 4, row = size / 2 - 1) > red(face = 2, row = size / 2) + 60)
        // Seen from high up, the haze goes on below eye level.
        val picture = Sky.picture(size)
        val below = picture.get(((4 * size + size - 1) * size + size / 2) * 4).toInt() and 0xFF
        assertEquals((Sky.HORIZON[0] * 255f).roundToInt(), below)
    }

    @Test
    fun aSmoothPictureStaysSharp() {
        val auto = AutoSharpness()
        repeat(3_600) { assertFalse(auto.frame(16.7f)) }
        assertEquals(Sharpness(1f, shadows = true), auto.now)
    }

    @Test
    fun aSlowPhoneGetsALighterPictureStepByStep() {
        val auto = AutoSharpness()
        val seen = ArrayList<Sharpness>()
        repeat(600) { if (auto.frame(33.4f)) seen += auto.now }
        assertEquals(AutoSharpness.STEPS.drop(1), seen)
        assertFalse(auto.now.shadows)
    }

    @Test
    fun theSharperPictureIsTriedAgainLessAndLessOften() {
        val auto = AutoSharpness()
        // This phone keeps up at every step but the sharpest.
        val raisedAt = ArrayList<Float>()
        var clock = 0f
        while (clock < 300_000f) {
            val gap = if (auto.now.scale == 1f) 33.4f else 16.7f
            clock += gap
            if (auto.frame(gap) && auto.now.scale == 1f) raisedAt += clock
        }
        val waits = raisedAt.zipWithNext { a, b -> b - a }
        assertTrue("$raisedAt", raisedAt.size in 3..7)
        assertTrue("$waits", waits.zipWithNext().all { (a, b) -> b > a * 1.5f || b > 100_000f })
    }

    @Test
    fun aPauseIsNotHeldAgainstThePhone() {
        val auto = AutoSharpness()
        repeat(50) { assertFalse(auto.frame(4_000f)) }
        assertEquals(1f, auto.now.scale)
    }

    private fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

    private fun minus(a: DoubleArray, b: DoubleArray) = DoubleArray(3) { a[it] - b[it] }

    private fun cross(a: DoubleArray, b: DoubleArray) = doubleArrayOf(
        a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0],
    )

    /** Straight ahead (0, 0, 1) turned by a packed turn. */
    private fun ahead(q: DoubleArray): DoubleArray {
        val size = q.sumOf { it * it }
        assertTrue(abs(size - 1.0) < 1e-3)
        return doubleArrayOf(
            2 * (q[0] * q[2] + q[3] * q[1]), 2 * (q[1] * q[2] - q[3] * q[0]), 1 - 2 * (q[0] * q[0] + q[1] * q[1]),
        )
    }
}
