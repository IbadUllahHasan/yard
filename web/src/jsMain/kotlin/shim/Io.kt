package java.io

open class IOException(message: String? = null) : Exception(message)

/** A browser has no files for a page to keep, so there never is one. */
class File(private val folder: File?, private val name: String) {
    val isFile = false

    fun mkdirs() = false

    fun inputStream(): InputStream = throw IOException("There is no file $name")

    fun outputStream(): OutputStream = throw IOException("$name cannot be written")
}

abstract class InputStream {
    abstract fun read(): Int
}

abstract class OutputStream {
    abstract fun write(value: Int)
}

class ByteArrayOutputStream : OutputStream() {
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

    override fun close() = Unit
}
