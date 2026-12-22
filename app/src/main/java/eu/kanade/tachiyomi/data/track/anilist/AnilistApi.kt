package eu.kanade.tachiyomi.data.track.anilist

import android.net.Uri
import androidx.core.net.toUri
import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.Optional
import com.apollographql.apollo.network.okHttpClient
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.anilist.dto.ALUser
import eu.kanade.tachiyomi.data.track.model.RelatedWork
import eu.kanade.tachiyomi.data.track.model.RelatedWorks
import eu.kanade.tachiyomi.data.track.model.RelatedWorksPage
import eu.kanade.tachiyomi.data.track.model.TitleSearchResult
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import eu.kanade.tachiyomi.data.track.model.TrackerListEntry
import eu.kanade.tachiyomi.network.dataOrElse
import eu.kanade.tachiyomi.network.interceptor.rateLimit
import kotlinx.coroutines.Dispatchers
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import mihon.graphql.anilist.AniListAddMangaMutation
import mihon.graphql.anilist.AniListBrowseMangaQuery
import mihon.graphql.anilist.AniListDeleteMangaMutation
import mihon.graphql.anilist.AniListGetCurrentUserQuery
import mihon.graphql.anilist.AniListGetLibMangaQuery
import mihon.graphql.anilist.AniListGetMangaDetailsQuery
import mihon.graphql.anilist.AniListGetUserMangaListQuery
import mihon.graphql.anilist.AniListRelatedWorksQuery
import mihon.graphql.anilist.AniListSearchMangaQuery
import mihon.graphql.anilist.AniListSearchMangaTitlesQuery
import mihon.graphql.anilist.AniListSearchSeriesQuery
import mihon.graphql.anilist.AniListUpdateMangaMutation
import mihon.graphql.anilist.fragment.RelatedWorkFragment
import mihon.graphql.anilist.type.FuzzyDateInput
import mihon.graphql.anilist.type.MediaFormat
import mihon.graphql.anilist.type.MediaSort
import mihon.graphql.anilist.type.MediaStatus
import mihon.graphql.anilist.type.MediaType
import okhttp3.OkHttpClient
import tachiyomi.core.common.util.system.logcat
import java.io.IOException
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import tachiyomi.domain.track.model.Track as DomainTrack

