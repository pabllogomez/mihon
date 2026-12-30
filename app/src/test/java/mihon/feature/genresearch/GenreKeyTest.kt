package mihon.feature.genresearch

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Test

class GenreKeyTest {

    @Test
    fun `groups spellings across languages`() {
        GenreKey.of("Erótico") shouldBe GenreKey.of("Erotica")
        GenreKey.of("Erotica") shouldBe GenreKey.of("erotic")
        GenreKey.of("Harém") shouldBe GenreKey.of("Harem")
        GenreKey.of("Ação") shouldBe GenreKey.of("Action")
        GenreKey.of("Comédia") shouldBe GenreKey.of("Comedy")
        GenreKey.of("Sci-Fi") shouldBe GenreKey.of("Ficção Científica")
        GenreKey.of("Esportes") shouldBe GenreKey.of("Sports")
        GenreKey.of("Artes Marciais") shouldBe GenreKey.of("Martial Arts")
        GenreKey.of("Vida Escolar") shouldBe GenreKey.of("School Life")
    }

    @Test
    fun `keeps different genres apart`() {
        GenreKey.of("Romance") shouldNotBe GenreKey.of("Drama")
        GenreKey.of("Shounen") shouldNotBe GenreKey.of("Shounen Ai")
        GenreKey.of("Yuri") shouldNotBe GenreKey.of("Yaoi")
    }
}
