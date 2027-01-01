package yard.drone.web

import kotlinx.browser.window
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Uint8Array
import java.nio.ByteBuffer
import kotlin.js.Json
import kotlin.js.Promise

/** Everything the flight needs beside its own code. The page says in `data-files` how large each one is. */
internal class Files(private val sizes: Map<String, Int>) {
    private val loaded = HashMap<String, ArrayBuffer>()
    private var bytes = 0

    /** From 0 to 1. */
    val share: Float get() = (bytes.toFloat() / sizes.values.sum().coerceAtLeast(1)).coerceAtMost(1f)

    operator fun get(name: String): ByteBuffer = ByteBuffer.of(loaded.getValue(name))

    fun memory(name: String): ArrayBuffer = loaded.getValue(name)

    /** Lets go of a file that has done its part. */
    fun drop(name: String) = loaded.remove(name)

    fun load(): Promise<Unit> = Promise.all(sizes.keys.map(::fetch).toTypedArray()).then { unpack() }

    private fun fetch(name: String): Promise<Unit> {
        return window.fetch(name).then { answer ->
            if (!answer.ok) throw Exception("$name: ${answer.status}")
            val stream = answer.asDynamic().body
            if (stream == null) answer.arrayBuffer().then { keep(name, it, it.byteLength) } else read(name, stream.getReader())
        }.unsafeCast<Promise<Unit>>()
    }

    /** Piece by piece, so that the pilot sees it coming. */
    private fun read(name: String, reader: dynamic): Promise<Unit> {
        val pieces = ArrayList<Uint8Array>()
        fun next(): Promise<Unit> = reader.read().unsafeCast<Promise<Any>>().then { got: Any ->
            val piece: dynamic = got
            if (piece.done.unsafeCast<Boolean>()) {
                val whole = Uint8Array(pieces.sumOf { it.length })
                var at = 0
                for (one in pieces) {
                    whole.set(one, at)
                    at += one.length
                }
                keep(name, whole.buffer, 0)
            } else {
                val part = piece.value.unsafeCast<Uint8Array>()
                pieces += part
                bytes += part.length
                next()
            }
        }.unsafeCast<Promise<Unit>>()
        return next()
    }

    private fun keep(name: String, memory: ArrayBuffer, more: Int) {
        loaded[name] = memory
        bytes += more
    }

    /**
     * The materials and the drone come as text in one file, because some hosts refuse files of a kind they don't know.
     */
    private fun unpack() {
        val packed = JSON.parse<Json>(Uint8Array(loaded.remove(PACK)!!).let { TextDecoder().decode(it) })
        for (name in js("Object.keys")(packed).unsafeCast<Array<String>>()) {
            val raw: dynamic = window.atob(packed[name].unsafeCast<String>())
            val out = Uint8Array(raw.length.unsafeCast<Int>())
            val to: dynamic = out
            for (i in 0 until out.length) to[i] = raw.charCodeAt(i)
            loaded[name] = out.buffer
        }
    }

    private companion object {
        const val PACK = "materials.json"
    }
}

private external class TextDecoder {
    fun decode(bytes: Uint8Array): String
}
