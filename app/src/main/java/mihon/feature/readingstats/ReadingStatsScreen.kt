package mihon.feature.readingstats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import kotlinx.coroutines.launch
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.KeyboardArrowLeft
import mihon.icons.materialsymbols.rounded.KeyboardArrowRight
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.TextButton
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.secondaryItemAlpha
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** @param navigateUp Null when it's shown as a tab of the home screen. */
@Composable
fun ReadingStatsScreen(navigateUp: (() -> Unit)?) {
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<ReadingStatsViewModel>()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState { TABS.size }
    val scope = rememberCoroutineScope()

    LifecycleResumeEffect(viewModel) {
        viewModel.reload()
        onPauseOrDispose {}
    }

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.reading_stats),
                navigateUp = navigateUp,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { paddingValues ->
        val current = stats
        if (current == null) {
            LoadingScreen(Modifier.padding(paddingValues))
            return@Scaffold
        }
        Column(modifier = Modifier.padding(paddingValues)) {
            PrimaryTabRow(selectedTabIndex = pagerState.currentPage) {
                TABS.forEachIndexed { index, title ->
                    Tab(
                        selected = pagerState.currentPage == index,
                        onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                        text = { Text(text = stringResource(title)) },
                    )
                }
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.Top,
            ) { page ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(MaterialTheme.padding.medium),
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                ) {
                    if (current.firstMonth == null) {
                        Text(
                            text = stringResource(MR.strings.reading_stats_empty),
                            modifier = Modifier.secondaryItemAlpha(),
                        )
                    }
                    when (page) {
                        0 -> OverviewTab(current)
                        1 -> EntriesTab(current.entries)
                        else -> CalendarTab(current, onOpenManga = { navigator.push(MangaRoute(it)) })
                    }
                }
            }
        }
    }
}

private val TABS = listOf(
    MR.strings.reading_stats_tab_overview,
    MR.strings.reading_stats_tab_entries,
    MR.strings.reading_stats_tab_calendar,
)

@Composable
private fun OverviewTab(stats: ReadingStats) {
    val overview = stats.overview
    val locale = Locale.getDefault()
    val thisMonth = YearMonth.from(stats.today)
    val lastMonth = thisMonth.minusMonths(1)

    Section(title = stringResource(MR.strings.reading_stats_at_a_glance)) {
        CellsRow {
            StatCell(
                label = stringResource(MR.strings.reading_stats_finished),
                value = overview.finishedAllTime.toString(),
                caption = stringResource(MR.strings.reading_stats_entries_all_time),
            )
            CellDivider()
            StatCell(
                label = stringResource(MR.strings.reading_stats_finished_in_year, stats.today.year),
                value = overview.finishedThisYear.toString(),
                caption = stringResource(MR.strings.reading_stats_entries),
            )
            CellDivider()
            StatCell(
                label = stringResource(MR.strings.reading_stats_reading_time),
                value = overview.total.time.inWholeHours.toString(),
                caption = stringResource(MR.strings.reading_stats_hours_all_time),
            )
        }
    }

    Section(title = stringResource(MR.strings.reading_stats_speed)) {
        CellsRow {
            StatCell(
                label = stringResource(MR.strings.reading_stats_month_so_far, thisMonth.monthName(locale)),
                value = overview.thisMonth.minutesPerPage.formatSpeed(),
            )
            CellDivider()
            StatCell(label = lastMonth.monthName(locale), value = overview.lastMonth.minutesPerPage.formatSpeed())
            CellDivider()
            StatCell(
                label = stringResource(MR.strings.reading_stats_overall),
                value = overview.total.minutesPerPage.formatSpeed(),
            )
        }
    }

    Section(title = stringResource(MR.strings.reading_stats_pages_and_time)) {
        Column(modifier = Modifier.padding(MaterialTheme.padding.medium)) {
            PeriodRow(
                label = stringResource(MR.strings.reading_stats_period),
                pages = stringResource(MR.strings.reading_stats_pages),
                time = stringResource(MR.strings.reading_stats_reading_time),
                isHeader = true,
            )
            PeriodRow(stringResource(MR.strings.reading_stats_today), null, overview.today)
            PeriodRow(
                stringResource(MR.strings.reading_stats_daily_average),
                thisMonth.monthName(locale),
                overview.dailyAverage,
            )
            PeriodRow(stringResource(MR.strings.reading_stats_this_month), null, overview.thisMonth)
            PeriodRow(
                stringResource(MR.strings.reading_stats_last_month),
                lastMonth.monthName(locale),
                overview.lastMonth,
            )
            PeriodRow(
                stringResource(MR.strings.reading_stats_monthly_average),
                pluralStringResource(
                    MR.plurals.reading_stats_months_count,
                    overview.monthsAveraged,
                    overview.monthsAveraged,
                )
                    .takeIf { overview.monthsAveraged > 0 },
                overview.monthlyAverage,
            )
            HorizontalDivider()
            PeriodRow(
                stringResource(MR.strings.reading_stats_total),
                stats.firstMonth?.let {
                    stringResource(
                        MR.strings.reading_stats_since,
                        it.format(DateTimeFormatter.ofPattern("MMM yyyy", locale)),
                    )
                },
                overview.total,
                isTotal = true,
            )
        }
    }
}

