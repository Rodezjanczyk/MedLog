package pl.medlog.ui.edit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.medlog.data.MedlogRepository
import pl.medlog.data.model.BodySite
import pl.medlog.data.model.Category
import pl.medlog.data.model.Placement
import pl.medlog.data.model.PlacementDraft
import pl.medlog.data.model.PlacementEdit
import pl.medlog.data.model.ProductProfile
import pl.medlog.data.model.Sites
import pl.medlog.data.settings.SettingsStore
import java.time.Instant

class EditPlacementViewModel(
    private val repository: MedlogRepository,
    private val settingsStore: SettingsStore,
    private val placementId: String,
) : ViewModel() {

    data class State(
        val original: Placement,
        val draft: PlacementDraft,
        val products: List<ProductProfile>,
        val sites: List<BodySite>,
        val linked: PlacementEdit.Linked,
        /** Entries saved together follow the corrected application time. */
        val moveLinked: Boolean = true,
        val saving: Boolean = false,
        val failed: Boolean = false,
    ) {
        private val moved: PlacementEdit.Linked get() = if (moveLinked) linked else PlacementEdit.Linked()
        val showLinked: Boolean get() = !linked.isEmpty && PlacementEdit.appliedChanged(original, draft)

        fun problem(now: Instant) = PlacementEdit.problem(original, draft, moved, now)
        fun changes(now: Instant) = PlacementEdit.changes(original, draft, moved, now)
    }

    /** Null until loaded (or when the entry does not exist). */
    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val all = repository.allPlacements.first()
            val p = all.firstOrNull { it.id == placementId } ?: return@launch
            val s = settingsStore.settings.first()
            val catalog = repository.profilesFor(p.category)
            val chosen = when (p.category) {
                Category.CGM_SENSOR -> s.sensorProfileIds
                Category.INFUSION_SET -> s.setProfileIds
                else -> catalog.map { it.id }.toSet()
            }
            // What the entry already has stays on the lists even if it is not in "Mój sprzęt" (any more).
            val saved = PlacementEdit.productOf(p)
            val sites = Sites.forCategory(p.category, if (p.category == Category.CGM_SENSOR) s.sensorSites else s.setSites)
            _state.value = State(
                original = p,
                draft = PlacementEdit.draftOf(p),
                products = listOf(saved) + catalog.filter { it.id in chosen && it.id != saved.id },
                sites = if (p.site in sites) sites else listOf(p.site) + sites,
                linked = PlacementEdit.linked(p, all),
            )
        }
    }

    fun edit(change: (PlacementDraft) -> PlacementDraft) =
        _state.update { it?.copy(draft = change(it.draft), failed = false) }

    /** A different product brings its own wear time, as in the new-entry form. */
    fun pickProduct(p: ProductProfile) = edit { it.copy(product = p, wearHours = p.wearHours) }

    fun setMoveLinked(v: Boolean) = _state.update { it?.copy(moveLinked = v) }

    fun save(onDone: () -> Unit) {
        val s = _state.value ?: return
        val now = Instant.now()
        if (s.saving || s.problem(now) != null) return
        _state.value = s.copy(saving = true, failed = false)
        viewModelScope.launch {
            try {
                repository.editPlacements(s.changes(now))
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it?.copy(saving = false, failed = true) }
            }
        }
    }
}
