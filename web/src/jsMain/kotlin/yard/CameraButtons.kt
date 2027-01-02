package yard.drone.web

import yard.drone.app.sim.Activity
import yard.drone.app.sim.AutoShot
import yard.drone.app.ui.Capture
import yard.drone.app.ui.YardViewModel
import yard.drone.app.ui.clock
import kotlin.math.roundToInt

/** Photo or video, automatic shots, zoom and the shutter, above the right stick. */
internal class CameraButtons(private val model: YardViewModel, private val camera: CameraWork, private val device: () -> Device) {
    private val box = Part("camera")
    private val filming = Part("filming")
    private val kinds = Part("kinds")
    private val photo = Part("kind-photo")
    private val video = Part("kind-video")
    private val auto = Part("auto")
    private val zoom = Part("zoom")
    private val shutter = Part("shutter")
    private val captured = Part("captured")
    private val bar = Part("shots")
    private val barText = Part("shots-text")
    private val picks = Part("shots-picks")

    init {
        photo.tap { model.selectCapture(Capture.PHOTO) }
        video.tap { model.selectCapture(Capture.VIDEO) }
        auto.tap(model::toggleShotMenu)
        zoom.tap(model::nextZoom)
        shutter.tap(model::pressShutter)
        for (shot in AutoShot.entries) button(picks.at, "", shot.label) { model.startShot(shot) }
    }

    fun frame() {
        val on = model.summary == null
        box.show(on)
        val flying = model.autoShot
        bar.show(on && (flying != null || model.shotMenu && model.canShoot))
        if (!on) return
        picks.show(flying == null)
        barText.say(
            if (flying != null) "${flying.label}, ${model.shotSeconds} s. " + (if (device() == Device.KEYS) "Any flying key stops it." else "Move a stick to stop.")
            else "Put what you want to film in the middle, then pick a shot.",
        )
        filming.show(model.filming)
        filming.say("● ${clock(model.filmSeconds)}")
        // Without videos there is nothing to choose.
        kinds.show(!model.filming && camera.films)
        photo.mark("on", model.capture == Capture.PHOTO)
        video.mark("on", model.capture == Capture.VIDEO)
        auto.show(model.activity == Activity.FREE)
        auto.mark("on", model.shotMenu || flying != null)
        auto.mark("off", !model.canShoot && flying == null)
        zoom.say("${model.zoomTo.roundToInt()}×")
        zoom.mark("on", model.zoomTo > 1f)
        shutter.mark("video", model.capture == Capture.VIDEO)
        shutter.mark("rolling", model.filming)
        val last = model.captured
        captured.show(last != null)
        if (last != null) captured.say(last.text)
    }
}
