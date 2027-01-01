package androidx.compose.ui.geometry

data class Offset(val x: Float, val y: Float) {
    operator fun plus(other: Offset) = Offset(x + other.x, y + other.y)

    operator fun minus(other: Offset) = Offset(x - other.x, y - other.y)

    operator fun times(by: Float) = Offset(x * by, y * by)

    operator fun div(by: Float) = Offset(x / by, y / by)

    companion object {
        val Zero = Offset(0f, 0f)
    }
}

data class Size(val width: Float, val height: Float) {
    operator fun times(by: Float) = Size(width * by, height * by)
}

data class Rect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    constructor(at: Offset, size: Size) : this(at.x, at.y, at.x + size.width, at.y + size.height)

    val topLeft: Offset get() = Offset(left, top)
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val size: Size get() = Size(width, height)
}
