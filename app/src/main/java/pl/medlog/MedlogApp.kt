package pl.medlog

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import pl.medlog.di.AppContainer
import pl.medlog.reminders.Notifications
import pl.medlog.reminders.RescheduleWorker

class MedlogApp : Application() {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifications.ensureChannels(this)
        RescheduleWorker.enqueuePeriodic(this)
        appScope.launch {
            container.repository.rebuild()
            container.reminderScheduler.rescheduleAll()
        }
    }
}
