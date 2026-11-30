package pl.medlog.ui.add

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import pl.medlog.data.model.ProductProfile
import pl.medlog.data.model.Sites
import pl.medlog.data.seed.SeedGtins
import pl.medlog.scan.GtinStore
import pl.medlog.scan.ScanFindings
import java.time.Instant

class AddPlacementViewModel(
    private val repository: MedlogRepository,
    private val gtinStore: GtinStore,
    categoryArg: String,
) : ViewModel() {

    val category: Category = runCatching { Category.valueOf(categoryArg) }.getOrDefault(Category.INFUSION_SET)
    val profiles: List<ProductProfile> = repository.profilesFor(category)

    data class Form(
        val profile: ProductProfile? = null,
        val site: BodySite = BodySite.OTHER,
        val appliedAt: Instant = Instant.now(),
        val lot: String = "",
        val serialNumber: String = "",
        val expiryDate: String = "",
        val wearHours: Int = 72,
        val warnBeforeHours: Int = 12,
        val note: String = "",
        val barcodeRaw: String? = null,
        val gtin: String? = null,
        val photoHashes: List<String> = emptyList(),
        val scanNote: String? = null,
        val saving: Boolean = false,
    ) {
        val canSave: Boolean get() = profile != null && !saving
    }

    private val _form = MutableStateFlow(
        Form(
            profile = profiles.firstOrNull(),
            wearHours = profiles.firstOrNull()?.wearHours ?: 72,
            warnBeforeHours = profiles.firstOrNull()?.warnBeforeHours ?: 12,
        ),
    )
    val form: StateFlow<Form> = _form.asStateFlow()

    /** Sites offered for this category (the owner's real ones only). */
    val sites: List<BodySite> = Sites.forCategory(category)

    private var siteTouched = false

    /** The one currently worn in this category; saving the new one closes it (planned removal). */
    private val _previous = MutableStateFlow<Placement?>(null)
    val previous: StateFlow<Placement?> = _previous.asStateFlow()

    init {
        // Pre-select a site from history (opposite arm for a sensor, least-recently-used for a set).
        viewModelScope.launch {
            _previous.value = repository.activePlacements.first().firstOrNull { it.category == category }
            val history = repository.allPlacements.first()
            if (!siteTouched) _form.update { it.copy(site = Sites.suggest(category, history)) }
        }
    }

    fun pickProfile(p: ProductProfile) = _form.update {
        it.copy(profile = p, wearHours = p.wearHours, warnBeforeHours = p.warnBeforeHours)
    }

    fun pickSite(s: BodySite) {
        siteTouched = true
        _form.update { it.copy(site = s) }
    }
    fun setAppliedAt(i: Instant) = _form.update { it.copy(appliedAt = i) }
    fun setLot(v: String) = _form.update { it.copy(lot = v) }
    fun setSerial(v: String) = _form.update { it.copy(serialNumber = v) }
    fun setExpiry(v: String) = _form.update { it.copy(expiryDate = v) }
    fun setWearHours(v: Int) = _form.update { it.copy(wearHours = v.coerceIn(1, 24 * 30)) }
    fun setWarnBefore(v: Int) = _form.update { it.copy(warnBeforeHours = v.coerceIn(0, 72)) }
    fun setNote(v: String) = _form.update { it.copy(note = v) }

    fun applyScan(f: ScanFindings) {
        val matched = f.matchedProfileId?.let { id -> profiles.firstOrNull { it.id == id } }
        _form.update { form ->
            form.copy(
                profile = matched ?: form.profile,
                wearHours = matched?.wearHours ?: form.wearHours,
                warnBeforeHours = matched?.warnBeforeHours ?: form.warnBeforeHours,
                lot = f.lot ?: form.lot,
                serialNumber = f.serialNumber ?: form.serialNumber,
                expiryDate = f.expiryDate ?: form.expiryDate,
                barcodeRaw = f.barcodeRaw ?: form.barcodeRaw,
                gtin = f.gtin ?: form.gtin,
                photoHashes = (form.photoHashes + listOfNotNull(f.photoHash)).distinct(),
                scanNote = buildScanNote(f, matched != null),
            )
        }
    }

    private fun buildScanNote(f: ScanFindings, profileMatched: Boolean): String {
        val bits = buildList {
            if (profileMatched) add("rozpoznano produkt")
            else if (f.gtin != null) add("kod GTIN ${f.gtin} nieznany — wybierz profil ręcznie")
            else if (f.refNumber != null) add("z etykiety: REF ${f.refNumber}")
            if (f.lot != null) add("LOT ${f.lot}")
            if (f.expiryDate != null) add("ważność ${f.expiryDate}")
            if (f.photoHash != null) add("zdjęcie zapisane")
        }
        return if (bits.isEmpty()) "nie odczytano danych z etykiety" else bits.joinToString(" · ")
    }

    /** Previous sensor fell off: close it as DISLODGED (warranty path) instead of a planned removal. */
    fun setPreviousFellOff(v: Boolean) { _previousFellOff.value = v }
    private val _previousFellOff = MutableStateFlow(false)
    val previousFellOff: StateFlow<Boolean> = _previousFellOff.asStateFlow()

    private var saveStarted = false

    fun save(onDone: () -> Unit) {
        if (saveStarted) return // double tap: the button disables only after recomposition
        val f = _form.value
        val profile = f.profile ?: return
        saveStarted = true
        _form.update { it.copy(saving = true) }
        viewModelScope.launch {
          try {
            // Only placements applied before the new one are replaced; a back-dated entry
            // (a forgotten older set) must not close the one worn now.
            val toClose = repository.activePlacements.first()
                .filter { it.category == category && it.appliedAt.isBefore(f.appliedAt) }
            // New one first: if the app dies in between, both stay active rather than none.
            val newId = repository.addPlacement(
                profile = profile,
                category = category,
                manufacturer = profile.manufacturer,
                model = profile.model,
                refNumber = profile.refNumber,
                lot = f.lot,
                serialNumber = f.serialNumber,
                expiryDate = f.expiryDate,
                site = f.site,
                appliedAt = f.appliedAt,
                wearHours = f.wearHours,
                warnBeforeHours = f.warnBeforeHours,
                note = f.note,
                barcodeRaw = f.barcodeRaw,
                photoHashes = f.photoHashes,
            )
            toClose.filter { it.id != newId }.forEach { old ->
                if (category == Category.CGM_SENSOR && _previousFellOff.value) {
                    repository.markDislodged(old.id, f.appliedAt, null)
                } else {
                    repository.markRemoved(old.id, f.appliedAt, "Wymiana na nowe")
                }
            }
            // Teach the app this box: next scan of the same GTIN picks the profile by itself.
            runCatching {
                if (SeedGtins.shouldLearn(f.gtin, profile.id, gtinStore.learned())) gtinStore.link(f.gtin!!, profile.id)
            }
            onDone()
          } catch (e: Exception) {
            saveStarted = false
            _form.update { it.copy(saving = false, scanNote = "Nie udało się zapisać — spróbuj ponownie.") }
          }
        }
    }
}
