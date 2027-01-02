package eu.kanade.tachiyomi.ui.home

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class HomeTabOrderTest {

    @Test
    fun `keeps the default order until one is saved`() {
        homeTabs("", hidden = setOf("reading_stats")) shouldBe listOf(
            TopLevelRoute.Library,
            TopLevelRoute.Updates,
            TopLevelRoute.History,
            TopLevelRoute.Browse,
            TopLevelRoute.More,
        )
    }

    @Test
    fun `puts the tabs an order doesn't name after the others`() {
        homeTabs("reading_stats,browse,library", hidden = emptySet()) shouldBe listOf(
            TopLevelRoute.ReadingStats,
            TopLevelRoute.Browse,
            TopLevelRoute.Library,
            TopLevelRoute.Updates,
            TopLevelRoute.History,
            TopLevelRoute.More,
        )
    }

    @Test
    fun `never hides More`() {
        homeTabs("", hidden = setOf("library", "updates", "history", "browse", "reading_stats", "more")) shouldBe
            listOf(TopLevelRoute.More)
    }
}
