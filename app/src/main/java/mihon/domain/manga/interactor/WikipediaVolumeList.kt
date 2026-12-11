package mihon.domain.manga.interactor

/**
 * Reads which volume each chapter belongs to from the wikitext of a Wikipedia article that lists a manga's volumes
 * with the "Graphic novel list" template.
 */
object WikipediaVolumeList {

    private val volumeTemplateStart = Regex("""\{\{\s*Graphic novel list\s*\|""")
    private val numberedListStart = Regex("""\{\{\s*Numbered list""")
    private val volumeNumber = Regex("""\|\s*VolumeNumber\s*=\s*(\d+)""")

    // Chapter lines such as "* 12. Title", "# 012: Title" or "<li value="12">"
    private val numberedLine = Regex("""^[*#]\s*0*(\d+(?:\.\d+)?)\s*[.:]""", RegexOption.MULTILINE)
    private val listItemValue = Regex("""<li\s+value\s*=\s*"?(\d+)""")

    private val numberedListOptions = setOf("start", "type", "style", "list_style", "list_style_type", "item_style")
    private val namedArgument = Regex("""^\s*(\w+)\s*=(.*)$""", RegexOption.DOT_MATCHES_ALL)

    private val chapterListLink = Regex(
        """\{\{\s*(?:Main|Main article|See also|Further)\s*\|\s*(List of [^|{}#]*?(?:chapters|volumes)[^|{}#]*)""",
    )

    fun parse(wikitext: String): Map<Double, Int> {
        val volumes = mutableMapOf<Double, Int>()
        var lastChapter = 0
        volumeTemplateStart.findAll(wikitext).forEach { start ->
            val template = wikitext.templateAt(start.range.first)
            val volume = volumeNumber.find(template)?.groupValues?.get(1)?.toIntOrNull() ?: return@forEach
            val chapters = chaptersIn(template, lastChapter)
            chapters.forEach { volumes.putIfAbsent(it, volume) }
            chapters.maxOrNull()?.let { lastChapter = maxOf(lastChapter, it.toInt()) }
        }
        return volumes
    }

    /** The article a series' article points to for its chapter list, e.g. "List of Rent-A-Girlfriend chapters". */
    fun chapterListArticle(wikitext: String): String? {
        return chapterListLink.find(wikitext)?.groupValues?.get(1)?.trim()
    }

    private fun chaptersIn(template: String, lastChapter: Int): List<Double> {
        val listedNumbers = numberedLine.findAll(template).map { it.groupValues[1].toDouble() } +
            listItemValue.findAll(template).map { it.groupValues[1].toDouble() }
        val numberedListChapters = numberedListStart.findAll(template).flatMap { start ->
            val arguments = template.templateAt(start.range.first)
                .removeSurrounding("{{", "}}")
                .splitTopLevel()
                .drop(1)
            val (options, items) = arguments.partition { argument ->
                namedArgument.find(argument)?.groupValues?.get(1) in numberedListOptions
            }
            // Each volume usually restarts the list at its first chapter; one that doesn't carries on from the last
            val firstChapter = options
                .firstNotNullOfOrNull { namedArgument.find(it)?.takeIf { match -> match.groupValues[1] == "start" } }
                ?.groupValues?.get(2)?.trim()?.toIntOrNull()
                ?: (lastChapter + 1)
            val itemCount = items.count { it.isNotBlank() }
            (firstChapter..<firstChapter + itemCount).asSequence().map { it.toDouble() }
        }
        return (listedNumbers + numberedListChapters).toList()
    }

    /** The template that opens at [start], up to its matching closing braces. */
    private fun String.templateAt(start: Int): String {
        var depth = 0
        var index = start
        while (index < length) {
            when {
                startsWith("{{", index) -> {
                    depth++
                    index += 2
                }
                startsWith("}}", index) -> {
                    depth--
                    index += 2
                    if (depth == 0) break
                }
                else -> index++
            }
        }
        return substring(start, index)
    }

    /** Splits template arguments at the pipes that aren't inside a nested template or link. */
    private fun String.splitTopLevel(): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var depth = 0
        var index = 0
        while (index < length) {
            val pair = substring(index, minOf(index + 2, length))
            when {
                pair == "{{" || pair == "[[" -> {
                    depth++
                    current.append(pair)
                    index += 2
                }
                pair == "}}" || pair == "]]" -> {
                    depth--
                    current.append(pair)
                    index += 2
                }
                this[index] == '|' && depth == 0 -> {
                    parts += current.toString()
                    current.clear()
                    index++
                }
                else -> {
                    current.append(this[index])
                    index++
                }
            }
        }
        parts += current.toString()
        return parts
    }
}
