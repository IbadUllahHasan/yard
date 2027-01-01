package java.nio

import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.DataView
import org.khronos.webgl.Int8Array
import org.khronos.webgl.Uint8Array

enum class ByteOrder {
    BIG_ENDIAN,
    LITTLE_ENDIAN;

    companion object {
        // Every browser there is runs on a chip of this kind.
        fun nativeOrder(): ByteOrder = LITTLE_ENDIAN
    }
}

/** As much of Java's buffer as Yard uses, on top of the browser's own memory. */
class ByteBuffer private constructor(private val memory: ArrayBuffer) {
    private val view = DataView(memory)
    private val all = Int8Array(memory)
    private var little = false
    private var limit = memory.byteLength
    private var at = 0

    fun order(order: ByteOrder): ByteBuffer = apply { little = order == ByteOrder.LITTLE_ENDIAN }

    fun put(value: Byte): ByteBuffer = apply { view.setInt8(at++, value) }

    fun put(index: Int, value: Byte): ByteBuffer = apply { view.setInt8(index, value) }

    fun put(bytes: ByteArray): ByteBuffer = apply {
        all.set(bytes.unsafeCast<Int8Array>(), at)
        at += bytes.size
    }

    fun putShort(value: Short): ByteBuffer = apply {
        view.setInt16(at, value, little)
        at += 2
    }

    fun putInt(value: Int): ByteBuffer = apply {
        view.setInt32(at, value, little)
        at += 4
    }

    fun putFloat(value: Float): ByteBuffer = apply {
        view.setFloat32(at, value, little)
        at += 4
    }

    fun get(): Byte = view.getInt8(at++)

    val short: Short get() = view.getInt16(at, little).also { at += 2 }

    fun flip(): ByteBuffer = apply {
        limit = at
        at = 0
    }

    fun remaining(): Int = limit - at

    fun duplicate(): ByteBuffer = ByteBuffer(memory).also {
        it.limit = limit
        it.at = at
    }

    /** What lies between here and the end, without a copy. */
    fun bytes(): Uint8Array = Uint8Array(memory, at, limit - at)

    companion object {
        fun allocateDirect(size: Int): ByteBuffer = ByteBuffer(ArrayBuffer(size))

        fun of(memory: ArrayBuffer): ByteBuffer = ByteBuffer(memory)
    }
}
