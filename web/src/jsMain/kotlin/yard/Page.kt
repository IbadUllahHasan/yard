package yard.drone.web

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.asList
import kotlin.math.abs

/** A new element, inside [into] when that is given. */
internal fun make(tag: String, look: String = "", text: String? = null, into: Element? = null): HTMLElement {
    val made = document.createElement(tag) as HTMLElement
    if (look.isNotEmpty()) made.className = look
    if (text != null) made.textContent = text
    into?.appendChild(made)
    return made
}

/** A button. [name] finds it again when the page around it is made anew. */
internal fun button(into: Element, look: String, text: String, name: String = text, act: () -> Unit): HTMLElement {
    val made = make("button", look, text, into)
    made.setAttribute("data-name", name)
    made.addEventListener("click", { act() })
    return made
}

/** A choice in one row, as in the app. */
internal fun <T> choice(into: Element, title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    val row = make("div", "choice", into = into)
    make("span", "", title, row)
    for (option in options) {
        val on = option == selected
        button(row, if (on) "chip on" else "chip", label(option), "$title ${label(option)}") { onSelect(option) }.setAttribute("aria-pressed", "$on")
    }
}

/** A part of the page that is made anew when what it shows has changed, and at no other time. */
internal class Redrawn(private val at: HTMLElement, private val fill: (HTMLElement) -> Unit) {
    private var shown: Any? = null

    fun show(now: Any) {
        if (now == shown) return
        shown = now
        val scrolled = at.scrollTop
        val focused = document.activeElement?.takeIf { at.contains(it) }?.getAttribute("data-name")
        at.textContent = ""
        fill(at)
        at.scrollTop = scrolled
        if (focused != null) buttonsIn(at).firstOrNull { it.getAttribute("data-name") == focused }?.focus()
    }
}

internal fun buttonsIn(at: Element): List<HTMLElement> =
    at.querySelectorAll("button, a").asList().map { it as HTMLElement }.filter { it.offsetParent != null && !it.hasAttribute("disabled") }

/** Moves through the menus with a gamepad, which a browser does not do by itself. */
internal object PadFocus {
    /** What lies on top comes first. */
    private val PAGES = listOf("controls", "settings", "menu", "summary", "choose", "welcome")
    private const val PICKED = "picked"

    private fun page(): HTMLElement? = PAGES.map(::find).firstOrNull { it.offsetParent != null }

    /** The page of the controls lies over other pages, and a flight that has ended has no use for the buttons. */
    val takesAll: Boolean get() = page()?.id.let { it == "controls" || it == "summary" }

    private fun picked(page: HTMLElement) = document.querySelector(".$PICKED")?.let { it as HTMLElement }?.takeIf { page.contains(it) && it.offsetParent != null }

    /** Presses what is picked, or else the main button. */
    fun press() {
        val page = page() ?: return
        (picked(page) ?: buttonsIn(page).firstOrNull { it.classList.contains("main") })?.click()
    }

    fun back() = page()?.let { page -> buttonsIn(page).firstOrNull { it.classList.contains("back") }?.click() }

    /** To the nearest button that way. [right] and [down] are −1, 0 or 1. */
    fun move(right: Int, down: Int) {
        val page = page() ?: return
        val all = buttonsIn(page)
        val from = picked(page) ?: return pick(all.firstOrNull { it.classList.contains("main") } ?: all.firstOrNull() ?: return)
        val here = from.getBoundingClientRect()
        val x = here.left + here.width / 2
        val y = here.top + here.height / 2
        val next = all.filter { it !== from }.mapNotNull { one ->
            val box = one.getBoundingClientRect()
            val dx = box.left + box.width / 2 - x
            val dy = box.top + box.height / 2 - y
            val along = dx * right + dy * down
            if (along < 4) null else one to along + 2.5 * abs(if (right != 0) dy else dx)
        }.minByOrNull { it.second }?.first
        if (next != null) pick(next)
    }

    private fun pick(one: HTMLElement) {
        document.querySelector(".$PICKED")?.classList?.remove(PICKED)
        one.classList.add(PICKED)
        one.scrollIntoView(js("({block: 'nearest'})"))
    }

    init {
        // Whoever goes on with a finger or the mouse needs no frame around a button.
        window.addEventListener("pointerdown", { document.querySelector(".$PICKED")?.classList?.remove(PICKED) })
    }
}
