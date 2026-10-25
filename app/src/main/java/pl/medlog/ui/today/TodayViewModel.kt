package pl.medlog.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import pl.medlog.data.MedlogRepository
import pl.medlog.data.model.Category
import pl.medlog.data.model.Placement

class TodayViewModel(repository: MedlogRepository) : ViewModel() {

    data class State(
        val infusionSet: Placement? = null,
        val sensor: Placement? = null,
        val otherActive: List<Placement> = emptyList(),
        val loaded: Boolean = false,
    )

    val state: StateFlow<State> = repository.activePlacements
        .map { active ->
            State(
                infusionSet = active.firstOrNull { it.category == Category.INFUSION_SET },
                sensor = active.firstOrNull { it.category == Category.CGM_SENSOR },
                otherActive = active.filter {
                    it.category != Category.INFUSION_SET && it.category != Category.CGM_SENSOR
                },
                loaded = true,
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), State())
}
