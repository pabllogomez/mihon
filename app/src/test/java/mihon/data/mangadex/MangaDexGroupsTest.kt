package mihon.data.mangadex

import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode

@Execution(ExecutionMode.CONCURRENT)
class MangaDexGroupsTest {

    @Test
    fun `splits combined scanlators and drops language prefixes`() {
        val groups = MangaDexGroups.fromScanlators(
            listOf("[en] Group B, Group A", null, "", "Group A", "[pt-br] Group C", "Group D, "),
        )

        groups shouldBe listOf(
            ScanGroup("Group A"),
            ScanGroup("Group B"),
            ScanGroup("Group C"),
            ScanGroup("Group D"),
        )
    }

    @Test
    fun `reads the series id from MangaDex URLs`() {
        val id = "123e4567-e89b-12d3-a456-426614174000"

        MangaDexGroups.seriesId("/manga/$id") shouldBe id
        MangaDexGroups.seriesId("https://mangadex.org/manga/$id/chapters") shouldBe id
        MangaDexGroups.seriesId("/chapter/$id") shouldBe null
        MangaDexGroups.seriesId("https://example.com/manga/$id") shouldBe id
        MangaDexGroups.seriesId("/title/one-piece") shouldBe null
    }

    @Test
    fun `maps source languages to MangaDex feed languages`() {
        MangaDexGroups.feedLanguage("all") shouldBe null
        MangaDexGroups.feedLanguage("pt-BR") shouldBe "pt-br"
        MangaDexGroups.feedLanguage("zh-Hans") shouldBe "zh"
        MangaDexGroups.feedLanguage("zh-Hant") shouldBe "zh-hk"
        MangaDexGroups.feedLanguage("fil") shouldBe "tl"
        MangaDexGroups.feedLanguage("es-419") shouldBe "es-la"
        MangaDexGroups.feedLanguage("en") shouldBe "en"
    }

    @Test
    fun `reads a group from its JSON`() {
        val json = Json.parseToJsonElement(
            """{"id":"group-id","attributes":{"name":" Group A "}}""",
        ).jsonObject

        MangaDex.groupOf(json) shouldBe MangaDex.Group("group-id", "Group A")
        MangaDex.groupOf(Json.parseToJsonElement("""{"id":"group-id"}""").jsonObject) shouldBe null
        MangaDex.groupOf(
            Json.parseToJsonElement("""{"id":"group-id","attributes":{"name":" "}}""").jsonObject,
        ) shouldBe null
    }
}
