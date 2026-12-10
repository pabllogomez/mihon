package eu.kanade.tachiyomi.data.track.model

/** A series found by [eu.kanade.tachiyomi.data.track.Tracker.searchTitles], with every name it is known by. */
data class TitleSearchResult(
    val title: String,
    val coverUrl: String?,
    val year: Int?,
    val titles: List<String>,
)
