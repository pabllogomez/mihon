package mihon.feature.scangroups

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import mihon.data.mangadex.ScanGroup
import kotlin.time.Duration.Companion.seconds

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class FavoriteScanGroupsViewModel(
    private val favoriteScanGroups: FavoriteScanGroups,
    private val findScanGroupWorks: FindScanGroupWorks,
) : ViewModel() {

    val groups: StateFlow<List<ScanGroup>?> = favoriteScanGroups.subscribe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    /** The group whose works are being looked up. */
    val opening: StateFlow<ScanGroup?>
        field = MutableStateFlow(null)

    /** What opening a group gave, until the screen acts on it. */
    val result: StateFlow<GroupWorksResult?>
        field = MutableStateFlow(null)

    private var openJob: Job? = null

    fun open(group: ScanGroup) {
        openJob?.cancel()
        opening.value = group
        openJob = viewModelScope.launch(Dispatchers.IO) {
            result.value = findScanGroupWorks.await(group, currentSource = null)
            opening.value = null
        }
    }

    fun consumeResult() {
        result.value = null
    }

    fun toggleFavorite(group: ScanGroup) {
        favoriteScanGroups.toggle(group)
    }
}
