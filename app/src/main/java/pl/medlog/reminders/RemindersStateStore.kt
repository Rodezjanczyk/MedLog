package pl.medlog.reminders

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.remindersDataStore: DataStore<Preferences> by preferencesDataStore(name = "reminders")

/** Remembers which alarm request codes are currently scheduled, so we can cancel them cleanly. */
class RemindersStateStore(private val context: Context) {

    private val key = stringSetPreferencesKey("scheduledCodes")

    suspend fun scheduledCodes(): Set<Int> =
        context.remindersDataStore.data.map { it[key].orEmpty() }.first()
            .mapNotNull { it.toIntOrNull() }.toSet()

    suspend fun setScheduledCodes(codes: Set<Int>) {
        context.remindersDataStore.edit { it[key] = codes.map(Int::toString).toSet() }
    }
}
