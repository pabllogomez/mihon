package tachiyomi.domain.chapter.service

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import tachiyomi.domain.chapter.model.Chapter

@Execution(ExecutionMode.CONCURRENT)
class LinkedChaptersTest {

    private fun chapters(mangaId: Long, vararg numbers: Double) = numbers.mapIndexed { index, number ->
        Chapter.create().copy(id = mangaId * 100 + index, mangaId = mangaId, chapterNumber = number)
    }

    @Test
    fun `adds only chapters with numbers the entry lacks`() {
        val own = chapters(1, 1.0, 2.0, 5.0)
        val linked = chapters(2, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0)

        missingChaptersFromLinked(own, listOf(linked)).map { list -> list.map { it.chapterNumber } } shouldBe
            listOf(listOf(3.0, 4.0, 6.0))
    }

    @Test
    fun `an earlier linked entry takes precedence and repeated numbers are added once`() {
        val own = chapters(1, 1.0)
        val first = chapters(2, 2.0, 2.0, 3.0)
        val second = chapters(3, 2.0, 3.0, 4.0)

        missingChaptersFromLinked(own, listOf(first, second)).map { list -> list.map { it.id } } shouldBe
            listOf(listOf(200L, 202L), listOf(302L))
    }

    @Test
    fun `leaves out chapters without a recognized number`() {
        val own = chapters(1, -1.0)
        val linked = chapters(2, -1.0, 1.0)

        missingChaptersFromLinked(own, listOf(linked)).map { list -> list.map { it.chapterNumber } } shouldBe
            listOf(listOf(1.0))
    }

    @Test
    fun `formats whole numbers that follow each other as ranges`() {
        formatChapterNumbers(listOf(7.5, 1.0, 2.0, 3.0, 5.0, 2.0)) shouldBe "1–3, 5, 7.5"
    }

    @Test
    fun `shortens long lists of chapter numbers`() {
        formatChapterNumbers(listOf(1.0, 3.0, 5.0, 7.0), maxGroups = 2) shouldBe "1, 3, …"
    }

    @Test
    fun `counts the whole chapter numbers missing up to the last one`() {
        countMissingChapters(listOf(1.0, 2.5, 4.0, -1.0), lastNumber = 6.0) shouldBe 3
    }

    @Test
    fun `counts nothing missing without a last chapter`() {
        countMissingChapters(emptyList(), lastNumber = 0.0) shouldBe 0
    }
}
