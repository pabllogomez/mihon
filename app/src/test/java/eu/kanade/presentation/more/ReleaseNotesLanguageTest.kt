package eu.kanade.presentation.more

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ReleaseNotesLanguageTest {

    private val notes = """
        Intro

        <!-- lang:en -->
        ### Added
        - Thing
        <!-- lang:pt -->
        ### Adicionado
        - Coisa
    """.trimIndent()

    @Test
    fun `keeps the part in the app language`() {
        releaseNotesIn(notes, "pt") shouldBe "Intro\n\n### Adicionado\n- Coisa"
    }

    @Test
    fun `falls back to English for a language without notes`() {
        releaseNotesIn(notes, "fr") shouldBe "Intro\n\n### Added\n- Thing\n"
    }

    @Test
    fun `leaves notes without markers as they are`() {
        releaseNotesIn("- Thing", "pt") shouldBe "- Thing"
    }
}
