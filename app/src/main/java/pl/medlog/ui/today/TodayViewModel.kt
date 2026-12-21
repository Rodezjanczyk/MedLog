package pl.medlog.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.medlog.data.MedlogRepository
import pl.medlog.data.model.Category
import pl.medlog.data.model.Placement
import pl.medlog.data.model.WearGap
import java.time.Instant

class TodayViewModel(private val repository: MedlogRepository) : ViewModel() {

    data class State(
        val infusionSet: Placement? = null,
        val sensor: Placement? = null,
        /** Set only when the last sensor fell off and no new one is worn yet. */
        val sensorGap: WearGap? = null,
        /** Set when no infusion set is worn (after any end of the last one). */
        val setGap: WearGap? = null,
        val otherActive: List<Placement> = emptyList(),
        val loaded: Boolean = false,
    )

    val state: StateFlow<State> = repository.allPlacements
        .map { all ->
            val active = all.filter { it.isActive }.sortedBy { it.plannedChangeAt }
            State(
                infusionSet = active.firstOrNull { it.category == Category.INFUSION_SET },
                sensor = active.firstOrNull { it.category == Category.CGM_SENSOR },
                sensorGap = WearGap.of(all, Category.CGM_SENSOR)?.takeIf { it.showOnToday },
                setGap = WearGap.of(all, Category.INFUSION_SET)?.takeIf { it.showOnToday },
                otherActive = active.filter {
                    it.category != Category.INFUSION_SET && it.category != Category.CGM_SENSOR
                },
                loaded = true,
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), State())

    fun sensorFellOff(id: String, at: Instant, note: String?) {
        viewModelScope.launch { repository.markDislodged(id, at, note) }
    }

    fun setTakenOff(id: String, at: Instant, note: String?, fellOut: Boolean) {
        viewModelScope.launch {
            if (fellOut) repository.markDislodged(id, at, note) else repository.markRemoved(id, at, note)
        }
    }
}
