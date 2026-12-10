package mihon.domain.track.interactor

import eu.kanade.tachiyomi.data.track.model.TitleSearchResult
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class SearchAlternativeTitlesTest {

    private fun result(vararg titles: String, cover: String? = null, year: Int? = null) =
        TitleSearchResult(title = titles.first(), coverUrl = cover, year = year, titles = titles.toList())

    @Test
    fun `combines results that share a name ignoring case and punctuation`() {
        val mangaBaka = result("Kanojo, Okarishimasu", "Rent-A-Girlfriend", year = 2017)
        val aniList = result("rent a girlfriend", "彼女、お借りします", cover = "cover")

        val merged = SearchAlternativeTitles.mergeSameSeries(listOf(mangaBaka, aniList))

        merged shouldBe listOf(
            TitleSearchResult(
                title = "Kanojo, Okarishimasu",
                coverUrl = "cover",
                year = 2017,
                titles = listOf("Kanojo, Okarishimasu", "Rent-A-Girlfriend", "彼女、お借りします"),
            ),
        )
    }

    @Test
    fun `keeps different series apart`() {
        val first = result("One Piece")
        val second = result("One Punch-Man")

        SearchAlternativeTitles.mergeSameSeries(listOf(first, second)) shouldBe listOf(first, second)
    }

    @Test
    fun `searches the query first and skips repeated names`() {
        val series = result("Rent-A-Girlfriend", "Namorada de Aluguel", "Kanojo, Okarishimasu", "rent a girlfriend")

        SearchAlternativeTitles.titlesToSearch("namorada de aluguel", series) shouldBe listOf(
            "namorada de aluguel",
            "Rent-A-Girlfriend",
            "Kanojo, Okarishimasu",
        )
    }
}
