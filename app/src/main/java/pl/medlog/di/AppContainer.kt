package pl.medlog.di

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import pl.medlog.data.MedlogRepository
import pl.medlog.data.db.MedlogDatabase
import pl.medlog.data.settings.SettingsStore
import pl.medlog.reminders.ReminderScheduler
import pl.medlog.reminders.RemindersStateStore
import pl.medlog.scan.GtinStore
import pl.medlog.scan.LabelScanner
import pl.medlog.scan.PhotoStore
import pl.medlog.scan.ScanFindings
import pl.medlog.sync.backup.BackupManager

/** Hand-rolled dependency graph. Small app, no need for a DI framework. */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val database: MedlogDatabase by lazy { MedlogDatabase.build(appContext) }

    val settingsStore: SettingsStore by lazy { SettingsStore(appContext) }

    private val remindersState: RemindersStateStore by lazy { RemindersStateStore(appContext) }

    val reminderScheduler: ReminderScheduler by lazy {
        ReminderScheduler(appContext, database, settingsStore, remindersState)
    }

    val repository: MedlogRepository by lazy {
        MedlogRepository(
            db = database,
            onChanged = { reminderScheduler.rescheduleAll() },
        )
    }

    val photoStore: PhotoStore by lazy { PhotoStore(appContext) }
    val gtinStore: GtinStore by lazy { GtinStore(appContext) }
    val labelScanner: LabelScanner by lazy { LabelScanner() }

    val backupManager: BackupManager by lazy {
        BackupManager(appContext, repository, settingsStore, gtinStore, photoStore)
    }

    /** Hand-off slot: the scan screen drops findings here, the add screen picks them up. */
    val scanInbox = MutableStateFlow<ScanFindings?>(null)
}
