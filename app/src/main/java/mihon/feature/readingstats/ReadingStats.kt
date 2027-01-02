package mihon.feature.readingstats

import mihon.domain.readingstats.FinishedManga
import mihon.domain.readingstats.ReadingSession
import tachiyomi.domain.manga.model.MangaCover
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

data class ReadingStats(
    val overview: Overview,
    val entries: Entries,
    val days: Map<LocalDate, Day>,
    val today: LocalDate,
    /** The month of the earliest session, or null when nothing was read yet. */
    val firstMonth: YearMonth?,
)

data class Totals(val pages: Int, val time: Duration) {
    operator fun plus(other: Totals) = Totals(pages + other.pages, time + other.time)
    operator fun div(count: Int) = Totals(pages / count, time / count)

    /** Minutes per page, or null when no page was read. */
    val minutesPerPage: Double?
        get() = if (pages > 0) time.inWholeSeconds / 60.0 / pages else null

    companion object {
        val ZERO = Totals(0, Duration.ZERO)
    }
}

data class Overview(
    val finishedAllTime: Int,
    val finishedThisYear: Int,
    val today: Totals,
    /** This month so far, by day. */
    val dailyAverage: Totals,
    val thisMonth: Totals,
    val lastMonth: Totals,
    /** Over the months before this one, up to [MONTHS_AVERAGED], or null when there were none. */
    val monthlyAverage: Totals?,
    val monthsAveraged: Int,
    val total: Totals,
)

data class Entries(
    /** Entries read lately and not finished, the latest first. */
    val readingNow: List<String>,
    /** Average minutes read on each day of the week, over the last [MONTHS_AVERAGED] months. */
    val minutesByWeekday: Map<DayOfWeek, Int>,
    val averageDaysPerFinished: Double?,
    val averageTimePerFinished: Duration?,
    /** Entries finished in each of the last 12 months, the earliest first. */
    val finishedByMonth: List<Pair<YearMonth, Int>>,
    val finishedInLastYear: Int,
)

data class Day(
    val totals: Totals,
    val sessions: Int,
    /** The hour the first session of the day started. */
    val startHour: Int,
    val entries: List<EntryDay>,
)

data class EntryDay(val mangaId: Long, val title: String, val cover: MangaCover, val totals: Totals)

const val MONTHS_AVERAGED = 3

/** Pauses shorter than this, such as leaving the reader to check something, don't start another session. */
private val SESSION_GAP = 5.minutes
private const val READING_NOW_WINDOW = 7L
private const val READING_NOW_COUNT = 3

object ReadingStatsCalculator {

