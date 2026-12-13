package mihon.domain.manga.interactor

import eu.kanade.tachiyomi.source.model.SChapter
import tachiyomi.domain.chapter.service.ChapterRecognition

/** Counts chapters with the same number, such as the same chapter from several groups, once. */
fun List<SChapter>.distinctChapterCount(mangaTitle: String): Int {
    val (numbered, unnumbered) = map { chapter ->
        val number = ChapterRecognition.parseChapterNumber(
            mangaTitle,
            chapter.name,
            chapter.chapter_number.toDouble(),
        )
        number to chapter.name
    }
        .partition { (number, _) -> number >= 0 }
    val distinctNumbers = numbered.distinctBy { (number, _) -> number }.size
    val distinctUnnumbered = unnumbered.distinctBy { (_, name) -> name }.size
    return distinctNumbers + distinctUnnumbered
}
