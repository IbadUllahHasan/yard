package androidx.compose.ui.graphics

class Color(val red: Float, val green: Float, val blue: Float, val alpha: Float = 1f) {
    constructor(argb: Long) : this(part(argb, 16), part(argb, 8), part(argb, 0), part(argb, 24))
    constructor(red: Int, green: Int, blue: Int) : this(red / 255f, green / 255f, blue / 255f)

    fun copy(alpha: Float = this.alpha, red: Float = this.red, green: Float = this.green, blue: Float = this.blue) = Color(red, green, blue, alpha)

    override fun equals(other: Any?) =
        other is Color && red == other.red && green == other.green && blue == other.blue && alpha == other.alpha

    override fun hashCode(): Int = ((red.hashCode() * 31 + green.hashCode()) * 31 + blue.hashCode()) * 31 + alpha.hashCode()

    companion object {
        val White = Color(1f, 1f, 1f)
        val Black = Color(0f, 0f, 0f)
    }
}

private fun part(argb: Long, shift: Int) = ((argb shr shift).toInt() and 0xFF) / 255f
