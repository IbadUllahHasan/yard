package yard.drone.app.usb

/**
 * Keeps looking for the remote while Yard is on the screen, so it does not matter whether the cable or the
 * app comes first. A live link is left alone, and a link that fails is tried again.
 */
internal class AutoConnect {
    sealed interface Step {
        data object Rest : Step
        data class Ask(val device: ConnectPlan.Device) : Step
        data class Open(val device: ConnectPlan.Device) : Step
    }

    /** Android's question comes once for each time the cable goes in. A pilot who said no is not asked over and over. */
    private var asked: String? = null
    private var stopped = false
    private var notBefore = 0L

    fun next(choice: ConnectPlan.Choice, busy: Boolean, nowMs: Long): Step = when (choice) {
        ConnectPlan.Choice.None -> {
            pressed()
            Step.Rest
        }
        is ConnectPlan.Choice.Ask ->
            if (busy || stopped || asked == choice.device.key) Step.Rest
            else {
                asked = choice.device.key
                Step.Ask(choice.device)
            }
        is ConnectPlan.Choice.Ready -> if (busy || stopped || nowMs < notBefore) Step.Rest else Step.Open(choice.device)
    }

    fun failed(nowMs: Long) {
        notBefore = nowMs + AGAIN_MS
    }

    /** The pilot tapped Connect, or the cable went in again. Everything may be tried from the start. */
    fun pressed() {
        asked = null
        stopped = false
        notBefore = 0L
    }

    /** Yard is on the screen again. That is a new start, but a no to Android's question still counts. */
    fun shown() {
        stopped = false
        notBefore = 0L
    }

    /** The pilot tapped Disconnect. It holds until they connect, plug in again or come back to Yard. */
    fun stop() {
        stopped = true
    }

    companion object {
        const val LOOK_MS = 1_000L
        const val AGAIN_MS = 2_000L
    }
}
