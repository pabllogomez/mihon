package eu.kanade.tachiyomi.data.track.model

/** A series on the user's list in a tracker, with its status and progress there in [track]. */
data class TrackerListEntry(
    val track: TrackSearch,
    /** Every name the tracker knows the series by, the main one first. */
    val titles: List<String>,
)
