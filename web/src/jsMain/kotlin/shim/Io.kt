package java.io

import kotlinx.browser.window

open class IOException(message: String? = null) : Exception(message)

/** A browser has no files for a page to keep, so these are in its small store, as text. */
class File(folder: File?, name: String) {
    private val key: String = (folder?.key ?: "yard.file") + "." + name
    val isFile: Boolean
        get() = try {
            window.localStorage.getItem(key) != null
        } catch (_: Throwable) {
            false
        }

    fun mkdirs() = true

    fun inputStream(): InputStream {
        val packed = window.localStorage.getItem(key) ?: throw IOException("There is no file $key")
        val raw = try {
            window.atob(packed)
        } catch (_: Throwable) {
            throw IOException("$key cannot be read")
        }
        return object : InputStream() {
            private var at = 0

            override fun read(): Int = if (at < raw.length) raw[at++].code else throw IOException("$key ends too early")
        }
    }

    /** It is there once the stream is closed. */
    fun outputStream(): OutputStream = object : ByteArrayOutputStream() {
        override fun close() {
            val raw = StringBuilder()
            for (byte in toByteArray()) raw.append((byte.toInt() and 0xFF).toChar())
            try {
                window.localStorage.setItem(key, window.btoa(raw.toString()))
            } catch (_: Throwable) {
                throw IOException("$key cannot be written")
            }
        }
    }
}

abstract class InputStream {
    abstract fun read(): Int
}

abstract class OutputStream {
    abstract fun write(value: Int)

    open fun close() = Unit
}

open class ByteArrayOutputStream : OutputStream() {
    private val bytes = ArrayList<Byte>()

    override fun write(value: Int) {
        bytes += value.toByte()
    }

    fun toByteArray(): ByteArray = bytes.toByteArray()
}

class DataInputStream(private val from: InputStream) : AutoCloseable {
    fun readInt(): Int {
        var value = 0
        repeat(4) { value = (value shl 8) or from.read() }
        return value
    }

    fun readLong(): Long = (readInt().toLong() shl 32) or (readInt().toLong() and 0xFFFFFFFFL)

    fun readFloat(): Float = Float.fromBits(readInt())

    override fun close() = Unit
}

class DataOutputStream(private val into: OutputStream) : AutoCloseable {
    fun writeByte(value: Int) = into.write(value and 0xFF)

    fun writeShort(value: Int) {
        writeByte(value shr 8)
        writeByte(value)
    }

    fun writeInt(value: Int) {
        writeShort(value shr 16)
        writeShort(value)
    }

    fun writeLong(value: Long) {
        writeInt((value shr 32).toInt())
        writeInt(value.toInt())
    }

    fun writeFloat(value: Float) = writeInt(value.toBits())

    override fun close() = into.close()
}
