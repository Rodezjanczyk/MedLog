package pl.medlog.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import pl.medlog.data.MedlogRepository
import pl.medlog.data.model.Category
import pl.medlog.data.model.Placement

enum class HistoryFilter(val plLabel: String) {
    ALL("Wszystko"),
    INFUSION_SETS("Wkłucia"),
    SENSORS("Sensory"),
    FAILURES("Awarie"),
}

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModel(private val repository: MedlogRepository) : ViewModel() {

    private val _filter = MutableStateFlow(HistoryFilter.ALL)
    val filter: StateFlow<HistoryFilter> = _filter.asStateFlow()

    val items: StateFlow<List<Placement>> = _filter
        .flatMapLatest { f ->
            when (f) {
                HistoryFilter.ALL -> repository.allPlacements
                HistoryFilter.INFUSION_SETS -> repository.placementsByCategory(Category.INFUSION_SET)
                HistoryFilter.SENSORS -> repository.placementsByCategory(Category.CGM_SENSOR)
                HistoryFilter.FAILURES -> repository.failures
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setFilter(f: HistoryFilter) {
        _filter.value = f
    }
}
