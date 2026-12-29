package yard.drone.app.ui

import yard.drone.app.input.Controls
import yard.drone.app.input.StickOrigin
import yard.drone.app.physics.CameraPose
import yard.drone.app.physics.PhysicsMode
import yard.drone.app.physics.PhysicsParams
import yard.drone.app.physics.Simulator
import yard.drone.app.physics.Sticks
import yard.drone.app.physics.toCamera
import yard.drone.app.protocol.Axes
import yard.drone.app.protocol.StickFrame
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The picture, the minimap, and the sticks have to mean the same thing by left and right. */
class LeftRightTest {
    private val headings = listOf(0f, 45f, 90f, 180f, -90f, -135f)

    private fun rad(deg: Float) = Math.toRadians(deg.toDouble()).toFloat()

    /** Three seconds with the sticks held, by the same path a frame takes. */
    private fun fly(axes: Axes, yawDeg: Float): CameraPose {
        val command = Controls.command(axes)
        val simulator = Simulator(PhysicsParams(PhysicsMode.NORMAL), seed = 1L)
        simulator.adoptCamera(0f, 5f, 0f, yawDeg)
        val sticks = Sticks()
        sticks.set(command.pitch.toDouble(), command.roll.toDouble(), command.climb.toDouble(), command.yaw.toDouble())
        repeat(180) { simulator.step(1.0 / 60.0, sticks) }
        return simulator.state.toCamera()
    }

    /** Full right on one stick, as a touch and as a decoded remote packet. */
    private fun rightOn(leftStick: Boolean): List<Pair<StickOrigin, Axes>> {
        val touch = if (leftStick) Axes(1f, 0f, 0f, 0f, 0f) else Axes(0f, 0f, 1f, 0f, 0f)
        val frame = StickFrame.reply(
            rightX = if (leftStick) 1024 else 1684,
            rightY = 1024,
            leftY = 1024,
            leftX = if (leftStick) 1684 else 1024,
            wheel = 1024,
        )
        return listOf(StickOrigin.TOUCH to touch, StickOrigin.REMOTE to StickFrame.parse(frame)!!)
    }

    @Test
    fun aThingOnTheRightOfThePictureIsOnTheRightOfTheMinimapArrow() {
        for (yaw in headings) {
            for (gimbal in listOf(0f, -30f, -90f)) {
                // Ten meters ahead and four to the right of a camera over the pad.
                val x = sin(rad(yaw)) * 10f + cos(rad(yaw)) * 4f
                val z = cos(rad(yaw)) * 10f - sin(rad(yaw)) * 4f
                val seen = cameraPoint(x, 0f, z, 0f, 5f, 0f, yaw, gimbal)!!
                assertEquals("yaw $yaw gimbal $gimbal", 4f, seen.x, 0.01f)

                val layout = minimapLayout(0f, 0f, yaw, 0f, 0f, sizePx = 160f, marginPx = 8f)
                val arrow = headingArrow(layout.aircraft.x, layout.aircraft.y, yaw)
                val headX = arrow.tip.x - layout.aircraft.x
                val headY = arrow.tip.y - layout.aircraft.y
                val toX = layout.window.x(x) - layout.aircraft.x
                val toY = layout.window.y(z) - layout.aircraft.y
                assertTrue("yaw $yaw is ahead on the map", headX * toX + headY * toY > 0f)
                // Screen y grows downward, so a positive cross product is clockwise: to the right.
                assertTrue("yaw $yaw is right on the map", headX * toY - headY * toX > 0f)
            }
        }
    }

    @Test
    fun thePictureIsUpright() {
        for (yaw in headings) {
            val x = sin(rad(yaw)) * 10f
            val z = cos(rad(yaw)) * 10f
            val high = cameraPoint(x, 8f, z, 0f, 5f, 0f, yaw, 0f)!!
            assertEquals(3f, high.y, 0.01f)
            assertEquals(10f, high.z, 0.01f)
            // Straight down, the way the aircraft faces is the top of the picture.
            assertTrue(cameraPoint(x, 0f, z, 0f, 5f, 0f, yaw, -90f)!!.y > 9f)
        }
    }

