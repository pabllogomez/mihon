package mihon.feature.readingstats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import mihon.domain.readingstats.ReadingSessionRepository
import mihon.feature.secretarea.SecretArea
import java.time.ZoneId
import kotlin.time.Clock

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class ReadingStatsViewModel(
    private val readingSessionRepository: ReadingSessionRepository,
    private val secretArea: SecretArea,
) : ViewModel() {

    val stats: StateFlow<ReadingStats?>
        field = MutableStateFlow(null)

    private val reloads = MutableStateFlow(0)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            combine(reloads, secretArea.hiddenMangaIds) { _, hiddenMangaIds -> hiddenMangaIds }
                .collectLatest { hiddenMangaIds ->
                    val sessions = readingSessionRepository.getAll().filter { it.mangaId !in hiddenMangaIds }
                    val finished = readingSessionRepository.getFinishedManga().filter { it.mangaId !in hiddenMangaIds }
                    stats.value = ReadingStatsCalculator.calculate(
                        sessions = sessions,
                        finished = finished,
                        now = Clock.System.now(),
                        zone = ZoneId.systemDefault(),
                    )
                }
        }
    }

    /** Reads the sessions again, as the screen stays open while reading adds more. */
    fun reload() {
        reloads.value++
    }
}
