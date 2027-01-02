package mihon.feature.readingstats

import io.kotest.matchers.shouldBe
import mihon.domain.readingstats.FinishedManga
import mihon.domain.readingstats.ReadingSession
import org.junit.jupiter.api.Test
import tachiyomi.domain.manga.model.MangaCover
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class ReadingStatsCalculatorTest {

    private val zone = ZoneOffset.UTC
    private val now = at(2027, 1, 20, 22, 0)

    @Test
    fun `adds up each day and joins short pauses into one session`() {
        val sessions = listOf(
            session(1, at(2027, 1, 20, 9, 0), 10.minutes, pages = 12),
            // 2 minutes after the one before ended
            session(1, at(2027, 1, 20, 9, 12), 5.minutes, pages = 6),
            session(2, at(2027, 1, 20, 21, 0), 20.minutes, pages = 30),
        )

        val day = calculate(sessions).days.getValue(LocalDate.of(2027, 1, 20))

        day.totals shouldBe Totals(48, 35.minutes)
        day.sessions shouldBe 2
        day.startHour shouldBe 9
        day.entries.map { it.mangaId } shouldBe listOf(2L, 1L)
    }

    @Test
    fun `averages this month by day and the months before it`() {
        val sessions = listOf(
            session(1, at(2027, 1, 2, 10, 0), 40.minutes, pages = 40),
            session(1, at(2026, 12, 5, 10, 0), 60.minutes, pages = 90),
            session(1, at(2026, 11, 5, 10, 0), 30.minutes, pages = 30),
        )

        val overview = calculate(sessions).overview

        overview.thisMonth shouldBe Totals(40, 40.minutes)
        overview.dailyAverage shouldBe Totals(2, 2.minutes)
        overview.lastMonth shouldBe Totals(90, 60.minutes)
        // Only November and December have reading, as October came before the first session
        overview.monthsAveraged shouldBe 2
        overview.monthlyAverage shouldBe Totals(60, 45.minutes)
        overview.total shouldBe Totals(160, 130.minutes)
        overview.lastMonth.minutesPerPage shouldBe 60.0 / 90
    }

    @Test
    fun `counts finished entries and leaves them out of the ones being read`() {
        val sessions = listOf(
            session(1, at(2027, 1, 18, 10, 0), 30.minutes, pages = 20),
            session(1, at(2027, 1, 19, 10, 0), 30.minutes, pages = 20),
            session(2, at(2027, 1, 19, 11, 0), 10.minutes, pages = 5),
        )
        val finished = listOf(
            FinishedManga(1, "Entry 1", at(2027, 1, 19, 10, 30)),
            FinishedManga(3, "Entry 3", at(2026, 6, 1, 10, 0)),
        )

        val stats = ReadingStatsCalculator.calculate(sessions, finished, now, zone)

        stats.overview.finishedAllTime shouldBe 2
        stats.overview.finishedThisYear shouldBe 1
        stats.entries.readingNow shouldBe listOf("Entry 2")
        stats.entries.averageDaysPerFinished shouldBe 2.0
        stats.entries.averageTimePerFinished shouldBe 60.minutes
        stats.entries.finishedByMonth.last() shouldBe (YearMonth.of(2027, 1) to 1)
        stats.entries.finishedInLastYear shouldBe 2
        // Averaged from the first day read on, which leaves a single Tuesday
        stats.entries.minutesByWeekday.getValue(DayOfWeek.TUESDAY) shouldBe 40
    }

    @Test
    fun `has no first month before anything is read`() {
        val stats = calculate(emptyList())

        stats.firstMonth shouldBe null
        stats.overview.monthlyAverage shouldBe null
        stats.overview.total shouldBe Totals.ZERO
    }

    private fun calculate(sessions: List<ReadingSession>) =
        ReadingStatsCalculator.calculate(sessions, emptyList(), now, zone)

    private fun session(mangaId: Long, startedAt: Instant, duration: Duration, pages: Int) =
        ReadingSession(
            mangaId = mangaId,
            title = "Entry $mangaId",
            cover = MangaCover(mangaId, sourceId = 0, isMangaFavorite = false, url = null, lastModified = null),
            startedAt = startedAt,
            duration = duration,
            pages = pages,
        )

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Instant {
        val epochSecond = LocalDateTime.of(year, month, day, hour, minute).toEpochSecond(zone)
        return Instant.fromEpochSeconds(epochSecond)
    }
}
