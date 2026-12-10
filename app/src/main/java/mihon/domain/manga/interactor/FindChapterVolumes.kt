package mihon.domain.manga.interactor

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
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
import okhttp3.HttpUrl.Companion.toHttpUrl
import tachiyomi.core.common.util.system.logcat
import java.util.concurrent.ConcurrentHashMap

/**
 * Looks up which volume each chapter of a series belongs to on MangaDex, since the trackers used for titles don't
 * list chapters.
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
        val volumes = try {
            findSeriesId(titles)?.let { fetchVolumes(it) }.orEmpty()
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Couldn't look up the volumes of ${titles.first()}" }
            return emptyMap()
        }
        cache[titles] = volumes
        return volumes
    }

    private suspend fun findSeriesId(titles: List<String>): String? {
        titles.take(MAX_SEARCHED_TITLES).forEach { title ->
            val url = "$API_URL/manga".toHttpUrl().newBuilder()
                .addQueryParameter("title", title)
                .addQueryParameter("limit", "10")
                .apply { CONTENT_RATINGS.forEach { addQueryParameter("contentRating[]", it) } }
                .build()
            val results = get(url.toString())["data"]?.jsonArray.orEmpty().map { it.jsonObject }
            val closest = results
                .map { result -> result to bestScore(namesOf(result), titles) }
                .filter { (_, score) -> score >= SeriesTitleMatch.MIN_SIMILARITY }
                .maxByOrNull { (_, score) -> score }
                ?.first
            closest?.get("id")?.jsonPrimitive?.contentOrNull?.let { return it }
        }
        return null
    }

    private fun namesOf(result: JsonObject): List<String> {
        val attributes = result["attributes"]?.jsonObject ?: return emptyList()
        val title = attributes["title"]?.jsonObject?.values.orEmpty()
        val altTitles = attributes["altTitles"]?.jsonArray.orEmpty().flatMap { it.jsonObject.values }
        return (title + altTitles).mapNotNull { it.jsonPrimitive.contentOrNull }
    }

    private fun bestScore(names: List<String>, titles: List<String>): Double {
        return names.maxOfOrNull { SeriesTitleMatch.score(it, titles) } ?: 0.0
    }

    private suspend fun fetchVolumes(seriesId: String): Map<Double, Int> {
        // An empty list comes as [] rather than {}, so it's read loosely
        val volumes = get("$API_URL/manga/$seriesId/aggregate")["volumes"] as? JsonObject ?: return emptyMap()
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

    private suspend fun get(url: String): JsonObject {
        return with(json) {
            network.client.newCall(GET(url)).awaitSuccess().parseAs<JsonObject>()
        }
    }

    companion object {
        private const val API_URL = "https://api.mangadex.org"
        private const val MAX_SEARCHED_TITLES = 3
        private val CONTENT_RATINGS = listOf("safe", "suggestive", "erotica", "pornographic")
    }
}
