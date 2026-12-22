package eu.kanade.tachiyomi.data.track.model

/** A work shown as related to an entry, either recommended alongside it or by the same author. */
data class RelatedWork(
    val id: Long,
    val title: String,
    /** Every name it's known by, the main one first. */
    val titles: List<String>,
    val coverUrl: String?,
    val year: Int?,
)

/** One page of a listing of works. */
data class RelatedWorksPage(
    val works: List<RelatedWork>,
    val hasNextPage: Boolean,
)

data class RelatedWorks(
    /** Works readers recommend alongside the series. */
    val similar: List<RelatedWork>,
    /** The other works of the series' authors. */
    val byAuthors: List<RelatedWork>,
)
