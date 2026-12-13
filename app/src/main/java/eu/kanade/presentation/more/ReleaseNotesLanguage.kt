package eu.kanade.presentation.more

private val languageMarker = Regex("""^[ \t]*<!--\s*lang:([A-Za-z-]+)\s*-->[ \t]*(?:\r?\n|\z)""", RegexOption.MULTILINE)
private const val FALLBACK_LANGUAGE = "en"

/**
 * Keeps only the parts of release notes written in [language], or in English when none are. A part starts at a
 * `<!-- lang:xx -->` line and runs until the next one; text before the first marker is kept in every language.
 */
fun releaseNotesIn(notes: String, language: String): String {
    val markers = languageMarker.findAll(notes).toList()
    if (markers.isEmpty()) return notes

    val sharedText = notes.substring(0, markers.first().range.first)
    val parts = markers.mapIndexed { index, marker ->
        val partLanguage = marker.groupValues[1].substringBefore('-').lowercase()
        val partEnd = markers.getOrNull(index + 1)?.range?.first ?: notes.length
        partLanguage to notes.substring(marker.range.last + 1, partEnd)
    }
    val wantedLanguage = language.substringBefore('-').lowercase()
        .takeIf { wanted -> parts.any { (partLanguage, _) -> partLanguage == wanted } }
        ?: FALLBACK_LANGUAGE
    val keptParts = parts
        .filter { (partLanguage, _) -> partLanguage == wantedLanguage }
        .joinToString("") { (_, text) -> text }
    return sharedText + keptParts
}
