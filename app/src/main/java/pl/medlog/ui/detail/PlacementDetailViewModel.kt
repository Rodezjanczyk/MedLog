package pl.medlog.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.medlog.data.MedlogRepository
import pl.medlog.data.model.PhotoKind
import pl.medlog.data.model.Placement
import pl.medlog.data.model.TimelineEntry
import pl.medlog.report.ReportPhoto
import java.time.Instant

class PlacementDetailViewModel(
    private val repository: MedlogRepository,
    private val placementId: String,
) : ViewModel() {

    val placement: StateFlow<Placement?> = repository.placement(placementId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val timeline: StateFlow<List<TimelineEntry>> = repository.timeline(placementId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun removeScheduled(at: Instant = Instant.now(), note: String? = null) = launch {
        repository.markRemoved(placementId, at, note)
    }

    fun reportFailure(
        at: Instant,
        symptom: String?,
        deviceMessage: String?,
        note: String?,
        photos: List<Pair<String, PhotoKind>> = emptyList(),
    ) = launch {
        repository.markFailed(placementId, at, symptom, deviceMessage, note)
        photos.groupBy({ it.second }, { it.first }).forEach { (kind, hashes) ->
            repository.addPhotos(placementId, hashes, kind.key)
        }
    }

    fun reportDislodged(at: Instant = Instant.now(), note: String? = null) = launch {
        repository.markDislodged(placementId, at, note)
    }

    fun reportSiteReaction(at: Instant = Instant.now(), severity: String?, note: String?) = launch {
        repository.addSiteReaction(placementId, at, severity, note)
    }

    fun addNote(text: String) = launch { repository.addNote(placementId, text) }

    fun addPhotos(hashes: List<String>, kind: PhotoKind) = launch {
        repository.addPhotos(placementId, hashes, kind.key)
    }

    suspend fun reportPhotos(): List<ReportPhoto> = repository.reportPhotos(placementId)

    private inline fun launch(crossinline block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
