package pl.medlog.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import pl.medlog.data.MedlogRepository
import pl.medlog.data.model.StatsPeriod
import pl.medlog.data.model.WearStats
import java.time.Instant

class StatsViewModel(repository: MedlogRepository) : ViewModel() {

    private val _period = MutableStateFlow(StatsPeriod.ALL)
    val period: StateFlow<StatsPeriod> = _period.asStateFlow()

    /** Null until the log has been read, so the empty message does not flash. */
    val stats: StateFlow<List<WearStats>?> =
        combine(repository.allPlacements, repository.reactionPlacementIds, _period) { all, reactions, period ->
            WearStats.of(all, reactions, period, Instant.now())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setPeriod(p: StatsPeriod) {
        _period.value = p
    }
}
