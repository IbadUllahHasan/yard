package yard.drone.app.usb

/** Which plugged-in device to open, before Android permission dialogs. */
object ConnectPlan {
    const val PREFERRED_VENDOR = 0x2CA3

    /** Without a [serial] channel it is something else, such as a gamepad, which Android reads by itself. */
    data class Device(val vendorId: Int, val productId: Int, val key: String, val serial: Boolean = true)

    sealed interface Choice {
        data object None : Choice
        data class Ask(val device: Device) : Choice
        data class Ready(val device: Device) : Choice
    }

    fun decide(devices: List<Device>, permitted: Set<String>): Choice {
        val device = devices.firstOrNull { it.vendorId == PREFERRED_VENDOR } ?: devices.firstOrNull { it.serial } ?: return Choice.None
        return if (device.key in permitted) Choice.Ready(device) else Choice.Ask(device)
    }

    /** Android 12 and later require a mutable pending intent for USB permission. */
    fun mutablePermission(sdkInt: Int): Boolean = sdkInt >= 31
}