@Composable
private fun PeriodRow(label: String, detail: String?, totals: Totals?, isTotal: Boolean = false) {
    PeriodRow(
        label = if (detail != null) "$label ($detail)" else label,
        pages = totals?.pages?.toString() ?: NONE,
        time = totals?.time?.let { formatDuration(it) } ?: NONE,
        isHeader = false,
        isTotal = isTotal,
    )
}

@Composable
private fun PeriodRow(label: String, pages: String, time: String, isHeader: Boolean, isTotal: Boolean = false) {
    val style = when {
        isHeader -> MaterialTheme.typography.labelMedium
        isTotal -> MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
        else -> MaterialTheme.typography.bodyLarge
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = MaterialTheme.padding.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = style, modifier = Modifier.weight(2f))
        Text(text = pages, style = style, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        Text(text = time, style = style, textAlign = TextAlign.End, modifier = Modifier.weight(1.3f))
    }
}

@Composable
private fun EntriesTab(entries: Entries) {
    val locale = Locale.getDefault()

    Section(title = stringResource(MR.strings.reading_stats_reading_now)) {
        Column(modifier = Modifier.padding(MaterialTheme.padding.medium)) {
            if (entries.readingNow.isEmpty()) {
                Text(text = NONE, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
            entries.readingNow.forEach { title ->
                Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }

    Section(title = stringResource(MR.strings.reading_stats_by_weekday)) {
        Column(modifier = Modifier.padding(MaterialTheme.padding.medium)) {
            val weekdays = weekdaysInOrder(locale)
            BarChart(
                bars = weekdays.map { weekday ->
                    weekday.getDisplayName(TextStyle.SHORT, locale) to (entries.minutesByWeekday[weekday] ?: 0)
                },
            )
            Caption(stringResource(MR.strings.reading_stats_by_weekday_caption))
        }
    }

    Section(title = stringResource(MR.strings.reading_stats_per_entry)) {
        CellsRow {
            StatCell(
                label = null,
                value = entries.averageDaysPerFinished?.let { String.format(locale, "%.1f", it) } ?: NONE,
                caption = stringResource(MR.strings.reading_stats_days_per_entry),
            )
            CellDivider()
            StatCell(
                label = null,
                value = entries.averageTimePerFinished?.let { formatDuration(it) } ?: NONE,
                caption = stringResource(MR.strings.reading_stats_time_per_entry),
            )
        }
    }

    Section(title = stringResource(MR.strings.reading_stats_finished_entries)) {
        Column(modifier = Modifier.padding(MaterialTheme.padding.medium)) {
            BarChart(
                bars = entries.finishedByMonth.map { (month, count) ->
                    month.month.getDisplayName(TextStyle.SHORT, locale) to count
                },
            )
            Caption(
                pluralStringResource(
                    MR.plurals.reading_stats_finished_last_year,
                    entries.finishedInLastYear,
                    entries.finishedInLastYear,
                ),
            )
        }
    }
}

@Composable
private fun BarChart(bars: List<Pair<String, Int>>) {
    val highest = bars.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: 1
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        bars.forEach { (label, value) ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (value > 0) {
                    Text(text = value.toString(), style = MaterialTheme.typography.labelSmall)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(MAX_BAR_HEIGHT * value / highest)
                            .background(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                            ),
                    )
                }
                HorizontalDivider()
                Text(text = label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

@Composable
private fun CalendarTab(stats: ReadingStats, onOpenManga: (Long) -> Unit) {
    val locale = Locale.getDefault()
    val thisMonth = YearMonth.from(stats.today)
    val firstMonth = stats.firstMonth ?: thisMonth
    var month by rememberSaveable { mutableStateOf(thisMonth.toString()) }
    val shownMonth = YearMonth.parse(month)
    var openedDay by remember { mutableStateOf<LocalDate?>(null) }

    val monthDays = (1..shownMonth.lengthOfMonth()).map { shownMonth.atDay(it) }
    // Numbered in the order they were first read that month, for the legend under the calendar
    val monthEntries = monthDays
        .flatMap { stats.days[it]?.entries.orEmpty() }
        .distinctBy { it.mangaId }
    val entryNumbers = monthEntries.withIndex().associate { (index, entry) -> entry.mangaId to index + 1 }

    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = { month = shownMonth.minusMonths(1).toString() },
            enabled = shownMonth > firstMonth,
        ) {
            Icon(
                imageVector = MaterialSymbols.Rounded.KeyboardArrowLeft,
                contentDescription = stringResource(MR.strings.reading_stats_previous_month),
            )
        }
        Text(
            text = shownMonth.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
                .replaceFirstChar { it.titlecase(locale) },
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = { month = shownMonth.plusMonths(1).toString() },
            enabled = shownMonth < thisMonth,
        ) {
            Icon(
                imageVector = MaterialSymbols.Rounded.KeyboardArrowRight,
                contentDescription = stringResource(MR.strings.reading_stats_next_month),
            )
        }
    }

    val weekdays = weekdaysInOrder(locale)
    Row(modifier = Modifier.fillMaxWidth()) {
        weekdays.forEach { weekday ->
            Text(
                text = weekday.getDisplayName(TextStyle.SHORT, locale),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        }
    }
    val leadingBlanks = weekdays.indexOf(shownMonth.atDay(1).dayOfWeek)
    val cells: List<LocalDate?> = List(leadingBlanks) { null } + monthDays
    cells.chunked(7).forEach { week ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            week.forEach { date ->
                Box(modifier = Modifier.weight(1f)) {
                    if (date != null) {
                        DayCell(
                            date = date,
                            day = stats.days[date],
                            isFuture = date > stats.today,
                            entryNumbers = entryNumbers,
                            onClick = { openedDay = date },
                        )
                    }
                }
            }
            repeat(7 - week.size) { Spacer(modifier = Modifier.weight(1f)) }
        }
    }

    monthEntries.forEachIndexed { index, entry ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenManga(entry.mangaId) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EntryBadge(index + 1)
            Text(
                text = entry.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = MaterialTheme.padding.small),
            )
        }
    }

    val readDays = monthDays.mapNotNull { stats.days[it] }
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        CellsRow {
            StatCell(
                label = stringResource(MR.strings.reading_stats_reading_days),
                value = "${readDays.size} / ${shownMonth.lengthOfMonth()}",
            )
            CellDivider()
            StatCell(
                label = stringResource(MR.strings.reading_stats_reading_time),
                value = formatDuration(readDays.fold(Duration.ZERO) { sum, day -> sum + day.totals.time }),
            )
            CellDivider()
            StatCell(
                label = stringResource(MR.strings.reading_stats_sessions),
                value = readDays.sumOf { it.sessions }.toString(),
            )
        }
    }

    val dayToShow = openedDay
    val dayStats = dayToShow?.let { stats.days[it] }
    if (dayToShow != null && dayStats != null) {
        DayDialog(
            date = dayToShow,
            day = dayStats,
            onOpenManga = { mangaId ->
                openedDay = null
                onOpenManga(mangaId)
            },
            onDismissRequest = { openedDay = null },
        )
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    day: Day?,
    isFuture: Boolean,
    entryNumbers: Map<Long, Int>,
    onClick: () -> Unit,
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.8f)
            .padding(vertical = 2.dp)
            .then(if (day != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
                .then(if (isFuture || day == null) Modifier.secondaryItemAlpha() else Modifier),
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (day != null) FontWeight.Bold else FontWeight.Normal,
            )
            if (day != null) {
                Text(
                    text = formatDuration(day.totals.time),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    day.entries.take(MAX_DAY_BADGES).forEach { entry ->
                        entryNumbers[entry.mangaId]?.let { EntryBadge(it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryBadge(number: Int) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Text(
            text = number.toString(),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 3.dp),
        )
    }
}

@Composable
private fun DayDialog(date: LocalDate, day: Day, onOpenManga: (Long) -> Unit, onDismissRequest: () -> Unit) {
    val locale = Locale.getDefault()
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
            ) {
                DayTotals(title = stringResource(MR.strings.reading_stats_total), totals = day.totals, isTotal = true)
                day.entries.forEach { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenManga(entry.mangaId) },
                        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MangaCover.Book(data = entry.cover, modifier = Modifier.width(48.dp))
                        DayTotals(title = entry.title, totals = entry.totals, isTotal = false)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_close))
            }
        },
    )
}

