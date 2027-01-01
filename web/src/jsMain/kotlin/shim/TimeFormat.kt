package java.time.format

import java.util.Locale

/** Yard writes its dates in one way only. See [java.time.LocalDate.format]. */
class DateTimeFormatter private constructor() {
    companion object {
        @Suppress("UNUSED_PARAMETER")
        fun ofPattern(pattern: String, locale: Locale) = DateTimeFormatter()
    }
}
