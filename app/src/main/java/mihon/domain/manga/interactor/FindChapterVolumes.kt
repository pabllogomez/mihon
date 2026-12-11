package mihon.domain.manga.interactor

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import logcat.LogPriority
import mihon.domain.track.interactor.SearchAlternativeTitles
import okhttp3.Headers
import okhttp3.Headers.Companion.headersOf
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import tachiyomi.core.common.util.system.logcat
import java.util.concurrent.ConcurrentHashMap

/**
 * Looks up which volume each chapter of a series belongs to, since the trackers used for titles don't list chapters.
 * MangaDex only knows the volumes of the chapters uploaded there, which licensed series barely have, so the volume
 * lists on Wikipedia fill in for those.
 */
@Inject
@SingleIn(AppScope::class)
class FindChapterVolumes(
    private val network: NetworkHelper,
    private val json: Json,
) {

    // Volumes rarely change, so a series is only looked up once while the app runs
    private val cache = ConcurrentHashMap<List<String>, Map<Double, Int>>()

    /** The volume of each chapter number of the series known by [titles], empty when it isn't found. */
    suspend fun await(titles: List<String>): Map<Double, Int> {
        cache[titles]?.let { return it }
        var failed = false

        val mangaDexSeries = try {
            findMangaDexSeries(titles)
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Couldn't find ${titles.first()} on MangaDex" }
            failed = true
            null
        }
        val mangaDexVolumes = try {
            mangaDexSeries?.let { fetchMangaDexVolumes(it.id) }.orEmpty()
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Couldn't get the volumes of ${titles.first()} from MangaDex" }
            failed = true
            emptyMap()
        }
        // English names come first since the English Wikipedia lists far more series
        val wikipediaTitles = (mangaDexSeries?.englishNames.orEmpty() + titles)
            .distinctBy(SearchAlternativeTitles::normalize)
        val wikipediaVolumes = try {
            findWikipediaVolumes(wikipediaTitles)
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Couldn't get the volumes of ${titles.first()} from Wikipedia" }
            failed = true
            emptyMap()
        }

        // Wikipedia follows the published volumes, while MangaDex has whatever its uploaders entered
        val volumes = mangaDexVolumes + wikipediaVolumes
        if (!failed) cache[titles] = volumes
        return volumes
    }

    private suspend fun findMangaDexSeries(titles: List<String>): MangaDexSeries? {
        titles.take(MAX_SEARCHED_TITLES).forEach { title ->
            val url = "$MANGADEX_API_URL/manga".toHttpUrl().newBuilder()
                .addQueryParameter("title", title)
                .addQueryParameter("limit", "10")
                .apply { MANGADEX_CONTENT_RATINGS.forEach { addQueryParameter("contentRating[]", it) } }
                .build()
            val closest = get(url)["data"]?.jsonArray.orEmpty()
                .map { result -> mangaDexSeriesOf(result.jsonObject) }
                .map { series -> series to bestScore(series.names, titles) }
                .filter { (_, score) -> score >= SeriesTitleMatch.MIN_SIMILARITY }
                .maxByOrNull { (_, score) -> score }
                ?.first
            if (closest != null) return closest
        }
        return null
    }

    private fun mangaDexSeriesOf(result: JsonObject): MangaDexSeries {
        val attributes = result["attributes"]?.jsonObject
        val titlesByLanguage = attributes?.get("title")?.jsonObject.orEmpty().entries +
            attributes?.get("altTitles")?.jsonArray.orEmpty().flatMap { it.jsonObject.entries }
        return MangaDexSeries(
            id = result["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            names = titlesByLanguage.mapNotNull { (_, name) -> name.jsonPrimitive.contentOrNull },
            englishNames = titlesByLanguage
                .filter { (language, _) -> language == "en" }
                .mapNotNull { (_, name) -> name.jsonPrimitive.contentOrNull },
        )
    }

    private fun bestScore(names: List<String>, titles: List<String>): Double {
        return names.maxOfOrNull { SeriesTitleMatch.score(it, titles) } ?: 0.0
    }

    private suspend fun fetchMangaDexVolumes(seriesId: String): Map<Double, Int> {
        val url = "$MANGADEX_API_URL/manga/$seriesId/aggregate".toHttpUrl()
        // An empty list comes as [] rather than {}, so it's read loosely
        val volumes = get(url)["volumes"] as? JsonObject ?: return emptyMap()
        return buildMap {
            volumes.forEach { (volumeKey, volume) ->
                val volumeNumber = volumeKey.toIntOrNull() ?: return@forEach
                val chapters = volume.jsonObject["chapters"] as? JsonObject ?: return@forEach
                chapters.keys.forEach { chapterKey ->
                    val chapterNumber = chapterKey.toDoubleOrNull() ?: return@forEach
                    putIfAbsent(chapterNumber, volumeNumber)
                }
            }
        }
    }

    private suspend fun findWikipediaVolumes(titles: List<String>): Map<Double, Int> {
        titles.take(MAX_SEARCHED_TITLES).forEach { title ->
            val url = WIKIPEDIA_API_URL.toHttpUrl().newBuilder()
                .addQueryParameter("action", "query")
                .addQueryParameter("list", "search")
                .addQueryParameter("srsearch", title)
                .addQueryParameter("srlimit", "5")
                .addQueryParameter("format", "json")
                .addQueryParameter("formatversion", "2")
                .build()
            val articles = get(url, WIKIPEDIA_HEADERS)["query"]?.jsonObject?.get("search")?.jsonArray.orEmpty()
                .mapNotNull { it.jsonObject["title"]?.jsonPrimitive?.contentOrNull }
                .filterNot { otherMediaArticle.containsMatchIn(it) }
                .filter { SeriesTitleMatch.score(seriesNameOf(it), titles) >= SeriesTitleMatch.MIN_SIMILARITY }
                .take(MAX_WIKIPEDIA_ARTICLES)
            articles.forEach { article ->
                val volumes = wikipediaVolumesIn(article)
                if (volumes.isNotEmpty()) return volumes
            }
        }
        return emptyMap()
    }

    // A series' article either lists its volumes or points to an article that does
    private suspend fun wikipediaVolumesIn(article: String): Map<Double, Int> {
        val wikitext = wikitextOf(article) ?: return emptyMap()
        val volumes = WikipediaVolumeList.parse(wikitext)
        if (volumes.isNotEmpty()) return volumes
        val chapterListArticle = WikipediaVolumeList.chapterListArticle(wikitext) ?: return emptyMap()
        return wikitextOf(chapterListArticle)?.let(WikipediaVolumeList::parse).orEmpty()
    }

    private suspend fun wikitextOf(article: String): String? {
        val url = WIKIPEDIA_API_URL.toHttpUrl().newBuilder()
            .addQueryParameter("action", "parse")
            .addQueryParameter("page", article)
            .addQueryParameter("prop", "wikitext")
            .addQueryParameter("redirects", "1")
            .addQueryParameter("format", "json")
            .addQueryParameter("formatversion", "2")
            .build()
        return get(url, WIKIPEDIA_HEADERS)["parse"]?.jsonObject?.get("wikitext")?.jsonPrimitive?.contentOrNull
    }

    /** The series an article is about, e.g. "Gachiakuta" for "List of Gachiakuta chapters". */
    private fun seriesNameOf(article: String): String {
        return article
            .removePrefix("List of ")
            .replace(articleQualifiers, "")
    }

    private suspend fun get(url: HttpUrl, headers: Headers = headersOf()): JsonObject {
        return with(json) {
            network.client.newCall(GET(url, headers)).awaitSuccess().parseAs<JsonObject>()
        }
    }

    private data class MangaDexSeries(val id: String, val names: List<String>, val englishNames: List<String>)

    companion object {
        private const val MANGADEX_API_URL = "https://api.mangadex.org"
        private val MANGADEX_CONTENT_RATINGS = listOf("safe", "suggestive", "erotica", "pornographic")

        private const val WIKIPEDIA_API_URL = "https://en.wikipedia.org/w/api.php"

        // Wikimedia asks API clients to name themselves instead of passing as a browser
        private val WIKIPEDIA_HEADERS = headersOf(
            "User-Agent",
            "Mihon/${BuildConfig.VERSION_NAME} (https://github.com/mihonapp/mihon)",
        )

        private const val MAX_SEARCHED_TITLES = 3
        private const val MAX_WIKIPEDIA_ARTICLES = 2

        private val articleQualifiers = Regex("""\s*\(manga\)|\s+(?:chapters|volumes)$""")

        // Articles on the anime and films share the series' name but don't list volumes
        private val otherMediaArticle =
            Regex("""\b(?:episodes|season|film|TV series|anime)\b""", RegexOption.IGNORE_CASE)
    }
}
