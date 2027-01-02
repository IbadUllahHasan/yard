package yard.drone.web

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.CanvasTextAlign
import org.w3c.dom.CanvasTextBaseline
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.LEFT
import org.w3c.dom.RIGHT
import org.w3c.dom.TOP
import org.w3c.files.Blob
import org.w3c.files.File
import org.w3c.files.FilePropertyBag
import yard.drone.app.ui.DailyResult
import yard.drone.app.ui.raceClock

/** Shares a picture of today's score. It looks as the app's does, but leads to the website. */
internal object ScoreCard {
    private const val SIDE = 1080
    private const val MAP = 560.0
    private const val EDGE = 72.0
    private const val HOME_PAGE = "ibadullahhasan.github.io/yard"
    private const val QUIET = "#aebbc5"

    /** Tells [say] what became of it, or null when there is nothing to tell. */
    fun share(result: DailyResult, say: (String?) -> Unit) = draw(result).asDynamic().toBlob({ file: Blob? ->
        if (file != null) hand(file, "${result.score} points in today's Yard challenge. Can you beat it? https://$HOME_PAGE", say)
    }, "image/png")

    private fun hand(file: Blob, text: String, say: (String?) -> Unit) {
        fun save() = Saving.save(file, "yard-daily.png") { say(if (it) "Saved in your downloads" else null) }
        val browser: dynamic = window.navigator
        val what: dynamic = js("({})")
        what.files = arrayOf(File(arrayOf(file), "yard-daily.png", FilePropertyBag(type = "image/png")))
        what.text = text
        val can = try {
            browser.canShare != null && browser.canShare(what).unsafeCast<Boolean>()
        } catch (_: Throwable) {
            false
        }
        if (!can) return save()
        // Whoever closes the list of apps does not want the file either.
        browser.share(what).catch { why: dynamic -> if (why.name != "AbortError") save() }
    }

    private fun draw(result: DailyResult): HTMLCanvasElement {
        val sheet = document.createElement("canvas") as HTMLCanvasElement
        sheet.width = SIDE
        sheet.height = SIDE
        val pen = sheet.pen()
        val right = SIDE - EDGE
        pen.fillStyle = "#10161b"
        pen.fillRect(0.0, 0.0, SIDE.toDouble(), SIDE.toDouble())
        pen.fillStyle = ORANGE
        pen.fillRect(0.0, 0.0, SIDE.toDouble(), 14.0)
        pen.textBaseline = CanvasTextBaseline.TOP
        fun write(text: String, x: Double, y: Double, size: Int, color: String = "#fff", weight: Int = 700) {
            pen.font = "$weight ${size}px Roboto, system-ui, -apple-system, \"Segoe UI\", sans-serif"
            pen.fillStyle = color
            pen.textAlign = if (x == right) CanvasTextAlign.RIGHT else CanvasTextAlign.LEFT
            pen.fillText(text, x, y)
        }
        write("Yard", EDGE, 64.0, 60, weight = 800)
        write("Daily challenge", right, 64.0, 34)
        write(result.day.title, right, 108.0, 30, QUIET, 500)
        pen.save()
        pen.translate(EDGE, 180.0)
        drawCourse(pen, result.day, MAP)
        pen.restore()
        val left = EDGE + MAP + 48
        write("${result.score}", left, 184.0, 120, ORANGE, 800)
        write("points", left, 314.0, 36, QUIET, 500)
        write("Gates", left, 410.0, 28, QUIET, 500)
        write(raceClock(result.seconds), left, 448.0, 54)
        write("Landing", left, 538.0, 28, QUIET, 500)
        write("${result.landing} of 100", left, 576.0, 54)
        if (result.streak > 1) write("${result.streak} days in a row", left, 674.0, 34, "#ffc845")
        write("${result.day.about}.", EDGE, 796.0, 34)
        write("Can you beat it? Same flight for everyone today.", EDGE, 848.0, 32, QUIET, 500)
        pen.fillStyle = "#2c363e"
        pen.fillRect(EDGE, 929.0, right - EDGE, 2.0)
        write("Free drone simulator", EDGE, 962.0, 30, QUIET, 500)
        write(HOME_PAGE, right, 962.0, 30)
        return sheet
    }
}
