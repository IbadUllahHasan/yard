package java.time

import java.time.format.DateTimeFormatter
import kotlin.js.Date

data class LocalDate(private val days: Long) {
    fun toEpochDay(): Long = days

    fun format(@Suppress("UNUSED_PARAMETER") how: DateTimeFormatter): String {
        val date = Date(days.toDouble() * DAY_MS)
        return "${date.getUTCDate()} ${MONTHS[date.getUTCMonth()]} ${date.getUTCFullYear()}"
    }

    companion object {
        private const val DAY_MS = 86_400_000.0
        private val MONTHS = listOf(
            "January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December",
        )

        fun now(): LocalDate = Date().let { LocalDate((Date.UTC(it.getFullYear(), it.getMonth(), it.getDate()) / DAY_MS).toLong()) }

        fun of(year: Int, month: Int, day: Int) = LocalDate((Date.UTC(year, month - 1, day) / DAY_MS).toLong())

        fun ofEpochDay(day: Long) = LocalDate(day)
    }
}