@Composable
private fun DayTotals(title: String, totals: Totals, isTotal: Boolean) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (isTotal) FontWeight.Bold else null,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = formatDuration(totals.time) + " · " +
                pluralStringResource(MR.plurals.reading_stats_pages_count, totals.pages, totals.pages),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.secondaryItemAlpha(),
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = MaterialTheme.padding.small),
    )
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        content()
    }
}

@Composable
private fun CellsRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(vertical = MaterialTheme.padding.medium),
        content = content,
    )
}

@Composable
private fun RowScope.StatCell(label: String?, value: String, caption: String? = null) {
    Column(
        modifier = Modifier
            .weight(1f)
            .padding(horizontal = MaterialTheme.padding.small),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (label != null) {
            Text(text = label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        }
        Text(text = value, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        if (caption != null) {
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.secondaryItemAlpha(),
            )
        }
    }
}

@Composable
private fun CellDivider() {
    VerticalDivider(modifier = Modifier.width(1.dp))
}

@Composable
private fun Caption(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = MaterialTheme.padding.small)
            .secondaryItemAlpha(),
    )
}

@Composable
private fun formatDuration(duration: Duration): String {
    if (duration > Duration.ZERO && duration < 1.minutes) {
        return stringResource(MR.strings.reading_stats_under_a_minute)
    }
    val hours = duration.inWholeHours.toInt()
    val minutes = (duration.inWholeMinutes % 60).toInt()
    return if (hours > 0) {
        stringResource(MR.strings.reading_stats_hours_minutes, hours, minutes)
    } else {
        stringResource(MR.strings.reading_stats_minutes, minutes)
    }
}

private fun Double?.formatSpeed(): String {
    return this?.let { String.format(Locale.getDefault(), "%.1f", it) } ?: NONE
}

private fun YearMonth.monthName(locale: Locale): String {
    return month.getDisplayName(TextStyle.FULL_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) }
}

private fun weekdaysInOrder(locale: Locale): List<DayOfWeek> {
    val first = WeekFields.of(locale).firstDayOfWeek
    return (0L..6L).map { first.plus(it) }
}

private const val NONE = "–"
private const val MAX_DAY_BADGES = 3
private val MAX_BAR_HEIGHT = 100.dp
