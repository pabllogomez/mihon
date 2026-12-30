package mihon.feature.genresearch

import java.text.Normalizer

/**
 * Groups the names sources give the same genre, so "Erótico", "Erotica" and "Erotic" or "Ação" and "Action" are
 * offered and searched as one.
 */
object GenreKey {

    private val MARKS = Regex("""\p{Mn}+""")
    private val NOT_ALPHANUMERIC = Regex("""[^a-z0-9]+""")

    // Words that differ beyond the ending between Portuguese, Spanish and English, written as they're compared
    private val SYNONYMS = listOf(
        "action" to listOf("acao", "accion"),
        "adventure" to listOf("aventura", "aventuras"),
        "comedy" to listOf("comedia"),
        "cooking" to listOf("culinaria", "cocina", "gourmet", "comida"),
        "demon" to listOf("demonio", "demonios"),
        "fantasy" to listOf("fantasia"),
        "historical" to listOf("historico", "historica", "historia"),
        "horror" to listOf("terror"),
        "magic" to listOf("magia"),
        "martialarts" to listOf("artesmarciais", "artesmarciales"),
        "military" to listOf("militar"),
        "music" to listOf("musica"),
        "mystery" to listOf("misterio"),
        "police" to listOf("policial", "policia"),
        "psychological" to listOf("psicologico", "psicologica"),
        "reincarnation" to listOf("reencarnacao", "reencarnacion"),
        "romance" to listOf("romantico"),
        "school" to listOf("schoollife", "vidaescolar", "escolar", "escola", "colegial"),
        "scifi" to listOf("sciencefiction", "ficcaocientifica", "cienciaficcion", "ficcioncientifica"),
        "sliceoflife" to listOf("cotidiano", "vidacotidiana", "recortedevida"),
        "sports" to listOf("esporte", "esportes", "deporte", "deportes", "sport"),
        "supernatural" to listOf("sobrenatural"),
        "timetravel" to listOf("viagemnotempo", "viajeeneltiempo"),
        "tragedy" to listOf("tragedia"),
        "zombie" to listOf("zumbi", "zumbis", "zombi", "zombis"),
    )
        .flatMap { (canonical, variants) -> (variants + canonical).map { stem(it) to stem(canonical) } }
        .toMap()

    /** The key [name] is compared by, the same for every name of the genre. */
    fun of(name: String): String {
        val plain = Normalizer.normalize(name.trim().lowercase(), Normalizer.Form.NFD)
            .replace(MARKS, "")
            .replace(NOT_ALPHANUMERIC, "")
        val stemmed = stem(plain)
        return SYNONYMS[stemmed] ?: stemmed
    }

    // Drops the plural and gender endings, which are all that tells apart most genres across these languages
    private fun stem(word: String): String {
        return word.removeSuffix("s")
            .let { if (it.length > 3) it.trimEnd('a', 'o', 'e') else it }
    }
}