    fun calculate(
        sessions: List<ReadingSession>,
        finished: List<FinishedManga>,
        now: Instant,
        zone: ZoneId,
    ): ReadingStats {
        val today = now.toLocalDate(zone)
        val thisMonth = YearMonth.from(today)
        val days = days(sessions, zone)
        val firstDay = days.keys.minOrNull()

        fun totalsBetween(from: LocalDate, to: LocalDate): Totals {
            return days.filterKeys { it in from..to }.values.fold(Totals.ZERO) { sum, day -> sum + day.totals }
        }

        val monthsBefore = (1..MONTHS_AVERAGED)
            .map { thisMonth.minusMonths(it.toLong()) }
            .filter { firstDay != null && !it.isBefore(YearMonth.from(firstDay)) }
        val monthTotals = totalsBetween(thisMonth.atDay(1), today)
        val overview = Overview(
            finishedAllTime = finished.size,
            finishedThisYear = finished.count { it.finishedAt.toLocalDate(zone).year == today.year },
            today = days[today]?.totals ?: Totals.ZERO,
            dailyAverage = monthTotals / today.dayOfMonth,
            thisMonth = monthTotals,
            lastMonth = thisMonth.minusMonths(1).let { totalsBetween(it.atDay(1), it.atEndOfMonth()) },
            monthlyAverage = monthsBefore
                .takeIf { it.isNotEmpty() }
                ?.fold(Totals.ZERO) { sum, month -> sum + totalsBetween(month.atDay(1), month.atEndOfMonth()) }
                ?.div(monthsBefore.size),
            monthsAveraged = monthsBefore.size,
            total = days.values.fold(Totals.ZERO) { sum, day -> sum + day.totals },
        )

        val finishedIds = finished.mapTo(HashSet()) { it.mangaId }
        val readingNow = sessions
            .filter { it.startedAt.toLocalDate(zone) > today.minusDays(READING_NOW_WINDOW) }
            .filter { it.mangaId !in finishedIds }
            .sortedByDescending { it.startedAt }
            .distinctBy { it.mangaId }
            .take(READING_NOW_COUNT)
            .map { it.title }

        val weekdayWindowStart = maxOf(today.minusMonths(MONTHS_AVERAGED.toLong()).plusDays(1), firstDay ?: today)
        val weekdayDays = generateSequence(weekdayWindowStart) { it.plusDays(1) }.takeWhile { it <= today }.toList()
        val minutesByWeekday = DayOfWeek.entries.associateWith { weekday ->
            val dates = weekdayDays.filter { it.dayOfWeek == weekday }
            if (dates.isEmpty()) return@associateWith 0
            val minutes = dates.sumOf { days[it]?.totals?.time?.inWholeMinutes ?: 0 }
            (minutes / dates.size).toInt()
        }

        val finishedSessions = sessions.filter { it.mangaId in finishedIds }.groupBy { it.mangaId }
        val lastYearMonths = (11 downTo 0).map { thisMonth.minusMonths(it.toLong()) }
        val finishedByMonth = finished.groupingBy { YearMonth.from(it.finishedAt.toLocalDate(zone)) }.eachCount()
        val entries = Entries(
            readingNow = readingNow,
            minutesByWeekday = minutesByWeekday,
            averageDaysPerFinished = finishedSessions.values
                .takeIf { it.isNotEmpty() }
                ?.map { entrySessions -> entrySessions.map { it.startedAt.toLocalDate(zone) }.distinct().size }
                ?.average(),
            averageTimePerFinished = finishedSessions.values
                .takeIf { it.isNotEmpty() }
                ?.map { entrySessions -> entrySessions.fold(Duration.ZERO) { sum, session -> sum + session.duration } }
                ?.let { times -> times.fold(Duration.ZERO, Duration::plus) / times.size },
            finishedByMonth = lastYearMonths.map { it to (finishedByMonth[it] ?: 0) },
            finishedInLastYear = lastYearMonths.sumOf { finishedByMonth[it] ?: 0 },
        )

        return ReadingStats(
            overview = overview,
            entries = entries,
            days = days,
            today = today,
            firstMonth = firstDay?.let(YearMonth::from),
        )
    }

    private fun days(sessions: List<ReadingSession>, zone: ZoneId): Map<LocalDate, Day> {
        val sorted = sessions.sortedBy { it.startedAt }
        // A session starts after a long enough pause since the previous one ended
        val startsSession = sorted.mapIndexed { index, session ->
            val previous = sorted.getOrNull(index - 1)
            previous == null || session.startedAt - (previous.startedAt + previous.duration) > SESSION_GAP
        }
        return sorted.indices
            .groupBy { sorted[it].startedAt.toLocalDate(zone) }
            .mapValues { (_, indices) ->
                val daySessions = indices.map { sorted[it] }
                Day(
                    totals = daySessions.totals(),
                    sessions = indices.count { startsSession[it] }.coerceAtLeast(1),
                    startHour = daySessions.first().startedAt.toLocalDateTime(zone).hour,
                    entries = daySessions
                        .groupBy { it.mangaId }
                        .map { (mangaId, entrySessions) ->
                            EntryDay(
                                mangaId = mangaId,
                                title = entrySessions.first().title,
                                cover = entrySessions.first().cover,
                                totals = entrySessions.totals(),
                            )
                        }
                        .sortedByDescending { it.totals.time },
                )
            }
    }

    private fun List<ReadingSession>.totals(): Totals {
        return Totals(sumOf { it.pages }, fold(Duration.ZERO) { sum, session -> sum + session.duration })
    }

    private fun Instant.toLocalDateTime(zone: ZoneId) =
        java.time.Instant.ofEpochMilli(toEpochMilliseconds()).atZone(zone).toLocalDateTime()

    private fun Instant.toLocalDate(zone: ZoneId): LocalDate = toLocalDateTime(zone).toLocalDate()
}
