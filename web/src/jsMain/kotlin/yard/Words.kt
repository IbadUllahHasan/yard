package yard.drone.web

import yard.drone.app.input.PadJob
import yard.drone.app.ui.YardViewModel

/** Says what the app says about sticks and buttons, for whatever the pilot has in hand. */
internal class Words(private val model: YardViewModel, private val device: () -> Device) {
    fun of(text: String): String = when (device()) {
        Device.TOUCH -> text
        Device.KEYS -> KEYS[text] ?: PARTS.entries.fold(text) { said, (from, to) -> said.replace(from, to) }
        Device.PAD -> forPad(text)
    }

    private fun forPad(text: String): String {
        val home = model.controller.buttonOf(PadJob.TAKE_OFF) ?: return text
        val down = model.controller.buttonOf(PadJob.TILT_DOWN) ?: return text
        return text.replace("Pull the slider on the right edge down", "Hold $down")
            .replace("Tap Land, then hold Return home.", "Press $home to return home.")
            .replace("tap Land and hold Return home", "press $home to return home")
    }

    private companion object {
        /** The build checks that the app still says what is on the left. */
        val KEYS = mapOf(
            "Push the left stick up to take off, then let go. The drone holds still by itself." to
                "Hold W to take off, then let go. The drone holds still by itself.",
            "Push the left stick up again, until you are 4 m high." to
                "Hold W again, until you are 4 m high.",
            "Push the left stick to the right, until the orange ring is in front of you." to
                "Hold D to turn right, until the orange ring is in front of you.",
            "Push the right stick up to fly forward through the ring." to
                "Hold the up arrow to fly forward through the ring.",
            "Push the right stick to the left to slide sideways to the next ring." to
                "Hold the left arrow to slide sideways to the next ring.",
            "Pull the slider on the right edge down to look straight down." to
                "Hold E to look straight down. Q looks up again.",
            "Tap Land, then hold Return home. The drone flies back and lands by itself." to
                "Press H to return home. The drone flies back and lands by itself.",
            "Four corners with only the right stick. Ease it, don't flick it." to
                "Four corners with only the arrow keys. Slow down before each one.",
            "Fly to the first corner. Leave the left stick alone after the climb." to
                "Fly to the first corner. Use only the arrow keys after the climb.",
            "Fly around the pad and keep the nose on it. Both sticks at once." to
                "Fly around the pad and keep the nose on it. Both hands at once.",
            "Right stick sideways, and a little left stick to keep facing the pad." to
                "Hold the left or right arrow, and tap A or D to keep facing the pad.",
            "No signal! Let go of the sticks. The drone stops, and then flies home by itself." to
                "No signal! Let go of the keys. The drone stops, and then flies home by itself.",
            "Low battery. Fly home now, or tap Land and hold Return home." to
                "Low battery. Fly home now, or press H to return home.",
            "Let go of the sticks" to
                "Let go of the keys",
        )
        val PARTS = mapOf("Push the left stick up" to "Hold W", "sudden stick moves" to "sudden moves", "Smooth sticks" to "Smooth flying")
    }
}
