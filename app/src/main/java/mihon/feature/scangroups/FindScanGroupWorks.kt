package mihon.feature.scangroups

import dev.zacsweers.metro.Inject
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.source.Source
import logcat.LogPriority
import mihon.data.mangadex.MangaDex
import mihon.data.mangadex.ScanGroup
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.source.service.SourceManager
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

/** Finds the MangaDex source listing that shows every work a scanlation group translates. */
@Inject
class FindScanGroupWorks(
    private val mangaDex: MangaDex,
    private val sourceManager: SourceManager,
    private val sourcePreferences: SourcePreferences,
) {

    /** @param currentSource The source the group was found in, whose MangaDex language is preferred. */
    suspend fun await(group: ScanGroup, currentSource: Source?): GroupWorksResult {
        val targetSource = findMangaDexSource(currentSource)
            ?: return GroupWorksResult.Failed(ScanlatorsError.SOURCE_MISSING)
        var lookupFailed = false
        val groupId = group.id ?: try {
            mangaDex.findGroup(group.name)?.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Couldn't find the scanlator group ${group.name} on MangaDex" }
            lookupFailed = true
            null
        }
        if (groupId == null) {
            val error = if (lookupFailed) ScanlatorsError.LOAD_FAILED else ScanlatorsError.GROUP_NOT_FOUND
            return GroupWorksResult.Failed(error)
        }
        return GroupWorksResult.Found(GroupWorks(targetSource.id, groupId))
    }

    private suspend fun findMangaDexSource(current: Source?): Source? {
        val candidates = sourceManager.getAll().filter { it.name == MangaDex.SOURCE_NAME }
        if (candidates.isEmpty()) return null
        val disabledSources = sourcePreferences.disabledSources.get()
        val enabled = candidates.filter { "${it.id}" !in disabledSources }.ifEmpty { candidates }
        val appLanguage = Locale.getDefault()
        return enabled.firstOrNull { it.id == current?.id }
            ?: enabled.firstOrNull { it.lang == current?.lang }
            ?: enabled.firstOrNull { it.lang.equals(appLanguage.toLanguageTag(), ignoreCase = true) }
            ?: enabled.firstOrNull { it.lang == appLanguage.language }
            ?: enabled.first()
    }
}

/** A MangaDex source and the group to list in it. */
data class GroupWorks(val sourceId: Long, val groupId: String)

sealed interface GroupWorksResult {
    data class Found(val works: GroupWorks) : GroupWorksResult
    data class Failed(val reason: ScanlatorsError) : GroupWorksResult
}

enum class ScanlatorsError {
    GROUP_NOT_FOUND,
    SOURCE_MISSING,
    LOAD_FAILED,
}
