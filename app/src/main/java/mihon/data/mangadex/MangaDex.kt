package mihon.data.mangadex

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mihon.domain.manga.interactor.SeriesTitleMatch
import okhttp3.Headers.Companion.headersOf
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** MangaDex's public API, which lists what volume each chapter is in and the covers of each volume. */
@Inject
class MangaDex(
    private val network: NetworkHelper,
    private val json: Json,
) {

    data class Series(
        val id: String,
        val title: String,
        val names: List<String>,
        val englishNames: List<String>,
        val coverUrl: String?,
        val aniListId: Long?,
    )

    data class VolumeCover(val volume: String?, val language: String?, val url: String, val thumbnailUrl: String)

    data class Group(val id: String, val name: String)

    /** The series known by one of [titles], or null when none is close enough. */
    suspend fun findSeries(titles: List<String>): Series? {
        titles.take(MAX_SEARCHED_TITLES).forEach { title ->
            val closest = search(title)
                .filter { matches(it, titles) }
                .maxByOrNull { similarity(it, titles) }
            if (closest != null) return closest
        }
        return null
    }

    /** Every series found under one of [titles], the closest first. */
    suspend fun searchSeries(titles: List<String>): List<Series> {
        return titles.take(MAX_SEARCHED_TITLES)
            .flatMap { search(it) }
            .distinctBy { it.id }
            .sortedByDescending { similarity(it, titles) }
    }

    /** Whether [series] is close enough to one of [titles] to be taken as the same. */
    fun matches(series: Series, titles: List<String>): Boolean {
        return similarity(series, titles) >= SeriesTitleMatch.MIN_SIMILARITY
    }

    private fun similarity(series: Series, titles: List<String>): Double {
        return series.names.maxOfOrNull { SeriesTitleMatch.score(it, titles) } ?: 0.0
    }

    private suspend fun search(title: String): List<Series> {
        val url = "$API_URL/manga".toHttpUrl().newBuilder()
            .addQueryParameter("title", title)
            .addQueryParameter("limit", "10")
            .addQueryParameter("includes[]", "cover_art")
            .apply { CONTENT_RATINGS.forEach { addQueryParameter("contentRating[]", it) } }
            .build()
        return get(url)["data"]?.jsonArray.orEmpty().map { seriesOf(it.jsonObject) }
    }

    /** The volume of each chapter number, for the chapters uploaded with one. */
    suspend fun chapterVolumes(seriesId: String): Map<Double, Int> {
        val url = "$API_URL/manga/$seriesId/aggregate".toHttpUrl()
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

    /** The covers of the series' volumes, in volume order, each in every language uploaded. */
    suspend fun volumeCovers(seriesId: String): List<VolumeCover> {
        val covers = mutableListOf<VolumeCover>()
        var total = Int.MAX_VALUE
        while (covers.size < minOf(total, MAX_COVERS)) {
            val url = "$API_URL/cover".toHttpUrl().newBuilder()
                .addQueryParameter("manga[]", seriesId)
                .addQueryParameter("order[volume]", "asc")
                .addQueryParameter("limit", "$COVERS_PER_PAGE")
                .addQueryParameter("offset", "${covers.size}")
                .build()
            val page = get(url)
            total = page["total"]?.jsonPrimitive?.intOrNull ?: 0
            val pageCovers = page["data"]?.jsonArray.orEmpty().mapNotNull { coverOf(seriesId, it.jsonObject) }
            if (pageCovers.isEmpty()) break
            covers += pageCovers
        }
        return covers
    }

    /** The scanlation groups with chapters of [seriesId] in [language], or in every language when it's null. */
    suspend fun seriesGroups(seriesId: String, language: String?): List<Group> {
        val groups = linkedMapOf<String, Group>()
        var offset = 0
        var total = Int.MAX_VALUE
        while (offset < total) {
            val url = "$API_URL/manga/$seriesId/feed".toHttpUrl().newBuilder()
                .addQueryParameter("limit", "$FEED_PAGE_SIZE")
                .addQueryParameter("offset", "$offset")
                .addQueryParameter("includes[]", "scanlation_group")
                .apply { language?.let { addQueryParameter("translatedLanguage[]", it) } }
                .build()
            val page = get(url)
            val chapters = page["data"]?.jsonArray.orEmpty()
            total = page["total"]?.jsonPrimitive?.intOrNull ?: chapters.size
            chapters.forEach { chapter ->
                chapter.jsonObject["relationships"]?.jsonArray.orEmpty()
                    .map { it.jsonObject }
                    .filter { it["type"]?.jsonPrimitive?.contentOrNull == "scanlation_group" }
                    .mapNotNull { groupOf(it) }
                    .filter { it.id != NO_GROUP_ID }
                    .filter { it.id !in groups }
                    .forEach { groups[it.id] = it }
            }
            if (chapters.isEmpty()) break
            offset += chapters.size
        }
        return groups.values.sortedBy { it.name.lowercase() }
    }

    /** The group named [name], or null when no group goes by it. */
    suspend fun findGroup(name: String): Group? {
        val url = "$API_URL/group".toHttpUrl().newBuilder()
            .addQueryParameter("name", name)
            .addQueryParameter("limit", "10")
            .build()
        return get(url)["data"]?.jsonArray.orEmpty()
            .mapNotNull { groupOf(it.jsonObject) }
            .firstOrNull { it.name.trim().equals(name.trim(), ignoreCase = true) }
    }

    private fun seriesOf(result: JsonObject): Series {
        val attributes = result["attributes"]?.jsonObject
        val titlesByLanguage = attributes?.get("title")?.jsonObject.orEmpty().entries +
            attributes?.get("altTitles")?.jsonArray.orEmpty().flatMap { it.jsonObject.entries }
        val id = result["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val names = titlesByLanguage.mapNotNull { (_, name) -> name.jsonPrimitive.contentOrNull }
        val coverFileName = result["relationships"]?.jsonArray.orEmpty()
            .map { it.jsonObject }
            .firstOrNull { it["type"]?.jsonPrimitive?.contentOrNull == "cover_art" }
            ?.get("attributes")?.jsonObject?.get("fileName")?.jsonPrimitive?.contentOrNull
        return Series(
            id = id,
            title = names.firstOrNull().orEmpty(),
            names = names,
            englishNames = titlesByLanguage
                .filter { (language, _) -> language == "en" }
                .mapNotNull { (_, name) -> name.jsonPrimitive.contentOrNull },
            coverUrl = coverFileName?.let { "$COVERS_URL/$id/$it.256.jpg" },
            aniListId = (attributes?.get("links") as? JsonObject)
                ?.get("al")?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
        )
    }

    private fun coverOf(seriesId: String, result: JsonObject): VolumeCover? {
        val attributes = result["attributes"]?.jsonObject ?: return null
        val fileName = attributes["fileName"]?.jsonPrimitive?.contentOrNull ?: return null
        val url = "$COVERS_URL/$seriesId/$fileName"
        return VolumeCover(
            volume = attributes["volume"]?.jsonPrimitive?.contentOrNull,
            language = attributes["locale"]?.jsonPrimitive?.contentOrNull,
            url = url,
            thumbnailUrl = "$url.256.jpg",
        )
    }

    /** The full image of [cover]. */
    suspend fun downloadCover(cover: VolumeCover): ByteArray {
        return network.client.newCall(GET(cover.url, HEADERS)).awaitSuccess().use { it.body.bytes() }
    }

    private suspend fun get(url: HttpUrl): JsonObject {
        return with(json) {
            network.client.newCall(GET(url, HEADERS)).awaitSuccess().parseAs<JsonObject>()
        }
    }

    companion object {
        const val SOURCE_NAME = "MangaDex"

        // MangaDex sends clients passing as a browser, as the app does by default, to a bot challenge page
        val USER_AGENT = "Mihon-Tankobon/${BuildConfig.VERSION_NAME} (https://github.com/pabllogomez/mihon)"
        private val HEADERS = headersOf("User-Agent", USER_AGENT)

        private const val API_URL = "https://api.mangadex.org"
        private const val COVERS_URL = "https://uploads.mangadex.org/covers"
        private val CONTENT_RATINGS = listOf("safe", "suggestive", "erotica", "pornographic")
        private const val MAX_SEARCHED_TITLES = 3
        private const val COVERS_PER_PAGE = 100
        private const val MAX_COVERS = 500
        private const val FEED_PAGE_SIZE = 500

        // "No group" left over from MDv3
        private const val NO_GROUP_ID = "00e03853-1b96-4f41-9542-c71b8692033b"

        internal fun groupOf(result: JsonObject): Group? {
            val id = result["id"]?.jsonPrimitive?.contentOrNull ?: return null
            val name = result["attributes"]?.jsonObject
                ?.get("name")?.jsonPrimitive?.contentOrNull
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: return null
            return Group(id, name)
        }
    }
}
