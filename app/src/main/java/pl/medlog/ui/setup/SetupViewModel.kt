package pl.medlog.ui.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.medlog.data.model.BodySite
import pl.medlog.data.settings.MedlogSettings
import pl.medlog.data.settings.SettingsStore
import pl.medlog.reminders.ReminderScheduler

/**
 * "Mój sprzęt": first-run disclaimer + equipment, also reachable from Settings.
 * Works on a draft; nothing is stored until [finish].
 */
class SetupViewModel(
    private val store: SettingsStore,
    private val reminderScheduler: ReminderScheduler,
    /** "true" = first launch (route setup?first=true); otherwise opened from Settings. */
    firstArg: String,
) : ViewModel() {

    enum class Step { WELCOME, SENSORS, SETS, SITES }

    data class State(
        val loaded: Boolean = false,
        val step: Step = Step.WELCOME,
        /** First run: the disclaimer must be accepted. From Settings it is skipped. */
        val firstRun: Boolean = true,
        val accepted: Boolean = false,
        val draft: MedlogSettings = MedlogSettings(),
        val saving: Boolean = false,
    ) {
        val canContinue: Boolean get() = when (step) {
            Step.WELCOME -> accepted
            Step.SENSORS -> draft.sensorProfileIds.isNotEmpty()
            Step.SETS -> draft.setProfileIds.isNotEmpty()
            Step.SITES -> draft.setSites.isNotEmpty() && draft.sensorSites.isNotEmpty() && !saving
        }
        val isLast: Boolean get() = step == Step.SITES
        val isFirst: Boolean get() = step == if (firstRun) Step.WELCOME else Step.SENSORS
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val firstRun = firstArg == "true"

    init {
        viewModelScope.launch {
            val s = store.settings.first()
            _state.value = State(
                loaded = true,
                firstRun = firstRun,
                step = if (firstRun) Step.WELCOME else Step.SENSORS,
                accepted = !firstRun,
                draft = s,
            )
        }
    }

    fun accept(v: Boolean) = _state.update { it.copy(accepted = v) }

    fun next() = _state.update { st ->
        if (!st.canContinue || st.isLast) st else st.copy(step = Step.entries[st.step.ordinal + 1])
    }

    fun back() = _state.update { st ->
        if (st.isFirst) st else st.copy(step = Step.entries[st.step.ordinal - 1])
    }

    private fun edit(f: (MedlogSettings) -> MedlogSettings) = _state.update { it.copy(draft = f(it.draft)) }

    fun toggleSensor(id: String) = edit { it.copy(sensorProfileIds = it.sensorProfileIds.toggle(id)) }
    fun toggleSet(id: String) = edit { it.copy(setProfileIds = it.setProfileIds.toggle(id)) }
    fun toggleSetSite(s: BodySite) = edit { it.copy(setSites = it.setSites.toggle(s)) }
    fun toggleSensorSite(s: BodySite) = edit { it.copy(sensorSites = it.sensorSites.toggle(s)) }
    fun setSensorReminders(v: Boolean) = edit { it.copy(sensorReminders = v) }
    fun setTrackReservoirs(v: Boolean) = edit { it.copy(trackReservoirs = v) }
    fun setSetWarranty(v: Boolean) = edit { it.copy(setWarranty = v) }

    fun finish(onDone: () -> Unit) {
        val st = _state.value
        if (!st.canContinue || !st.isLast) return
        _state.update { it.copy(saving = true) }
        val d = st.draft
        viewModelScope.launch {
            // First run keeps the settings clock at 0: an older backup restored next must still win (LWW).
            val save: suspend ((MedlogSettings) -> MedlogSettings) -> Unit =
                if (st.firstRun) store::updateKeepingClock else store::update
            save {
                it.copy(
                    setupDone = true,
                    sensorProfileIds = d.sensorProfileIds,
                    setProfileIds = d.setProfileIds,
                    setSites = d.setSites,
                    sensorSites = d.sensorSites,
                    sensorReminders = d.sensorReminders,
                    trackReservoirs = d.trackReservoirs,
                    setWarranty = d.setWarranty,
                )
            }
            reminderScheduler.rescheduleAll()
            onDone()
        }
    }

    private fun <T> Set<T>.toggle(x: T): Set<T> = if (x in this) this - x else this + x
}
