package android.content

import kotlinx.browser.window

/** The browser's own small store. It is missing in some private windows, and then nothing is kept. */
class SharedPreferences(name: String) {
    private val start = "yard.$name."

    /** A letter in front says what kind of value it is, because the browser keeps only text. */
    private fun read(text: String): Any? = text.drop(1).let {
        when (text.firstOrNull()) {
            'i' -> it.toIntOrNull()
            'l' -> it.toLongOrNull()
            'f' -> it.toFloatOrNull()
            'b' -> it == "true"
            's' -> it
            else -> null
        }
    }

    private fun find(key: String): Any? = try {
        window.localStorage.getItem(start + key)?.let(::read)
    } catch (_: Throwable) {
        null
    }

    val all: Map<String, Any?>
        get() = try {
            val store = window.localStorage
            (0 until store.length).mapNotNull { store.key(it) }.filter { it.startsWith(start) }.associate { it.removePrefix(start) to read(store.getItem(it).orEmpty()) }
        } catch (_: Throwable) {
            emptyMap()
        }

    fun contains(key: String) = find(key) != null

    fun getInt(key: String, otherwise: Int): Int = (find(key) as? Number)?.toInt() ?: otherwise

    fun getLong(key: String, otherwise: Long): Long = (find(key) as? Number)?.toLong() ?: otherwise

    fun getFloat(key: String, otherwise: Float): Float = (find(key) as? Number)?.toFloat() ?: otherwise

    fun getBoolean(key: String, otherwise: Boolean): Boolean = find(key) as? Boolean ?: otherwise

    fun getString(key: String, otherwise: String?): String? = find(key) as? String ?: otherwise

    fun edit() = Editor()

    inner class Editor {
        private val changes = ArrayList<Pair<String, String?>>()

        private fun put(key: String, value: String?) = apply { changes += key to value }

        fun putInt(key: String, value: Int) = put(key, "i$value")

        fun putLong(key: String, value: Long) = put(key, "l$value")

        fun putFloat(key: String, value: Float) = put(key, "f$value")

        fun putBoolean(key: String, value: Boolean) = put(key, "b$value")

        fun putString(key: String, value: String?) = put(key, value?.let { "s$it" })

        fun remove(key: String) = put(key, null)

        fun apply() {
            try {
                for ((key, value) in changes) {
                    if (value == null) window.localStorage.removeItem(start + key) else window.localStorage.setItem(start + key, value)
                }
            } catch (_: Throwable) {
                // Full, or not allowed.
            }
        }
    }
}

open class Context {
    val filesDir: java.io.File? = java.io.File(null, "files")

    fun getSharedPreferences(name: String, @Suppress("UNUSED_PARAMETER") mode: Int) = SharedPreferences(name)

    companion object {
        const val MODE_PRIVATE = 0
    }
}
