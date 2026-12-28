package mihon.feature.scangroups

import dev.zacsweers.metro.Inject
import eu.kanade.domain.source.service.SourcePreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import mihon.data.mangadex.ScanGroup
import tachiyomi.core.common.preference.getAndSet

/** The scanlation groups the user favourited, to find their works again. */
@Inject
class FavoriteScanGroups(
    private val sourcePreferences: SourcePreferences,
) {

    fun subscribe(): Flow<List<ScanGroup>> {
        return sourcePreferences.favoriteScanGroups.changes().map { stored ->
            stored.map(::decode).sortedBy { it.name.lowercase() }
        }
    }

    fun toggle(group: ScanGroup) {
        sourcePreferences.favoriteScanGroups.getAndSet { stored ->
            val existing = stored.filter { decode(it).key == group.key }
            if (existing.isNotEmpty()) stored - existing.toSet() else stored + encode(group)
        }
    }

    private fun encode(group: ScanGroup): String {
        return listOfNotNull(group.name, group.id).joinToString(SEPARATOR)
    }

    private fun decode(stored: String): ScanGroup {
        val name = stored.substringBefore(SEPARATOR)
        val id = stored.substringAfter(SEPARATOR, "").ifEmpty { null }
        return ScanGroup(name, id)
    }

    companion object {
        // Group names never hold a tab
        private const val SEPARATOR = "\t"
    }
}

/** What tells groups apart: sources spell a group's name in different cases. */
val ScanGroup.key: String
    get() = name.lowercase()