    @Test
    fun rightOnTheRightStickMovesRightInThePictureAndOnTheMinimap() {
        for ((origin, axes) in rightOn(leftStick = false)) {
            for (yaw in headings) {
                val pose = fly(axes, yaw)
                val moved = cameraPoint(pose.x, pose.y, pose.z, 0f, 5f, 0f, yaw, 0f)!!
                assertTrue("$origin yaw $yaw moved ${moved.x}", moved.x > 5f)
            }
            val east = fly(axes, yawDeg = 0f)
            val layout = minimapLayout(east.x, east.z, east.yawDeg, 0f, 0f, sizePx = 160f, marginPx = 8f)
            assertTrue("$origin", layout.aircraft.x > layout.pad.x + 5f)
        }
    }

    @Test
    fun rightOnTheLeftStickTurnsRightInThePictureAndOnTheMinimap() {
        for ((origin, axes) in rightOn(leftStick = true)) {
            val command = Controls.command(axes)
            val simulator = Simulator(PhysicsParams(PhysicsMode.NORMAL), seed = 1L)
            simulator.adoptCamera(0f, 5f, 0f, 0f)
            val sticks = Sticks()
            sticks.set(0.0, 0.0, 0.0, command.yaw.toDouble())
            repeat(45) { simulator.step(1.0 / 60.0, sticks) }
            val pose = simulator.state.toCamera()
            assertTrue("$origin turned ${pose.yawDeg}", pose.yawDeg in 5f..90f)
            // What was straight ahead slides left as the nose goes right.
            assertTrue(cameraPoint(0f, 5f, 20f, pose.x, pose.y, pose.z, pose.yawDeg, 0f)!!.x < 0f)
            assertTrue(headingArrow(80f, 80f, pose.yawDeg).tip.x > 80f)
        }
    }

    @Test
    fun theHeadingArrowPointsWhereTheAircraftFaces() {
        val north = headingArrow(50f, 50f, 0f)
        assertEquals(50f, north.tip.x, 0.01f)
        assertEquals(45f, north.tip.y, 0.01f)
        assertTrue(north.left.x < north.right.x)
        val east = headingArrow(50f, 50f, 90f)
        assertEquals(55f, east.tip.x, 0.01f)
        assertEquals(50f, east.tip.y, 0.01f)
        assertTrue(east.left.y < east.right.y)
    }

    @Test
    fun twentyMetersFromThePadReadsTwentyMetersOnTheMap() {
        for (size in listOf(108f, 142f, 162f, 216f)) {
            for (yaw in headings) {
                val x = sin(rad(yaw)) * 20f
                val z = cos(rad(yaw)) * 20f
                val layout = minimapLayout(x, z, 0f, 0f, 0f, sizePx = size, marginPx = 8f)
                assertTrue(!layout.aircraft.offMap && !layout.pad.offMap)
                // The scenery is drawn with the same window, so the pad's H is at the pad's mark.
                assertEquals(layout.pad.x, layout.window.x(0f), 0.01f)
                assertEquals(layout.pad.y, layout.window.y(0f), 0.01f)
                val px = hypot(layout.aircraft.x - layout.window.x(0f), layout.aircraft.y - layout.window.y(0f))
                assertEquals("size $size toward $yaw", 20f, px / layout.window.scale, 0.05f)
            }
        }
    }

    @Test
    fun theAircraftOverAMarkIsDrawnOnThatMark() {
        for ((x, z) in listOf(0f to 10f, 7f to 18f, -7f to 18f, 0f to 28f)) {
            val layout = minimapLayout(x, z, 0f, 0f, 0f, sizePx = 162f, marginPx = 8f)
            assertEquals(layout.window.x(x), layout.aircraft.x, 0.01f)
            assertEquals(layout.window.y(z), layout.aircraft.y, 0.01f)
        }
    }
}
