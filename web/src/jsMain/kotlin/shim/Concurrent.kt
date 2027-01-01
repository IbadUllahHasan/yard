package java.util.concurrent

fun interface Executor {
    fun execute(task: () -> Unit)
}

/** There is only one thread here, so any list will do. */
class ConcurrentLinkedQueue<T> : AbstractMutableCollection<T>() {
    private val items = ArrayDeque<T>()
    override val size: Int get() = items.size

    override fun add(element: T): Boolean = items.add(element)

    override fun iterator(): MutableIterator<T> = items.iterator()

    override fun clear() = items.clear()

    fun poll(): T? = items.removeFirstOrNull()
}
