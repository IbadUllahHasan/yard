package yard.drone.web

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLAnchorElement
import org.w3c.dom.url.URL
import org.w3c.files.Blob

/** Hands files to the pilot. */
internal object Saving {
    /** Yard also runs on a private page of claude.ai, where only this may save a file. */
    private val host: dynamic = js("window.claude && window.claude.use ? window.claude.use('downloads') : null")

    /** Tells [done] whether it worked, as far as a browser says so. */
    fun save(file: Blob, name: String, done: (Boolean) -> Unit) {
        if (host == null) return done(asDownload(file, name))
        host.then({ downloads: dynamic ->
            if (downloads == null) done(asDownload(file, name)) else {
                val what: dynamic = js("({})")
                what.filename = name
                what.data = file
                downloads.save(what).then({ _: dynamic -> done(true) }, { _: dynamic -> done(false) })
            }
            Unit
        }, { _: dynamic -> done(asDownload(file, name)) })
    }

    private fun asDownload(file: Blob, name: String): Boolean = try {
        val link = document.createElement("a") as HTMLAnchorElement
        link.href = URL.createObjectURL(file)
        link.download = name
        document.body!!.appendChild(link)
        link.click()
        link.remove()
        window.setTimeout({ URL.revokeObjectURL(link.href) }, 60_000)
        true
    } catch (_: Throwable) {
        false
    }
}
