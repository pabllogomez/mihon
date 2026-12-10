package mihon.feature.secretarea

import androidx.navigation3.runtime.NavKey
import mihon.core.navigation.MangaNotesRoute
import mihon.core.navigation.MangaRoute
import mihon.core.navigation.MigrateSearchRoute
import mihon.core.navigation.MigrationConfigRoute
import mihon.core.navigation.MigrationListRoute
import mihon.core.navigation.TrackInfoDialogRoute

/** The entries a screen shows, so it can be closed when the secret area locks while one of them is secret. */
fun NavKey.shownMangaIds(): List<Long> {
    return when (this) {
        is MangaRoute -> listOf(mangaId)
        is MangaNotesRoute -> listOf(mangaId)
        is TrackInfoDialogRoute -> listOf(mangaId)
        is MigrateSearchRoute -> listOf(mangaId)
        is MigrationConfigRoute -> mangaIds
        is MigrationListRoute -> mangaIds
        else -> emptyList()
    }
}
