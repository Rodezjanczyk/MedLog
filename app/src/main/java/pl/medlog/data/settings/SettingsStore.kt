package pl.medlog.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * User settings live outside the event log in v1. They are small, single-writer in
 * practice, and will ride along in the backup file / Nearby sync as a timestamped
 * last-writer-wins blob (stage 4/5).
 */
data class MedlogSettings(
    val patientName: String = "",
    val pumpModel: String = "MiniMed 780G",
    val pumpSerial: String = "",
    val reminderHour: Int = 9,        // preferred hour for non-urgent reminders
    val quietStartHour: Int = 22,
    val quietEndHour: Int = 7,
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val name = stringPreferencesKey("patientName")
        val pumpModel = stringPreferencesKey("pumpModel")
        val pumpSerial = stringPreferencesKey("pumpSerial")
        val reminderHour = intPreferencesKey("reminderHour")
        val quietStart = intPreferencesKey("quietStartHour")
        val quietEnd = intPreferencesKey("quietEndHour")
    }

    val settings: Flow<MedlogSettings> = context.dataStore.data.map { p ->
        MedlogSettings(
            patientName = p[Keys.name] ?: "",
            pumpModel = p[Keys.pumpModel] ?: "MiniMed 780G",
            pumpSerial = p[Keys.pumpSerial] ?: "",
            reminderHour = p[Keys.reminderHour] ?: 9,
            quietStartHour = p[Keys.quietStart] ?: 22,
            quietEndHour = p[Keys.quietEnd] ?: 7,
        )
    }

    suspend fun update(transform: (MedlogSettings) -> MedlogSettings) {
        context.dataStore.edit { p ->
            val current = MedlogSettings(
                patientName = p[Keys.name] ?: "",
                pumpModel = p[Keys.pumpModel] ?: "MiniMed 780G",
                pumpSerial = p[Keys.pumpSerial] ?: "",
                reminderHour = p[Keys.reminderHour] ?: 9,
                quietStartHour = p[Keys.quietStart] ?: 22,
                quietEndHour = p[Keys.quietEnd] ?: 7,
            )
            val next = transform(current)
            p[Keys.name] = next.patientName
            p[Keys.pumpModel] = next.pumpModel
            p[Keys.pumpSerial] = next.pumpSerial
            p[Keys.reminderHour] = next.reminderHour
            p[Keys.quietStart] = next.quietStartHour
            p[Keys.quietEnd] = next.quietEndHour
        }
    }
}
