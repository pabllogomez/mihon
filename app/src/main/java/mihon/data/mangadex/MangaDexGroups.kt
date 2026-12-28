package mihon.data.mangadex

/** A scanlation group of an entry, with its MangaDex id once known. */
data class ScanGroup(val name: String, val id: String? = null)

/** Turns the scanlators sources store into scanlation groups and reads the MangaDex ones from the app. */
object MangaDexGroups {

    private val LANGUAGE_PREFIX = Regex("""^\[[A-Za-z]{2,3}(?:-[A-Za-z0-9]+)?]\s*""")
    private val MANGA_PATH_ID = Regex(
        """(?:^|/)manga/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})(?:$|[/?#])""",
    )

    /** The MangaDex series id in [mangaUrl], or null when the URL isn't a MangaDex series URL. */
    fun seriesId(mangaUrl: String): String? {
        return MANGA_PATH_ID.find(mangaUrl)?.groupValues?.get(1)
    }

    /** The language the MangaDex source called [sourceLang] reads, or null when it reads every language. */
    fun feedLanguage(sourceLang: String): String? {
        return when (sourceLang) {
            "", "all" -> null
            "zh-Hans" -> "zh"
            "zh-Hant" -> "zh-hk"
            "fil" -> "tl"
            "pt-BR" -> "pt-br"
            "es-419" -> "es-la"
            else -> sourceLang.lowercase()
        }
    }

    /**
     * The groups in [scanlators], split apart as sources join several with commas, without the language prefix the
     * MangaDex extension puts before the first one on some versions.
     */
    fun fromScanlators(scanlators: List<String?>): List<ScanGroup> {
        return scanlators.asSequence()
            .filterNotNull()
            .flatMap { it.split(", ").asSequence() }
            .map { it.replaceFirst(LANGUAGE_PREFIX, "").trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
            .map { ScanGroup(it) }
            .toList()
    }
}
