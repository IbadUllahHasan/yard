package java.util.stream

class IntStream private constructor(private val numbers: IntRange) {
    fun parallel(): IntStream = this

    fun forEach(work: (Int) -> Unit) = numbers.forEach(work)

    companion object {
        fun range(from: Int, until: Int) = IntStream(from until until)
    }
}