class AnilistApi(
    val trackerId: Long,
    val client: OkHttpClient,
    interceptor: AnilistInterceptor,
) {

    private val authClient = client.newBuilder()
        .addInterceptor(interceptor)
        .rateLimit(permits = 25, period = 1.minutes)
        .build()

    private val graphQlClient by lazy {
        ApolloClient.Builder()
            .serverUrl("https://graphql.anilist.co")
            .okHttpClient(authClient)
            .dispatcher(Dispatchers.IO)
            // required to log the error body in dataOrElse, which also properly closes it
            .httpExposeErrorBody(true)
            .build()
    }

    // AniList answers media queries without a token, and the auth interceptor refuses requests when logged out
    private val anonymousGraphQlClient by lazy {
        ApolloClient.Builder()
            .serverUrl("https://graphql.anilist.co")
            .okHttpClient(client.newBuilder().rateLimit(permits = 25, period = 1.minutes).build())
            .dispatcher(Dispatchers.IO)
            .httpExposeErrorBody(true)
            .build()
    }

    suspend fun addLibManga(track: Track): Track {
        return graphQlClient
            .mutation(
                AniListAddMangaMutation(
                    manga_id = track.remote_id.toInt(),
                    progress = track.last_chapter_read.toInt(),
                    status = track.toApiStatus(),
                    private = track.private,
                ),
            )
            .execute()
            .dataOrElse(
                errorLog = "AniList: Failed to add manga",
                default = { null },
            ) {
                it.SaveMediaListEntry?.id?.let { libraryId ->
                    track.library_id = libraryId.toLong()
                    track
                }
            }
            ?: throw Exception("Failed to add manga")
    }

    suspend fun updateLibManga(track: Track): Track {
        val libraryId = track.library_id
        requireNotNull(libraryId) { "AniList cannot update track with null library_id" }

        return graphQlClient
            .mutation(
                AniListUpdateMangaMutation(
                    library_id = libraryId.toInt(),
                    progress = track.last_chapter_read.toInt(),
                    status = track.toApiStatus(),
                    private = track.private,
                    score = track.score.toInt(),
                    startedAt = createFuzzyDate(track.started_reading_date),
                    completedAt = createFuzzyDate(track.finished_reading_date),
                ),
            )
            .execute()
            .dataOrElse(
                errorLog = "AniList: Failed to update manga",
                default = { null },
            ) {
                it.SaveMediaListEntry?.id?.let { remoteLibraryId ->
                    track.library_id = remoteLibraryId.toLong()
                    track
                }
            }
            ?: throw Exception("Failed to update manga")
    }

    suspend fun deleteLibManga(track: DomainTrack) {
        val libraryId = track.libraryId
        requireNotNull(libraryId) { "AniList cannot delete track with null library_id" }

        val deletion = graphQlClient
            .mutation(
                AniListDeleteMangaMutation(library_id = libraryId.toInt()),
            )
            .execute()
            .dataOrElse(
                errorLog = "AniList: Failed to delete manga",
                default = { null },
            ) {
                it.DeleteMediaListEntry?.deleted?.let { deleted ->
                    if (deleted) {
                        logcat { "AniList: Deleted manga ${track.libraryId} successfully" }
                    }
                }
            }
        if (deletion == null) throw Exception("Failed to delete manga")
    }

    suspend fun searchTitles(search: String): List<TitleSearchResult> {
        return anonymousGraphQlClient
            .query(AniListSearchMangaTitlesQuery(search = search))
            .execute()
            .dataOrElse(
                errorLog = "AniList: Title search failed",
                default = { emptyList() },
            ) { data ->
                data.Page?.media.orEmpty().filterNotNull().mapNotNull { media ->
                    val mainTitles = listOfNotNull(media.title?.english, media.title?.romaji, media.title?.native)
                    val titles = (mainTitles + media.synonyms.orEmpty().filterNotNull()).distinct()
                    if (titles.isEmpty()) return@mapNotNull null
                    TitleSearchResult(
                        title = titles.first(),
                        coverUrl = media.coverImage?.large,
                        year = media.startDate?.year,
                        titles = titles,
                    )
                }
            }
    }

    suspend fun searchSeries(search: String): List<RelatedWork> {
        return anonymousGraphQlClient
            .query(AniListSearchSeriesQuery(search = search))
            .execute()
            .dataOrElse(
                errorLog = "AniList: Series search failed",
                default = { emptyList() },
            ) { data ->
                data.Page?.media.orEmpty().mapNotNull { it?.relatedWorkFragment?.toRelatedWork() }
            }
    }

    /** Works recommended alongside the series with [id], and the other works of its authors. */
    suspend fun relatedWorks(id: Long): RelatedWorks {
        return anonymousGraphQlClient
            .query(AniListRelatedWorksQuery(id = id.toInt()))
            .execute()
            .dataOrElse(
                errorLog = "AniList: Related works failed",
                default = { RelatedWorks(similar = emptyList(), byAuthors = emptyList()) },
            ) { data ->
                val media = data.Media
                val similar = media?.recommendations?.nodes.orEmpty()
                    .mapNotNull { it?.mediaRecommendation?.relatedWorkFragment }
                    .filter { it.isReadable() }
                    .mapNotNull { it.toRelatedWork() }
                // Staff also lists translators, editors and letterers, who have nothing to do with the story
                val byAuthors = media?.staff?.edges.orEmpty()
                    .filter { edge -> edge?.role?.let(authorRole::containsMatchIn) == true }
                    .flatMap { edge -> edge?.node?.staffMedia?.edges.orEmpty() }
                    // Authors also turn up in other works for a guest illustration or an anthology chapter
                    .filter { work -> work?.staffRole?.let(authorRole::containsMatchIn) == true }
                    .mapNotNull { it?.node?.relatedWorkFragment }
                    .filter { it.isReadable() && it.id.toLong() != id }
                    .mapNotNull { it.toRelatedWork() }
                    .distinctBy { it.id }
                RelatedWorks(similar = similar, byAuthors = byAuthors)
            }
    }

    /** A page of the manga AniList lists, ordered by [sort] and narrowed down by whichever filters are given. */
    suspend fun browse(
        page: Int,
        sort: MediaSort,
        genre: String?,
        year: Int?,
        countriesOfOrigin: List<String>?,
        format: MediaFormat?,
        tags: List<String>?,
        status: MediaStatus?,
    ): RelatedWorksPage {
        val query = AniListBrowseMangaQuery(
            page = page,
            sort = Optional.present(listOf(sort)),
            genre = Optional.presentIfNotNull(genre),
            startDateLike = Optional.presentIfNotNull(year?.let { "$it%" }),
            countriesOfOrigin = Optional.presentIfNotNull(countriesOfOrigin),
            format = Optional.presentIfNotNull(format),
            tags = Optional.presentIfNotNull(tags),
            status = Optional.presentIfNotNull(status),
        )
        return anonymousGraphQlClient
            .query(query)
            .execute()
            .dataOrElse(
                errorLog = "AniList: Browsing failed",
                // Unlike a lookup that may come up empty, an empty page here would read as the end of the list
                default = { throw IOException("AniList couldn't list these works") },
            ) { data ->
                RelatedWorksPage(
                    works = data.Page?.media.orEmpty()
                        .mapNotNull { it?.relatedWorkFragment?.toRelatedWork() },
                    hasNextPage = data.Page?.pageInfo?.hasNextPage == true,
                )
            }
    }

    private fun RelatedWorkFragment.isReadable(): Boolean {
        return type == MediaType.MANGA && format != MediaFormat.NOVEL
    }

    private fun RelatedWorkFragment.toRelatedWork(): RelatedWork? {
        val mainTitles = listOfNotNull(title?.english, title?.romaji, title?.native)
        val titles = (mainTitles + synonyms.orEmpty().filterNotNull()).distinct()
        if (titles.isEmpty()) return null
        return RelatedWork(
            id = id.toLong(),
            title = titles.first(),
            titles = titles,
            coverUrl = coverImage?.large,
            year = startDate?.year,
        )
    }

    suspend fun search(search: String): List<TrackSearch> {
        return graphQlClient
            .query(
                AniListSearchMangaQuery(search = search),
            )
            .execute()
            .dataOrElse(
                errorLog = "AniList: Search failed",
                default = { emptyList() },
            ) {
                it.Page?.media
                    ?.mapNotNull { alManga -> alManga?.toTrackSearch(trackerId) }
                    ?: emptyList()
            }
    }

    suspend fun findLibManga(track: Track, userId: Int): Track? {
        return graphQlClient
            .query(
                AniListGetLibMangaQuery(
                    user_id = userId,
                    manga_id = track.remote_id.toInt(),
                ),
            )
            .execute()
            .dataOrElse(
                errorLog = "AniList: Failed to find manga in library",
                default = { null },
            ) {
                it.Page?.mediaList
                    ?.firstOrNull()
                    ?.toTrack(trackerId)
            }
    }

    suspend fun getUserList(userId: Int): List<TrackerListEntry> {
        val entries = mutableListOf<TrackerListEntry>()
        var chunk = 1
        do {
            val collection = graphQlClient
                .query(AniListGetUserMangaListQuery(user_id = userId, chunk = chunk))
                .execute()
                .dataOrElse(
                    errorLog = "AniList: Failed to get the user's list",
                    default = { null },
                ) { it.MediaListCollection }
                ?: throw Exception("Failed to get the AniList list")
            collection.lists.orEmpty()
                .flatMap { list -> list?.entries.orEmpty() }
                .mapNotNullTo(entries) { entry -> entry?.toTrackerListEntry(trackerId) }
            chunk++
        } while (collection.hasNextChunk == true)
        // Custom lists repeat entries of the status lists
        return entries.distinctBy { it.track.remote_id }
    }

    suspend fun getCurrentUser(): ALUser {
        return graphQlClient
            .query(AniListGetCurrentUserQuery())
            .execute()
            .dataOrElse(
                errorLog = "AniList: Failed to get current user",
                default = { null },
            ) {
                it.Viewer?.toALUser()
            }
            ?: throw Exception("Failed to get AniList user data")
    }

    suspend fun getMangaDetails(id: Int): TrackSearch? {
        return graphQlClient
            .query(
                AniListGetMangaDetailsQuery(manga_id = id),
            )
            .execute()
            .dataOrElse(
                errorLog = "AniList: Failed to get manga details",
                default = { null },
            ) {
                it.Page?.media
                    ?.firstOrNull()
                    ?.toTrackSearch(trackerId)
            }
    }

    private fun createFuzzyDate(dateValue: Long): FuzzyDateInput {
        // all absent/null
        if (dateValue == 0L) return FuzzyDateInput()

        val dateTime = Instant.fromEpochMilliseconds(dateValue).toLocalDateTime(TimeZone.currentSystemDefault())
        return FuzzyDateInput(
            year = Optional.present(dateTime.year),
            month = Optional.present(dateTime.month.number),
            day = Optional.present(dateTime.day),
        )
    }

    companion object {
        private const val CLIENT_ID = "16329"

        private val authorRole = Regex("^(?:Story|Art|Original)")

        fun authUrl(): Uri = "https://anilist.co/api/v2/oauth/authorize".toUri().buildUpon()
            .appendQueryParameter("client_id", CLIENT_ID)
            .appendQueryParameter("response_type", "token")
            .build()
    }
}
