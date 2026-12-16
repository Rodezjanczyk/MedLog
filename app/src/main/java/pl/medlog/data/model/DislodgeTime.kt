package pl.medlog.data.model

import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * When a sensor fell off, as the user said it. Quick buttons, the minutes field and the date
 * picker all set this one value. Pure — tested in DislodgeTimeTest.
 */
sealed interface DislodgeTime {
    /** Counted back from the moment of saving. Null = the minutes field is empty. */
    data class MinutesAgo(val minutes: Int?) : DislodgeTime

    data class Exact(val at: Instant) : DislodgeTime

    /** Replacement only: the old one came off when the new one was applied. */
    data object WithReplacement : DislodgeTime

    enum class Problem(val plLabel: String) {
        MISSING("Wpisz, ile minut temu wypadł."),
        BEFORE_APPLIED("To wcześniej niż założenie tego sensora."),
        IN_FUTURE("Ten czas jest w przyszłości."),
        AFTER_REPLACEMENT("To później niż założenie nowego sensora."),
    }

    /** [at] = the resolved time (null only when nothing was entered); save only if [problem] is null. */
    data class Resolved(val at: Instant?, val problem: Problem?)

    /**
     * @param appliedAt when the sensor that fell off was applied
     * @param replacedAt when the new one was applied; null if there is no new one yet
     */
    fun resolve(now: Instant, appliedAt: Instant, replacedAt: Instant? = null): Resolved {
        val at = when (this) {
            is MinutesAgo -> minutes?.let { now.minus(Duration.ofMinutes(it.toLong())) }
            is Exact -> at
            WithReplacement -> replacedAt ?: now
        } ?: return Resolved(null, Problem.MISSING)

        // The pickers and labels work in whole minutes, so compare in minutes: "14:05" is fine for
        // a sensor applied at 14:05:30. The saved value is then pulled back inside the limits.
        val minute = at.toMinute()
        val problem = when {
            minute < appliedAt.toMinute() -> Problem.BEFORE_APPLIED
            minute > now.toMinute() -> Problem.IN_FUTURE
            replacedAt != null && minute > replacedAt.toMinute() -> Problem.AFTER_REPLACEMENT
            else -> null
        }
        if (problem != null) return Resolved(at, problem)
        val latest = if (replacedAt != null) minOf(now, replacedAt) else now
        return Resolved(at.coerceAtMost(latest).coerceAtLeast(appliedAt), null)
    }

    companion object {
        val quickMinutes = listOf(0, 15, 30, 60)

        fun quickLabel(minutes: Int): String = when (minutes) {
            0 -> "Teraz"
            60 -> "1 godz. temu"
            else -> "$minutes min temu"
        }

        /** Text of the "Ile minut temu" field: digits only, up to 5 of them (about two months). */
        fun parseMinutes(text: String): MinutesAgo =
            MinutesAgo(text.filter { it in '0'..'9' }.take(5).toIntOrNull())
    }
}

private fun Instant.toMinute(): Instant = truncatedTo(ChronoUnit.MINUTES)
