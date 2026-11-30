package pl.medlog.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import pl.medlog.data.model.BodySite
import pl.medlog.data.model.Sites

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * User settings live outside the event log. They are small, single-writer in practice, and
 * ride along in the backup file as a timestamped last-writer-wins blob.
 *
 * Equipment defaults are the original owner's setup (Guardian 4 + Quick-set, his body sites,
 * no sensor reminders), so an install that predates "Mój sprzęt" behaves exactly as before.
 */
data class MedlogSettings(
    val patientName: String = "",
    val pumpModel: String = "MiniMed 780G",
    val pumpSerial: String = "",
    val reminderHour: Int = 9,        // preferred hour for non-urgent reminders
    val quietStartHour: Int = 22,
    val quietEndHour: Int = 7,
    // --- "Mój sprzęt" (SPEC §15) ---
    /** The first-run setup (disclaimer + equipment) was completed. */
    val setupDone: Boolean = false,
    val sensorProfileIds: Set<String> = setOf("guardian4"),
    val setProfileIds: Set<String> = setOf("quickset"),
    val setSites: Set<BodySite> = Sites.defaultSetSites,
    val sensorSites: Set<BodySite> = Sites.defaultSensorSites,
    /** Change reminders for sensors too (off: the pump itself warns when a sensor ends). */
    val sensorReminders: Boolean = false,
    /** Warranty report buttons for infusion sets (sensors always have them). */
    val setWarranty: Boolean = false,
    /** Log reservoirs together with set changes. */
    val trackReservoirs: Boolean = false,
    /** When these settings were last changed here (epoch millis, 0 = never): the LWW clock for backup. */
    val updatedAt: Long = 0L,
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val name = stringPreferencesKey("patientName")
        val pumpModel = stringPreferencesKey("pumpModel")
        val pumpSerial = stringPreferencesKey("pumpSerial")
        val reminderHour = intPreferencesKey("reminderHour")
        val quietStart = intPreferencesKey("quietStartHour")
        val quietEnd = intPreferencesKey("quietEndHour")
        val setupDone = booleanPreferencesKey("setupDone")
        val sensorProfiles = stringPreferencesKey("sensorProfileIds")
        val setProfiles = stringPreferencesKey("setProfileIds")
        val setSites = stringPreferencesKey("setSites")
        val sensorSites = stringPreferencesKey("sensorSites")
        val sensorReminders = booleanPreferencesKey("sensorReminders")
        val setWarranty = booleanPreferencesKey("setWarranty")
        val trackReservoirs = booleanPreferencesKey("trackReservoirs")
        val updatedAt = longPreferencesKey("settingsUpdatedAt")
    }

    val settings: Flow<MedlogSettings> = context.dataStore.data.map(::read)

    /** Replaces all settings with [s] as-is, keeping its `updatedAt` (backup import, LWW). */
    suspend fun restore(s: MedlogSettings) {
        context.dataStore.edit { p -> write(p, s) }
    }

    suspend fun update(transform: (MedlogSettings) -> MedlogSettings) {
        context.dataStore.edit { p ->
            val current = read(p)
            val next = transform(current)
            if (next == current) return@edit
            write(p, next.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    /**
     * Like [update] but keeps `updatedAt` as it is. For the first-run setup: a fresh install stays
     * at clock 0, so restoring an older `.medlog` backup right after setup still brings its settings
     * (name, pump serial, equipment) — backup import only applies newer settings (LWW).
     */
    suspend fun updateKeepingClock(transform: (MedlogSettings) -> MedlogSettings) {
        context.dataStore.edit { p ->
            val current = read(p)
            val next = transform(current).copy(updatedAt = current.updatedAt)
            if (next != current) write(p, next)
        }
    }

    private fun read(p: Preferences): MedlogSettings {
        val d = MedlogSettings()
        return MedlogSettings(
            patientName = p[Keys.name] ?: d.patientName,
            pumpModel = p[Keys.pumpModel] ?: d.pumpModel,
            pumpSerial = p[Keys.pumpSerial] ?: d.pumpSerial,
            reminderHour = p[Keys.reminderHour] ?: d.reminderHour,
            quietStartHour = p[Keys.quietStart] ?: d.quietStartHour,
            quietEndHour = p[Keys.quietEnd] ?: d.quietEndHour,
            setupDone = p[Keys.setupDone] ?: d.setupDone,
            sensorProfileIds = p[Keys.sensorProfiles]?.let(SettingsCodec::ids) ?: d.sensorProfileIds,
            setProfileIds = p[Keys.setProfiles]?.let(SettingsCodec::ids) ?: d.setProfileIds,
            setSites = p[Keys.setSites]?.let(SettingsCodec::sites) ?: d.setSites,
            sensorSites = p[Keys.sensorSites]?.let(SettingsCodec::sites) ?: d.sensorSites,
            sensorReminders = p[Keys.sensorReminders] ?: d.sensorReminders,
            setWarranty = p[Keys.setWarranty] ?: d.setWarranty,
            trackReservoirs = p[Keys.trackReservoirs] ?: d.trackReservoirs,
            updatedAt = p[Keys.updatedAt] ?: 0L,
        )
    }

    private fun write(p: MutablePreferences, s: MedlogSettings) {
        p[Keys.name] = s.patientName
        p[Keys.pumpModel] = s.pumpModel
        p[Keys.pumpSerial] = s.pumpSerial
        p[Keys.reminderHour] = s.reminderHour
        p[Keys.quietStart] = s.quietStartHour
        p[Keys.quietEnd] = s.quietEndHour
        p[Keys.setupDone] = s.setupDone
        p[Keys.sensorProfiles] = SettingsCodec.joinIds(s.sensorProfileIds)
        p[Keys.setProfiles] = SettingsCodec.joinIds(s.setProfileIds)
        p[Keys.setSites] = SettingsCodec.joinSites(s.setSites)
        p[Keys.sensorSites] = SettingsCodec.joinSites(s.sensorSites)
        p[Keys.sensorReminders] = s.sensorReminders
        p[Keys.setWarranty] = s.setWarranty
        p[Keys.trackReservoirs] = s.trackReservoirs
        p[Keys.updatedAt] = s.updatedAt
    }
}

/** Comma-separated sets in DataStore and the backup file. Pure — tested in SettingsCodecTest. */
object SettingsCodec {
    fun ids(s: String): Set<String> = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    fun joinIds(ids: Set<String>): String = ids.sorted().joinToString(",")

    /** Unknown names are dropped (a newer app version may know more sites). */
    fun sites(s: String): Set<BodySite> =
        ids(s).mapNotNull { n -> BodySite.entries.firstOrNull { it.name == n } }.toSet()
    fun joinSites(sites: Set<BodySite>): String = joinIds(sites.map { it.name }.toSet())
}
