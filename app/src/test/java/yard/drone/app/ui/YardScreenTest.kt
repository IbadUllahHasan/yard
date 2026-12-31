package yard.drone.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import yard.drone.app.input.Pace
import yard.drone.app.sim.AircraftState
import yard.drone.app.sim.SpeedMode
import yard.drone.app.usb.LinkPhase
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YardScreenTest {
    @Test
    fun aLiveLinkHidesTheCableParagraphAndSaysLive() {
        assertFalse(cableHintVisible(LinkPhase.Connected))
        assertEquals("Live", statusWord(LinkPhase.Connected, Pace.LIVE))
        assertFalse(statusWord(LinkPhase.Connected, Pace.LIVE).contains(' '))
    }

    @Test
    fun aSlowLinkIsOneWord() {
        assertFalse(cableHintVisible(LinkPhase.Connected))
        assertEquals("Slow", statusWord(LinkPhase.Connected, Pace.SLOW))
    }

    @Test
    fun silenceWhileConnectedSaysTheSticksAreFlying() {
        assertFalse(cableHintVisible(LinkPhase.Connected))
        assertEquals("Silent. On-screen sticks are flying.", statusWord(LinkPhase.Connected, Pace.SILENT))
        assertEquals("Silent", statusCue(LinkPhase.Connected, Pace.SILENT))
    }

    @Test
    fun anUnpluggedLinkKeepsTheCableParagraphAndTheReason() {
        assertTrue(cableHintVisible(LinkPhase.NoDevice))
        assertEquals(
            "No controller. Plug your phone into the remote's bottom port.",
            statusWord(LinkPhase.NoDevice, Pace.SILENT),
        )
        assertEquals(CableHint, "Bottom USB-C, data cable, phone as host. Leave the clamp cable unplugged.")
        assertTrue(cableHintVisible(LinkPhase.NeedsPermission))
        assertEquals(
            "Allow USB access, then the sticks can be read.",
            statusWord(LinkPhase.NeedsPermission, Pace.SILENT),
        )
        assertTrue(cableHintVisible(LinkPhase.Probing))
        assertEquals("Looking for the sticks.", statusWord(LinkPhase.Probing, Pace.SILENT))
        assertTrue(cableHintVisible(LinkPhase.Waiting))
        assertEquals(
            "Waiting for the first stick message.",
            statusWord(LinkPhase.Waiting, Pace.SILENT),
        )
        assertTrue(cableHintVisible(LinkPhase.Failed("The cable stopped sending.")))
        assertEquals(
            "The cable stopped sending.",
            statusWord(LinkPhase.Failed("The cable stopped sending."), Pace.SILENT),
        )
    }

    @Test
    fun theTopStripReadsHeightSpeedDistanceAndMode() {
        val state = AircraftState.start().copy(x = 3f, y = 9f, z = 4f, vx = 0f, vz = 5f)
        assertEquals(5f, distanceFromPad(state), 0.001f)
        assertEquals(5f, hypot(state.vx, state.vz), 0.001f)
        assertEquals("Cine", modeName(SpeedMode.CINE))
        assertEquals("Normal", modeName(SpeedMode.NORMAL))
        assertEquals("Sport", modeName(SpeedMode.SPORT))
    }

    @Test
    fun stickPadsShrinkAndFadeWhileTheRemoteDrives() {
        assertEquals(76.dp, stickPadSize(remoteDriving = true))
        assertEquals(128.dp, stickPadSize(remoteDriving = false))
        assertTrue(stickPadSize(remoteDriving = true) < stickPadSize(remoteDriving = false))
        assertEquals(0.32f, stickPadAlpha(remoteDriving = true), 0.001f)
        assertEquals(1f, stickPadAlpha(remoteDriving = false), 0.001f)
        assertEquals(38.dp, stickPadInwardShift(remoteDriving = true))
        assertEquals(64.dp, stickPadInwardShift(remoteDriving = false))
        assertEquals(stickPadSize(remoteDriving = true) / 2, stickPadInwardShift(remoteDriving = true))
        assertEquals(stickPadSize(remoteDriving = false) / 2, stickPadInwardShift(remoteDriving = false))
    }

    @Test
    fun noArrowWhenThePadIsInTheView() {
        val ahead = cameraPoint(
            worldX = 0f,
            worldY = 2f,
            worldZ = 12f,
            camX = 0f,
            camY = 2f,
            camZ = 0f,
            yawDeg = 0f,
            gimbalDeg = 0f,
        )
        assertNotNull(ahead)
        assertNull(homeArrow(ahead!!, viewWidth = 1000f, viewHeight = 500f, fovHRadians = CAMERA_FOV_H_RADIANS))

        val lookingDown = cameraPoint(
            worldX = 0f,
            worldY = 0.02f,
            worldZ = 0f,
            camX = 0f,
            camY = 2f,
            camZ = 0f,
            yawDeg = 0f,
            gimbalDeg = -90f,
        )
        assertNotNull(lookingDown)
        assertTrue(lookingDown!!.z > 0.2f)
        assertNull(homeArrow(lookingDown, viewWidth = 1000f, viewHeight = 1800f, fovHRadians = CAMERA_FOV_H_RADIANS))
    }

    @Test
    fun anArrowPointsDownWhenThePadIsUnderALevelCamera() {
        val under = cameraPoint(
            worldX = 0f,
            worldY = 0f,
            worldZ = 0f,
            camX = 0f,
            camY = 2f,
            camZ = 0f,
            yawDeg = 0f,
            gimbalDeg = 0f,
        )
        assertNotNull(under)
        assertTrue(under!!.z < 0.2f)
        val arrow = homeArrow(under, viewWidth = 1080f, viewHeight = 1920f, fovHRadians = CAMERA_FOV_H_RADIANS)
        assertNotNull(arrow)
        assertTrue(arrow!!.y > 1920f * 0.8f)
        assertTrue(arrow.dirY > 0f)
    }

    @Test
    fun anArrowSitsOnTheSideWhenThePadIsBehindTheCamera() {
        val behind = cameraPoint(
            worldX = 0f,
            worldY = 0f,
            worldZ = 0f,
            camX = 0f,
            camY = 8f,
            camZ = 40f,
            yawDeg = 0f,
            gimbalDeg = 0f,
        )
        assertNotNull(behind)
        assertTrue(behind!!.z < 0f)
        val arrow = homeArrow(behind, viewWidth = 1000f, viewHeight = 500f, fovHRadians = CAMERA_FOV_H_RADIANS)
        assertNotNull(arrow)
        assertTrue(arrow!!.x < 50f || arrow.x > 950f)
        assertTrue(arrow.y in 150f..350f)
    }

    @Test
    fun anArrowSitsOnTheEdgeWhenThePadIsBesideTheView() {
        val aside = cameraPoint(
            worldX = -30f,
            worldY = 2f,
            worldZ = 8f,
            camX = 0f,
            camY = 2f,
            camZ = 0f,
            yawDeg = 0f,
            gimbalDeg = 0f,
        )
        assertNotNull(aside)
        assertTrue(aside!!.z > 0.2f)
        val arrow = homeArrow(aside, viewWidth = 1000f, viewHeight = 500f, fovHRadians = CAMERA_FOV_H_RADIANS)
        assertNotNull(arrow)
        assertTrue(arrow!!.x < 100f)
    }

    @Test
    fun connectIsNotConnectedUntilTheLinkIsLive() {
        assertEquals("Not connected", connectLabel(LinkPhase.NoDevice))
        assertEquals("Not connected", connectLabel(LinkPhase.Waiting))
        assertEquals("Not connected", connectLabel(LinkPhase.Failed("The cable stopped sending.")))
        assertEquals(NotConnectedRed, connectColor(LinkPhase.NoDevice))
        assertFalse(connectPressAsksBeforeDisconnect(LinkPhase.NoDevice))

        assertEquals("Connected", connectLabel(LinkPhase.Connected))
        assertEquals(LiveGreen, connectColor(LinkPhase.Connected))
        assertEquals(Color(0xFF128A45), LiveGreen)
        assertTrue(connectPressAsksBeforeDisconnect(LinkPhase.Connected))
    }

    @Test
    fun aWidePhonePullsTheLeftHudLeftAndTheTopHudSitsHigh() {
        assertEquals(12.dp, leftHudPadding(700))
        assertEquals(2.dp, leftHudPadding(823))
        assertEquals(2.dp, leftHudPadding(988))
        assertTrue(leftHudPadding(988) < leftHudPadding(700))
        assertTrue(TopHudPadding < 12.dp)
        assertEquals("3.0", APP_VERSION)
        assertTrue(ScreenChangelog.size >= 8)
        assertTrue(ScreenChangelog.none { it.contains('\n') || it.length > 120 })
        assertTrue(ScreenChangelog.any { it.contains("was 1.2") && it.contains("now 1.3, grey at the bottom") && it.contains("tap opens") })
        assertTrue(ScreenChangelog.none { it.contains("The version is 1.1") })
        assertEquals(
            "The screen had these checklist lines apart. They are now together.",
            ScreenChangelog.last(),
        )
        assertEquals(320, sidebarEnterOffsetPx(320))
        assertTrue(sidebarEnterOffsetPx(180) > 0)
        assertEquals(0, sidebarEnterOffsetPx(0))
        assertEquals(SidebarMaxWidth, sidebarWidth(900.dp))
        assertTrue(sidebarWidth(900.dp) < 900.dp)
        assertTrue(sidebarWidth(200.dp) < SidebarMaxWidth)
        assertTrue(sidebarWidth(200.dp) < 200.dp)
    }

    @Test
    fun aFarAircraftStaysInsideTheMapAndPointsOut() {
        val size = 100f
        val margin = 10f
        val glyph = minimapPoint(
            worldX = 400f,
            worldZ = 400f,
            window = MinimapWindow(centerX = 0f, centerZ = 0f, sizePx = size, marginPx = margin),
        )
        assertTrue(glyph.offMap)
        assertEquals(size - margin, glyph.x, 0.5f)
        assertEquals(margin, glyph.y, 0.5f)
        assertTrue(glyph.x in margin..size - margin)
        assertTrue(glyph.y in margin..size - margin)
        assertTrue(glyph.outX > 0.4f)
        assertTrue(glyph.outY < -0.4f)
    }

    @Test
    fun aFarPadStaysInsideTheMapAndPointsOut() {
        val size = 80f
        val margin = 8f
        val pad = minimapPoint(
            worldX = 0f,
            worldZ = 0f,
            window = MinimapWindow(centerX = 200f, centerZ = 0f, sizePx = size, marginPx = margin),
        )
        assertTrue(pad.offMap)
        assertEquals(margin, pad.x, 0.5f)
        assertTrue(pad.x in margin..size - margin)
        assertTrue(pad.y in margin..size - margin)
        assertTrue(pad.outX < -0.5f)
    }

    @Test
    fun flyingFarKeepsTheAircraftAndThePadInsideWithHeading() {
        val size = 80f
        val margin = 8f
        val layout = minimapLayout(
            aircraftX = 300f,
            aircraftZ = 0f,
            yawDeg = 90f,
            homeX = 0f,
            homeZ = 0f,
            sizePx = size,
            marginPx = margin,
        )
        for (mark in listOf(layout.aircraft, layout.pad)) {
            assertTrue(mark.x in margin..size - margin)
            assertTrue(mark.y in margin..size - margin)
            assertTrue(mark.offMap)
        }
        assertTrue(layout.aircraft.outX > 0f)
        assertTrue(layout.pad.outX < 0f)
        assertEquals(90f, layout.yawDeg, 0.01f)
    }

    @Test
    fun anOffMapHomeArrowStaysInsideTheMinimap() {
        val size = 80f
        val margin = 8f
        val layout = minimapLayout(
            aircraftX = 300f,
            aircraftZ = 0f,
            yawDeg = 90f,
            homeX = 0f,
            homeZ = 0f,
            sizePx = size,
            marginPx = margin,
        )
        assertTrue(layout.pad.offMap)
        assertTrue(layout.pad.outX < 0f)
        val origin = minimapOrigin(size, size)
        val arrow = mapEdgeArrow(
            layout.pad.x + origin.x,
            layout.pad.y + origin.y,
            layout.pad.outX,
            layout.pad.outY,
            size,
            size,
        )
        assertTrue(arrow.inside(size, size))
        assertTrue(arrow.tipX < layout.pad.x)
        assertTrue(arrow.tipX >= 0f)
        val along = layout.pad.outX * (arrow.tipX - (arrow.leftX + arrow.rightX) / 2f) +
            layout.pad.outY * (arrow.tipY - (arrow.leftY + arrow.rightY) / 2f)
        assertTrue(along > 2f)
    }

    @Test
    fun anOffMapAircraftArrowStaysInsideTheMinimap() {
        val width = 120f
        val height = 80f
        val layout = minimapLayout(
            aircraftX = 300f,
            aircraftZ = 40f,
            yawDeg = 15f,
            homeX = 0f,
            homeZ = 0f,
            sizePx = minOf(width, height),
            marginPx = 8f,
        )
        val origin = minimapOrigin(width, height)
        for (mark in listOf(layout.aircraft, layout.pad)) {
            assertTrue(mark.offMap)
            val arrow = mapEdgeArrow(
                mark.x + origin.x,
                mark.y + origin.y,
                mark.outX,
                mark.outY,
                width,
                height,
            )
            assertTrue(arrow.inside(width, height))
            val along = mark.outX * (arrow.tipX - (arrow.leftX + arrow.rightX) / 2f) +
                mark.outY * (arrow.tipY - (arrow.leftY + arrow.rightY) / 2f)
            assertTrue(along > 2f)
        }
        assertEquals(15f, layout.yawDeg, 0.01f)
    }

    @Test
    fun aShortHopLeavesBothMarksOffTheEdge() {
        val layout = minimapLayout(
            aircraftX = 4f,
            aircraftZ = 6f,
            yawDeg = 20f,
            homeX = 0f,
            homeZ = 0f,
            sizePx = 80f,
            marginPx = 8f,
        )
        assertFalse(layout.aircraft.offMap)
        assertFalse(layout.pad.offMap)
        assertTrue(layout.aircraft.x > layout.pad.x)
        assertTrue(layout.aircraft.y < layout.pad.y)
        assertEquals(20f, layout.yawDeg, 0.01f)
    }

    @Test
    fun theHorizonStaysLevel() {
        val ahead = cameraPoint(0f, 2f, 20f, 0f, 2f, 0f, yawDeg = 0f, gimbalDeg = 0f)
        val right = cameraPoint(10f, 2f, 10f, 0f, 2f, 0f, yawDeg = 0f, gimbalDeg = 0f)
        assertNotNull(ahead)
        assertNotNull(right)
        assertEquals(0f, ahead!!.y, 0.05f)
        assertEquals(0f, right!!.y, 0.05f)
        assertTrue(right.x > 0f)
    }
}
