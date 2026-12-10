package tachiyomi.domain.chapter.service

import tachiyomi.domain.chapter.model.Chapter

/**
 * The chapters each linked entry adds to [chapters]: those with a number none of [chapters] or an earlier linked
 * entry has, one per number. Chapters without a recognized number can't be matched, so they're left out.
 */
fun missingChaptersFromLinked(chapters: List<Chapter>, linkedChapters: List<List<Chapter>>): List<List<Chapter>> {
    val knownNumbers = chapters.filter { it.isRecognizedNumber }.mapTo(HashSet()) { it.chapterNumber }
    return linkedChapters.map { candidates ->
        candidates
            .filter { it.isRecognizedNumber && it.chapterNumber !in knownNumbers }
            .distinctBy { it.chapterNumber }
            .also { added -> added.mapTo(knownNumbers) { it.chapterNumber } }
    }
}

/** Lists chapter numbers as ranges of whole numbers that follow each other, e.g. "1–3, 5, 7.5". */
fun formatChapterNumbers(numbers: List<Double>, maxGroups: Int = 8): String {
    val groups = mutableListOf<ClosedFloatingPointRange<Double>>()
    numbers.distinct().sorted().forEach { number ->
        val last = groups.lastOrNull()
        val continuesLast = last != null && number.isWhole() && last.endInclusive.isWhole() &&
            number == last.endInclusive + 1
        if (continuesLast) {
            groups[groups.lastIndex] = last.start..number
        } else {
            groups += number..number
        }
    }
    val shown = groups.take(maxGroups).joinToString(", ") { group ->
        if (group.start == group.endInclusive) {
            group.start.formatNumber()
        } else {
            "${group.start.formatNumber()}–${group.endInclusive.formatNumber()}"
        }
    }
    return if (groups.size > maxGroups) "$shown, …" else shown
}

private fun Double.isWhole() = this % 1.0 == 0.0

private fun Double.formatNumber() = if (isWhole()) toLong().toString() else toString()
