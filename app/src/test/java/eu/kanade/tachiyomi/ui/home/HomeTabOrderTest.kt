package eu.kanade.tachiyomi.ui.home

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class HomeTabOrderTest {

    @Test
    fun `keeps the default order until one is saved`() {
        homeTabs("", showReadingStats = false) shouldBe listOf(
            TopLevelRoute.Library,
            TopLevelRoute.Updates,
            TopLevelRoute.History,
            TopLevelRoute.Browse,
            TopLevelRoute.More,
        )
    }

    @Test
    fun `puts the tabs an order doesn't name after the others`() {
        homeTabs("browse,library", showReadingStats = false) shouldBe listOf(
            TopLevelRoute.Browse,
            TopLevelRoute.Library,
            TopLevelRoute.Updates,
            TopLevelRoute.History,
            TopLevelRoute.More,
        )
    }

    @Test
    fun `keeps the hidden statistics tab where it was`() {
        val order = orderOf(
            listOf(
                TopLevelRoute.More,
                TopLevelRoute.Library,
                TopLevelRoute.Updates,
                TopLevelRoute.History,
                TopLevelRoute.Browse,
            ),
        )

        homeTabs(order, showReadingStats = true) shouldBe listOf(
            TopLevelRoute.More,
            TopLevelRoute.Library,
            TopLevelRoute.Updates,
            TopLevelRoute.History,
            TopLevelRoute.ReadingStats,
            TopLevelRoute.Browse,
        )
    }
}
