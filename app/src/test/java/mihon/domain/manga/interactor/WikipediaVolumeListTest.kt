package mihon.domain.manga.interactor

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode

@Execution(ExecutionMode.CONCURRENT)
class WikipediaVolumeListTest {

    @Test
    fun `reads chapters listed with their numbers`() {
        val wikitext = """
            {{Graphic novel list/header
            | Language = Japanese
            }}
            {{Graphic novel list
            | VolumeNumber    = 1
            | RelDate         = May 17, 2022<ref>{{Cite web|url=https://example.com|title=1}}</ref>
            | ChapterListCol1 =
            * 1. {{Nihongo|"The Sphere"|天界|Tenkai}}
            * 2. {{Nihongo|"Quasi Living Things"|生物もどき|Seibutsu Modoki}}
            | ChapterListCol2 =
            * 3. {{Nihongo|"Imbued"|宿り物|Yadori-mono}}
            | Summary = Text
            }}
            {{Graphic novel list
            | VolumeNumber    = 2
            | ChapterListCol1 =
            * 004. Title
            * 4.5. Extra
            }}
        """.trimIndent()

        WikipediaVolumeList.parse(wikitext) shouldBe mapOf(1.0 to 1, 2.0 to 1, 3.0 to 1, 4.0 to 2, 4.5 to 2)
    }

    @Test
    fun `reads chapters in numbered lists`() {
        val wikitext = """
            {{Graphic novel list
            | VolumeNumber    = 1
            | ChapterList     = Covers chapters from 2017 issue 32 to 36/37
            {{Numbered list |start=1
            | {{Nihongo|"My 'Girlfriend,' Chizuru Mizuhara"|「彼女」，水原千鶴|Kanojo, Mizuhara Chizuru}}
            | {{Nihongo|"My Girlfriend"|俺の彼女|Ore no Kanojo}}
            }}
            | Summary = Text with [[a link|another name]]
            }}
            {{Graphic novel list
            | VolumeNumber    = 2
            | ChapterList     =
            {{Numbered list
            | Third
            | Fourth
            }}
            }}
        """.trimIndent()

        WikipediaVolumeList.parse(wikitext) shouldBe mapOf(1.0 to 1, 2.0 to 1, 3.0 to 2, 4.0 to 2)
    }

    @Test
    fun `finds the article listing the chapters`() {
        val wikitext = "== Manga ==\n{{Main|List of Rent-A-Girlfriend chapters}}\nText"

        WikipediaVolumeList.chapterListArticle(wikitext) shouldBe "List of Rent-A-Girlfriend chapters"
        WikipediaVolumeList.chapterListArticle("{{Main|Rent-A-Girlfriend (TV series)}}") shouldBe null
        WikipediaVolumeList.chapterListArticle("{{Main|List of Gachiakuta chapters{{!}}Chapters}}") shouldBe
            "List of Gachiakuta chapters"
    }
}
