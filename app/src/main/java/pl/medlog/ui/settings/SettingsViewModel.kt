package pl.medlog.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.medlog.data.settings.MedlogSettings
import pl.medlog.data.settings.SettingsStore
import pl.medlog.reminders.ReminderScheduler

class SettingsViewModel(
    private val store: SettingsStore,
    private val reminderScheduler: ReminderScheduler,
) : ViewModel() {

    val settings: StateFlow<MedlogSettings> =
        store.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MedlogSettings())

    /** Saved once, on "Zapisz" — typing never round-trips through DataStore (that lost letters). */
    fun saveClaimData(name: String, model: String, serial: String) = viewModelScope.launch {
        store.update { it.copy(patientName = name.trim(), pumpModel = model.trim(), pumpSerial = serial.trim()) }
    }
    fun setReminderHour(v: Int) = update { it.copy(reminderHour = v.coerceIn(0, 23)) }
    fun setQuietStart(v: Int) = update { it.copy(quietStartHour = v.coerceIn(0, 23)) }
    fun setQuietEnd(v: Int) = update { it.copy(quietEndHour = v.coerceIn(0, 23)) }

    private fun update(transform: (MedlogSettings) -> MedlogSettings) {
        viewModelScope.launch {
            store.update(transform)
            reminderScheduler.rescheduleAll()
        }
    }
}
