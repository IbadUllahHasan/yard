@file:Suppress("unused")

package kotlin

import java.io.InputStream
import java.io.OutputStream
import kotlin.js.Date
import kotlin.math.floor
import kotlin.math.pow

/*
 * Names that Kotlin knows by itself on Android. They are in one of its own packages so that the app's files
 * find them here too, without an import.
 */

object Math {
    const val PI = kotlin.math.PI

    fun toRadians(degrees: Double): Double = degrees * (kotlin.math.PI / 180.0)

    fun toDegrees(radians: Double): Double = radians * (180.0 / kotlin.math.PI)

    fun pow(value: Double, power: Double): Double = value.pow(power)

    fun floorMod(value: Int, by: Int): Int = value.mod(by)

    fun floorMod(value: Long, by: Long): Long = value.mod(by)

    fun round(value: Float): Int = floor(value + 0.5f).toInt()
}

object System {
    fun currentTimeMillis(): Long = Date.now().toLong()
}

/** There is one thread, so nobody else is looking. */
annotation class Volatile

annotation class Synchronized

/** The few kinds that Yard uses: `%s`, `%d`, `%.1f`, `%02d`, `%04x` and a sign in front. */
fun String.format(vararg values: Any?): String {
    var next = 0
    return Regex("%(\\+?)(0?)(\\d*)(?:\\.(\\d+))?([sdfx%])").replace(this) { found ->
        val (sign, zero, width, places, kind) = found.destructured
        if (kind == "%") return@replace "%"
        val value = values[next++]
        val number = value as? Number
        val text = when (kind) {
            "f" -> fixed(number!!.toDouble(), if (places.isEmpty()) 6 else places.toInt())
            "x" -> number!!.toInt().toUInt().toString(16)
            else -> value.toString()
        }
        val signed = if (sign.isNotEmpty() && number != null && !text.startsWith("-")) "+$text" else text
        if (width.isEmpty()) signed else signed.padStart(width.toInt(), if (zero.isNotEmpty()) '0' else ' ')
    }
}

private fun fixed(value: Double, places: Int): String = value.asDynamic().toFixed(places).unsafeCast<String>()

fun <T : InputStream> T.buffered(): T = this

fun <T : OutputStream> T.buffered(): T = this
