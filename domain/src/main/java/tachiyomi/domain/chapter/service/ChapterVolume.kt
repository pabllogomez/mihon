package tachiyomi.domain.chapter.service

/** Reads the volume a chapter belongs to from its name, e.g. "Vol.3 Ch.12" or "Tomo 3 - Capítulo 12". */
object ChapterVolume {

    private val volume = Regex("""(?i)\b(?:vol(?:ume)?|tomo)\b\.?\s*(\d+)""")

    fun parse(chapterName: String): Int? {
        return volume.find(chapterName)?.groupValues?.get(1)?.toIntOrNull()
    }
}
