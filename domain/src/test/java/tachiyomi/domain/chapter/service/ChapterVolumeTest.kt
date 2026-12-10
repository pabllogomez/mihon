package tachiyomi.domain.chapter.service

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode

@Execution(ExecutionMode.CONCURRENT)
class ChapterVolumeTest {

    @Test
    fun `reads the volume in its common spellings`() {
        ChapterVolume.parse("Vol.3 Ch.12") shouldBe 3
        ChapterVolume.parse("Vol. 3 Chapter 12") shouldBe 3
        ChapterVolume.parse("Volume 10 - Capítulo 80") shouldBe 10
        ChapterVolume.parse("Tomo 2 Capítulo 9") shouldBe 2
    }

    @Test
    fun `ignores names without a volume`() {
        ChapterVolume.parse("Chapter 12") shouldBe null
        ChapterVolume.parse("Capítulo 12: Revolution 3") shouldBe null
        ChapterVolume.parse("Volcano 4") shouldBe null
    }
}
