package pl.medlog.scan

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.gtinDataStore: DataStore<Preferences> by preferencesDataStore(name = "gtins")

/** GTIN -> profileId links the user has taught the app by scanning an unknown box. */
class GtinStore(private val context: Context) {

    private val key = stringSetPreferencesKey("links") // entries: "<gtin>=<profileId>"

    suspend fun learned(): Map<String, String> =
        context.gtinDataStore.data.first()[key].orEmpty()
            .mapNotNull { it.split('=', limit = 2).takeIf { p -> p.size == 2 } }
            .associate { it[0] to it[1] }

    suspend fun link(gtin: String, profileId: String) {
        context.gtinDataStore.edit { prefs ->
            val current = prefs[key].orEmpty().filterNot { it.startsWith("$gtin=") }.toMutableSet()
            current += "$gtin=$profileId"
            prefs[key] = current
        }
    }
}
