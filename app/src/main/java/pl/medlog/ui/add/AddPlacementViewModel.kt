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
import pl.medlog.data.model.DislodgeTime
import pl.medlog.data.model.Placement
import pl.medlog.data.model.ProductProfile
import pl.medlog.data.model.Sites
import pl.medlog.data.seed.SeedGtins
import pl.medlog.data.seed.SeedProfiles
import pl.medlog.data.settings.MedlogSettings
import pl.medlog.data.settings.SettingsStore
import pl.medlog.scan.GtinStore
import pl.medlog.scan.ScanFindings
import java.time.Instant

class AddPlacementViewModel(
    private val repository: MedlogRepository,
    private val gtinStore: GtinStore,
    private val settingsStore: SettingsStore,
    categoryArg: String,
) : ViewModel() {

    val category: Category = runCatching { Category.valueOf(categoryArg) }.getOrDefault(Category.INFUSION_SET)

    /** Every built-in profile of this category (a scan may match one the user did not pick). */
    private val allProfiles: List<ProductProfile> = repository.profilesFor(category)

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
        /** Reservoir changed together with this set (only when reservoirs are tracked). */
        val withReservoir: Boolean = true,
        val reservoirLot: String = "",
    ) {
        val canSave: Boolean get() = profile != null && !saving
    }

    /** What the form offers, from "Mój sprzęt". [loaded] = settings read. */
    data class Options(
        val loaded: Boolean = false,
        val profiles: List<ProductProfile> = emptyList(),
        val sites: List<BodySite> = emptyList(),
        val reminds: Boolean = false,
        val trackReservoirs: Boolean = false,
    )

    private val _form = MutableStateFlow(Form())
    val form: StateFlow<Form> = _form.asStateFlow()

    private val _options = MutableStateFlow(Options())
    val options: StateFlow<Options> = _options.asStateFlow()

    private var siteTouched = false

    /** The one currently worn in this category; saving the new one closes it (planned removal). */
    private val _previous = MutableStateFlow<Placement?>(null)
    val previous: StateFlow<Placement?> = _previous.asStateFlow()

    init {
        viewModelScope.launch {
            val s = settingsStore.settings.first()
            val profiles = offeredProfiles(s)
            val sites = Sites.forCategory(category, if (category == Category.CGM_SENSOR) s.sensorSites else s.setSites)
            _options.value = Options(
                loaded = true,
                profiles = profiles,
                sites = sites,
                reminds = pl.medlog.reminders.ReminderPlan.remindsFor(category, s.sensorReminders),
                trackReservoirs = s.trackReservoirs && category == Category.INFUSION_SET,
            )
            profiles.firstOrNull()?.let { first ->
                _form.update { if (it.profile == null) it.copy(profile = first, wearHours = first.wearHours, warnBeforeHours = first.warnBeforeHours) else it }
            }
            _previous.value = repository.activePlacements.first().firstOrNull { it.category == category }
            // Pre-select a site from history (opposite arm for a sensor, least-recently-used otherwise).
            val history = repository.allPlacements.first()
            if (!siteTouched) _form.update { it.copy(site = Sites.suggest(category, sites, history)) }
        }
    }

    private fun offeredProfiles(s: MedlogSettings): List<ProductProfile> {
        val chosen = when (category) {
            Category.CGM_SENSOR -> s.sensorProfileIds
            Category.INFUSION_SET -> s.setProfileIds
            else -> allProfiles.map { it.id }.toSet()
        }
        return allProfiles.filter { it.id in chosen }.ifEmpty { allProfiles }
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
    fun setWithReservoir(v: Boolean) = _form.update { it.copy(withReservoir = v) }
    fun setReservoirLot(v: String) = _form.update { it.copy(reservoirLot = v) }

    fun applyScan(f: ScanFindings) {
        // A reservoir box scanned from the set form: its LOT belongs to the reservoir, never to the set.
        val reservoir = f.matchedProfileId?.let { SeedProfiles.byId[it] }?.takeIf { it.category == Category.RESERVOIR }
        if (reservoir != null && category == Category.INFUSION_SET) {
            _form.update { form ->
                if (_options.value.trackReservoirs) {
                    form.copy(
                        withReservoir = true,
                        reservoirLot = f.lot ?: form.reservoirLot,
                        scanNote = "rozpoznano zbiornik" + (f.lot?.let { " · LOT $it" } ?: "") + " — zapisany przy zbiorniku",
                    )
                } else {
                    form.copy(scanNote = "to etykieta zbiornika — zbiorniki włączysz w Ustawieniach → Mój sprzęt")
                }
            }
            return
        }
        val matched = f.matchedProfileId?.let { id -> allProfiles.firstOrNull { it.id == id } }
        // A box of a product the user did not pick in "Mój sprzęt": offer it for this entry.
        if (matched != null && _options.value.profiles.none { it.id == matched.id }) {
            _options.update { it.copy(profiles = it.profiles + matched) }
        }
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
            else if (f.gtin != null) add("kod GTIN ${f.gtin} nieznany — wybierz produkt ręcznie")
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

    /** When the previous sensor fell off; by default when the new one was applied. */
    fun setFellOffTime(v: DislodgeTime) { _fellOffTime.value = v }
    private val _fellOffTime = MutableStateFlow<DislodgeTime>(DislodgeTime.WithReplacement)
    val fellOffTime: StateFlow<DislodgeTime> = _fellOffTime.asStateFlow()

    private var saveStarted = false

    fun save(onDone: () -> Unit) {
        if (saveStarted) return // double tap: the button disables only after recomposition
        val f = _form.value
        val profile = f.profile ?: return
        // "X minutes ago" counts from this tap. Null = the previous one ends when the new one starts.
        // The checkbox means "fell off" for a sensor and "taken off earlier" for a set.
        val fellOff = _previous.value
            ?.takeIf { (category == Category.CGM_SENSOR || category == Category.INFUSION_SET) && _previousFellOff.value }
            ?.let { _fellOffTime.value.resolve(Instant.now(), it.appliedAt, f.appliedAt) }
        if (fellOff?.problem != null) return // the form shows the reason
        saveStarted = true
        _form.update { it.copy(saving = true) }
        viewModelScope.launch {
          try {
            val active = repository.activePlacements.first()
            // Only placements applied before the new one are replaced; a back-dated entry
            // (a forgotten older set) must not close the one worn now.
            val toClose = active.filter { it.category == category && it.appliedAt.isBefore(f.appliedAt) }
            // New one first: if the app dies in between, both stay active rather than none.
            val newId = repository.addPlacement(
                profile = profile,
                category = category,
                manufacturer = profile.manufacturer,
                model = profile.model,
                refNumber = profile.refNumber.ifBlank { null },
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
                val fellOffAt = fellOff?.at?.coerceAtLeast(old.appliedAt)
                if (fellOffAt != null && category == Category.CGM_SENSOR) {
                    repository.markDislodged(old.id, fellOffAt, null)
                } else if (fellOffAt != null) {
                    repository.markRemoved(old.id, fellOffAt, "Wymiana na nowe")
                } else {
                    repository.markRemoved(old.id, f.appliedAt, "Wymiana na nowe")
                }
            }
            // The set is saved now: a reservoir failure must not let a retry add the set twice.
            if (_options.value.trackReservoirs && f.withReservoir) runCatching { saveReservoir(profile, f, active) }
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

    /** The reservoir is its own entry (history, warranty) but has no reminders; it replaces the previous one. */
    private suspend fun saveReservoir(set: ProductProfile, f: Form, active: List<Placement>) {
        val res = SeedProfiles.byId.getValue(SeedProfiles.reservoirFor(set.id))
        val resId = repository.addPlacement(
            profile = res,
            category = Category.RESERVOIR,
            manufacturer = res.manufacturer,
            model = res.model,
            refNumber = res.refNumber,
            lot = f.reservoirLot,
            serialNumber = null,
            expiryDate = null,
            site = BodySite.OTHER,
            appliedAt = f.appliedAt,
            wearHours = res.wearHours,
            warnBeforeHours = 0,
            note = null,
        )
        active.filter { it.category == Category.RESERVOIR && it.id != resId && it.appliedAt.isBefore(f.appliedAt) }
            .forEach { repository.markRemoved(it.id, f.appliedAt, "Wymiana na nowy") }
    }
}
