package yard.drone.app.usb

import org.junit.Assert.assertEquals
import org.junit.Test
import yard.drone.app.usb.AutoConnect.Step
import yard.drone.app.usb.ConnectPlan.Choice

class AutoConnectTest {
    private val remote = ConnectPlan.Device(0x2CA3, 9, "remote")
    private val auto = AutoConnect()

    @Test
    fun aRemoteThatIsPluggedInLateIsStillFound() {
        for (second in 0..60) assertEquals(Step.Rest, auto.next(Choice.None, false, second * 1000L))
        assertEquals(Step.Ask(remote), auto.next(Choice.Ask(remote), false, 61_000))
        assertEquals(Step.Open(remote), auto.next(Choice.Ready(remote), false, 62_000))
    }

    @Test
    fun androidsQuestionComesOnceUntilTheCableGoesInAgain() {
        assertEquals(Step.Ask(remote), auto.next(Choice.Ask(remote), false, 0))
        assertEquals(Step.Rest, auto.next(Choice.Ask(remote), false, 9_000))
        auto.pressed()
        assertEquals(Step.Ask(remote), auto.next(Choice.Ask(remote), false, 10_000))
        auto.next(Choice.None, false, 11_000)
        assertEquals(Step.Ask(remote), auto.next(Choice.Ask(remote), false, 12_000))
    }

    @Test
    fun aLiveLinkIsLeftAloneAndAFailedOneIsTriedAgain() {
        assertEquals(Step.Rest, auto.next(Choice.Ready(remote), true, 5_000))
        auto.failed(6_000)
        assertEquals(Step.Rest, auto.next(Choice.Ready(remote), false, 7_000))
        assertEquals(Step.Open(remote), auto.next(Choice.Ready(remote), false, 8_000))
    }

    @Test
    fun disconnectHoldsUntilThePilotConnectsOrPlugsInAgain() {
        auto.stop()
        assertEquals(Step.Rest, auto.next(Choice.Ready(remote), false, 60_000))
        auto.next(Choice.None, false, 61_000)
        assertEquals(Step.Open(remote), auto.next(Choice.Ready(remote), false, 62_000))
        auto.stop()
        auto.pressed()
        assertEquals(Step.Open(remote), auto.next(Choice.Ready(remote), false, 63_000))
        auto.stop()
        auto.shown()
        assertEquals("back from another app", Step.Open(remote), auto.next(Choice.Ready(remote), false, 64_000))
    }
}
