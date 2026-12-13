package eu.kanade.tachiyomi.data.track.mangaupdates.dto

import kotlinx.serialization.Serializable

@Serializable
data class MUListSearchResult(
    val results: List<MUListSearchResultItem> = emptyList(),
)

@Serializable
data class MUListSearchResultItem(
    val record: MUListItem,
)
